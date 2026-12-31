"""Every request comes through here first, before any page or upload is looked at.

Anything not listed is refused, so a new page is locked until someone decides who may open it.
"""

import hmac
from enum import Enum

from fastapi import HTTPException, Request
from fastapi.responses import JSONResponse, RedirectResponse
from starlette.concurrency import run_in_threadpool
from starlette.datastructures import MutableHeaders
from starlette.types import ASGIApp, Message, Receive, Scope, Send

from portal import people
from portal.cookies import FORM, SIGN_IN, Cookies
from portal.database import Database
from portal.people import User
from portal.settings import Settings
from portal.shell import Shell

MB = 1024 * 1024
# Files may be up to 25 MB. The server accepts a bit more so the page can explain the limit.
MOST_UPLOAD = 61 * MB
MOST_FORM = 2 * MB
# Reads the rest of a too-big upload before answering. Otherwise the browser shows a broken connection.
MOST_SWALLOWED = 200 * MB

FORM_TOKEN = "x-form-token"  # noqa: S105

NO_SCRIPTS = (
    "default-src 'none'; style-src 'self'; img-src 'self'; font-src 'self'; form-action 'self'; base-uri 'none'; "
    "frame-ancestors 'none'"
)
HEADERS = {
    "Content-Security-Policy": NO_SCRIPTS,
    "Cache-Control": "no-cache, no-store, max-age=0, must-revalidate",
    "Referrer-Policy": "same-origin",
    "X-Content-Type-Options": "nosniff",
    "X-Frame-Options": "DENY",
}


class Access(Enum):
    EVERYONE = 1
    SIGNED_IN = 2
    COUPLE = 3
    PLANNER = 4
    NOBODY = 5


OPEN_TO_EVERYONE = {
    "/",
    "/privacy",
    "/photo",
    "/icon.png",
    "/photo/ABOUT",
    "/photo/WIDE",
    "/photo/TALL",
    "/write",
    "/health",
    "/health/copies",
    "/login",
    "/login/code",
    "/join",
    "/join/account",
    "/oauth2/authorization/google",
    "/login/oauth2/code/google",
    "/api/me",
    "/api/join",
    "/api/join/account",
    "/api/login/email",
    "/api/login/code",
    "/api/logout",
}
NO_ACCOUNT_USED = {"/write"}
"""Plain forms without scripts, which can't send the token. What answers them never looks at who is signed in."""
NEEDS_A_SIGN_IN = {"/home", "/api/sign-out-everywhere"}
STATIC = ("/assets/", "/css/", "/fonts/", "/img/")


def who_may_open(path: str) -> Access:
    if path in OPEN_TO_EVERYONE or path.startswith(STATIC):
        return Access.EVERYONE
    if path in NEEDS_A_SIGN_IN:
        return Access.SIGNED_IN
    page = path.removeprefix("/api") + "/"
    if page.startswith("/planner/"):
        return Access.PLANNER
    if page.startswith("/weddings/"):
        return Access.COUPLE
    return Access.NOBODY


def _allowed(access: Access, user: User | None) -> bool:
    match access:
        case Access.EVERYONE:
            return True
        case Access.SIGNED_IN:
            return user is not None
        case Access.PLANNER:
            return user is not None and user.is_planner
        case Access.COUPLE:
            return user is not None and not user.is_planner
        case Access.NOBODY:
            return False


class Gate:
    def __init__(self, app: ASGIApp, db: Database, settings: Settings, cookies: Cookies, shell: Shell) -> None:
        self._app = app
        self._db = db
        self._settings = settings
        self._cookies = cookies
        self._shell = shell

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http":
            await self._app(scope, receive, send)
            return
        path = scope["path"]

        async def send_with_headers(message: Message) -> None:
            if message["type"] == "http.response.start":
                headers = MutableHeaders(scope=message)
                if path.startswith("/assets/"):
                    # Every version of these has its own name.
                    headers.setdefault("Cache-Control", "public, max-age=31536000, immutable")
                elif path.startswith(("/css/", "/fonts/", "/img/")):
                    headers.setdefault("Cache-Control", "no-cache")
                for name, value in HEADERS.items():
                    headers.setdefault(name, value)
                if scope["scheme"] == "https":
                    headers.setdefault("Strict-Transport-Security", "max-age=31536000; includeSubDomains")
            await send(message)

        request = Request(scope)
        user = None if path.startswith(STATIC) else await self._user(request)
        scope.setdefault("state", {})["user"] = user
        changes = request.method not in ("GET", "HEAD", "OPTIONS")

        answer: ASGIApp = self._app
        if changes and path not in NO_ACCOUNT_USED and not self._from_our_own_page(request):
            answer = JSONResponse({"problem": "FORM_TOKEN", "fields": []}, 403)
        elif not _allowed(who_may_open(path), user):
            answer = await run_in_threadpool(self._refusal, path, user)
        elif changes:
            upload = request.headers.get("content-type", "").startswith("multipart/")
            most = MOST_UPLOAD if upload and user is not None and user.is_planner else MOST_FORM
            if _size(request) > most:
                if upload:
                    await _swallow(receive)
                answer = JSONResponse({"problem": "TOO_BIG", "fields": []}, 413)
            else:
                receive = _at_most(most, receive)
        await answer(scope, receive, send_with_headers)

    async def _user(self, request: Request) -> User | None:
        token = self._cookies.read(request, SIGN_IN)
        if not token:
            return None

        def look_up() -> User | None:
            with self._db.transaction() as conn:
                return people.signed_in(conn, token, self._settings.admin_email)

        return await run_in_threadpool(look_up)

    def _from_our_own_page(self, request: Request) -> bool:
        """Another site can make a browser send our cookies, but it can't read the token our pages add."""
        sent = request.headers.get(FORM_TOKEN, "")
        ours = self._cookies.read(request, FORM) or ""
        return bool(ours) and hmac.compare_digest(sent.encode(), ours.encode())

    def _refusal(self, path: str, user: User | None) -> ASGIApp:
        if path.startswith("/api/"):
            return JSONResponse(
                {"problem": "NOT_ALLOWED" if user else "SIGNED_OUT", "fields": []}, 403 if user else 401
            )
        return self._shell.page(path, 403) if user else RedirectResponse("/login", 302)


def _size(request: Request) -> int:
    length = request.headers.get("content-length", "0")
    return int(length) if length.isdecimal() else 0


async def _swallow(receive: Receive) -> None:
    read = 0
    while read < MOST_SWALLOWED:
        message = await receive()
        read += len(message.get("body", b""))
        if message["type"] != "http.request" or not message.get("more_body"):
            return


def _at_most(most: int, receive: Receive) -> Receive:
    """For a request that doesn't say how big it is, or lies about it."""
    read = 0

    async def counted() -> Message:
        nonlocal read
        message = await receive()
        read += len(message.get("body", b""))
        if read > most:
            raise HTTPException(413)
        return message

    return counted
