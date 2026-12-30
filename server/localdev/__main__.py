"""Try the portal on your own computer with made-up people: python -m localdev

This is never part of the real site. Its data is thrown away when it stops.
"""

import os
from typing import Any

import uvicorn
from fastapi import FastAPI, HTTPException
from fastapi.responses import HTMLResponse, PlainTextResponse, RedirectResponse
from pydantic import SecretStr
from starlette.types import Receive, Scope, Send

from localdev.postgres import Postgres
from localdev.weddings import sign_in, start
from portal.app import create_app
from portal.context import Portal
from portal.cookies import Cookies
from portal.settings import Settings

PEOPLE = ("Planner", "Sofia", "James", "Stranger")


def sign_in_page(portal: Portal) -> FastAPI:
    """Made-up people, a sign-in that skips Google, and an inbox that stands in for the email service."""
    page = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
    mails: list[dict[str, Any]] = []

    @page.get("/dev-login")
    def choose() -> HTMLResponse:
        people = "".join(f"<li><a href='/dev-login/{name}'>{name}</a></li>" for name in PEOPLE)
        return HTMLResponse(f"<h1>Local only: sign in as</h1><ul>{people}</ul>")

    @page.post("/dev-login/mail")
    def receive(mail: dict[str, Any]) -> None:
        mails.insert(0, mail)

    @page.get("/dev-login/mail")
    def inbox() -> PlainTextResponse:
        return PlainTextResponse(
            "Local inbox, newest first\n"
            + "".join(f"\nTo: {', '.join(mail['to'])}\n{mail['text']}\n" for mail in mails)
        )

    @page.get("/dev-login/{name}")
    def sign_in_as(name: str) -> RedirectResponse:
        if name not in PEOPLE:
            raise HTTPException(404)
        response = RedirectResponse("/home", 302)
        Cookies(secure=False).keep_sign_in(response, sign_in(portal, name)[1])
        return response

    return page


def fill(portal: Portal) -> None:
    portal.db.open()
    portal.db.migrate()
    start(portal)
    portal.db.close()


def main() -> None:
    port = int(os.environ.get("PORT", "8080"))
    database = Postgres()
    try:
        settings = Settings(
            database_host="127.0.0.1",
            database_port=database.port,
            database_name="postgres",
            database_user=database.user,
            database_password=SecretStr(database.password),
            admin_email="planner@example.com",
            google_client_id="local",
            google_client_secret=SecretStr("local"),
            email_api_key=SecretStr("local"),
            email_from="Local portal <local@example.com>",
            email_api_url=f"http://127.0.0.1:{port}/dev-login/mail",
            secure_cookies=False,
        )
        fill(create_app(settings).state.portal)
        site = create_app(settings)
        local = sign_in_page(site.state.portal)

        async def both(scope: Scope, receive: Receive, send: Send) -> None:
            is_local = scope["type"] == "http" and scope["path"].startswith("/dev-login")
            await (local if is_local else site)(scope, receive, send)

        print(f"Open http://localhost:{port}/dev-login", flush=True)
        uvicorn.run(both, host="127.0.0.1", port=port, log_level="warning")
    finally:
        database.stop()


if __name__ == "__main__":
    main()
