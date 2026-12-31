"""Puts the site together."""

import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse, PlainTextResponse, Response
from fastapi.staticfiles import StaticFiles
from starlette.exceptions import HTTPException

from portal import site
from portal.context import Portal
from portal.cookies import Cookies
from portal.database import Database
from portal.email import EmailSender
from portal.errors import NotFoundError, Problem
from portal.gate import HEADERS, Gate
from portal.google import Google
from portal.routes import account, couple, files, planner, public
from portal.settings import Settings
from portal.shell import Shell

log = logging.getLogger(__name__)

WEB = Path(__file__).parent.parent.parent / "web" / "dist"

# The addresses React draws a page for. Anything else is "not available".
PAGES = [
    "/login",
    "/login/code",
    "/join",
    "/join/account",
    "/weddings",
    "/weddings/{wedding:uuid}",
    "/weddings/{wedding:uuid}/calendar",
    "/weddings/{wedding:uuid}/documents/{document:uuid}",
    "/planner",
    "/planner/search",
    "/planner/calendar",
    "/planner/checklist",
    "/planner/website",
    "/planner/weddings/{wedding:uuid}",
    "/planner/weddings/{wedding:uuid}/documents/{document:uuid}",
    "/planner/weddings/{wedding:uuid}/preview",
    "/planner/weddings/{wedding:uuid}/preview/calendar",
    "/planner/weddings/{wedding:uuid}/preview/documents/{document:uuid}",
]


def create_app(settings: Settings | None = None, web: Path = WEB) -> FastAPI:
    settings = settings or Settings()  # type: ignore[call-arg]
    db = Database(settings.database)

    def business_name() -> str:
        with db.transaction() as conn:
            return site.get(conn).name

    portal = Portal(
        settings=settings,
        db=db,
        cookies=Cookies(settings.secure_cookies),
        email=EmailSender(settings),
        google=Google(settings),
        shell=Shell(web, business_name),
    )

    @asynccontextmanager
    async def life(_: FastAPI) -> AsyncIterator[None]:
        portal.db.open()
        portal.db.migrate()
        yield
        portal.email.close()
        portal.db.close()

    app = FastAPI(lifespan=life, docs_url=None, redoc_url=None, openapi_url=None, redirect_slashes=False)
    app.state.portal = portal
    app.add_middleware(Gate, db=portal.db, settings=settings, cookies=portal.cookies, shell=portal.shell)
    for routes in (public, account, couple, planner, files):
        app.include_router(routes.router)

    def page(request: Request) -> Response:
        return portal.shell.page(signing_in=request.url.path.startswith(("/login", "/join")))

    for path in PAGES:
        app.add_api_route(path, page, methods=["GET"], response_class=Response)
    for folder in ("assets", "css", "fonts", "img"):
        app.mount(f"/{folder}", StaticFiles(directory=web / folder, check_dir=False))

    def refuse(request: Request, status: int, problem: str, fields: list[str] | None = None) -> Response:
        if request.url.path.startswith("/api/"):
            return JSONResponse({"problem": problem, "fields": fields or []}, status)
        return portal.shell.page(status)

    @app.exception_handler(NotFoundError)
    def not_found(request: Request, _: NotFoundError) -> Response:
        return refuse(request, 404, "NOT_FOUND")

    @app.exception_handler(Problem)
    def problem(request: Request, e: Problem) -> Response:
        return refuse(request, e.status, e.kind, e.fields)

    @app.exception_handler(RequestValidationError)
    def invalid(request: Request, e: RequestValidationError) -> Response:
        """An address with something else where an id belongs is a page that doesn't exist."""
        if any(error["loc"][0] == "path" for error in e.errors()):
            return refuse(request, 404, "NOT_FOUND")
        return refuse(request, 400, "INVALID", sorted({str(error["loc"][-1]) for error in e.errors()}))

    @app.exception_handler(HTTPException)
    def http(request: Request, e: HTTPException) -> Response:
        return refuse(request, e.status_code, {404: "NOT_FOUND", 413: "TOO_BIG"}.get(e.status_code, "INVALID"))

    @app.exception_handler(Exception)
    def broken(_: Request, e: Exception) -> Response:
        """Says nothing about what went wrong. The details are in the server's log."""
        return PlainTextResponse("Something went wrong. Please try again in a minute.", 500, HEADERS)

    return app
