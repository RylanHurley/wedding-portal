"""Getting in: type the planner's code, make an account with Google or an email, and stay signed in."""

import secrets
from collections.abc import Callable
from typing import Annotated, Literal

from fastapi import APIRouter, Request, Response
from fastapi.responses import RedirectResponse
from psycopg import Connection
from pydantic import StringConstraints

from portal import email, limits, people, site, weddings
from portal.answers import Answer
from portal.context import MaybeUser, Portal, SignedIn, Site, Tx, TxRoute, base_address
from portal.cookies import FORM, GOOGLE, SIGN_IN, STEPS, Steps
from portal.errors import Problem
from portal.forms import Email, Form, Name
from portal.google import GoogleError
from portal.people import User
from portal.weddings import JoinResult

router = APIRouter(route_class=TxRoute)

GOOGLE_SIGN_IN = "/oauth2/authorization/google"
GOOGLE_RETURN = "/login/oauth2/code/google"
# One fixed address for each answer, so nothing a visitor sends can change where they land.
JOIN_PROBLEM_PAGES = {result: f"/join?problem={result}" for result in JoinResult}

Code = Annotated[str, StringConstraints(max_length=100)]


class Me(Answer):
    role: Literal["PLANNER", "COUPLE"] | None
    business_name: str
    email_ready: bool
    form_token: str


class Next(Answer):
    """Where to go now."""

    next: str


class Invited(Answer):
    wedding: str


class EmailStep(Answer):
    email: str
    name: str | None
    joining: bool


class CodeForm(Form):
    code: Code


class EmailForm(Form):
    email: Email
    name: Name | None = None
    joining: bool = False


@router.get("/api/me")
def me(request: Request, response: Response, portal: Site, user: MaybeUser, conn: Tx) -> Me:
    token = portal.cookies.read(request, FORM)
    if not token:
        token = secrets.token_urlsafe(32)
        portal.cookies.keep_form_token(response, token)
    return Me(
        role=None if user is None else "PLANNER" if user.is_planner else "COUPLE",
        business_name=site.get(conn).name,
        email_ready=portal.settings.email_ready,
        form_token=token,
    )


@router.post("/api/join")
def join(form: CodeForm, request: Request, response: Response, portal: Site, user: MaybeUser) -> Next:
    if not limits.allow(portal.db, *_tries(request, user), limits.HOUR):
        raise Problem(429, JoinResult.LOCKED)
    with portal.db.transaction() as conn:
        if user and not user.is_planner:
            result = weddings.join(conn, user.person_id, form.code)
        else:
            result, _ = weddings.check(conn, form.code)
    if result is not JoinResult.JOINED:
        raise _join_problem(result)
    if user:
        return Next(next="/home")
    portal.cookies.keep_steps(response, Steps(wedding_code=form.code))
    return Next(next="/join/account")


@router.get("/api/join/account")
def invited(request: Request, portal: Site, user: MaybeUser) -> Invited:
    """Shown to someone holding a working code, so they know it's the right one."""
    wedding = None if user else _kept_code(request, portal, user, weddings.check)[1]
    if wedding is None:
        raise Problem(404, "START_OVER")
    return Invited(wedding=wedding)


@router.post("/api/login/email")
def send_code(form: EmailForm, request: Request, response: Response, portal: Site) -> Next:
    if people.is_planner(form.email, portal.settings.admin_email):
        return Next(next=GOOGLE_SIGN_IN)
    if not portal.settings.email_ready:
        raise Problem(404, "NO_EMAIL")
    steps = portal.cookies.steps(request)
    wedding, _ = _kept_code(request, portal, None, weddings.check)
    if form.joining and wedding is not JoinResult.JOINED:
        # We no longer know their wedding, and a new person without one gets no email. Say so instead of leaving them
        # waiting.
        raise _join_problem(wedding) if wedding else Problem(409, "START_OVER")
    code_id = None
    if limits.allow(portal.db, "ask for code", _address(request), 60, limits.HOUR):
        code_id = email.send_code(portal.db, portal.email, form.email, form.name, wedding is JoinResult.JOINED)
    if code_id is None:
        raise Problem(429, "TOO_MANY")
    portal.cookies.keep_steps(
        response, Steps(wedding_code=steps.wedding_code, code_id=code_id, email=form.email, name=form.name)
    )
    return Next(next="/login/code")


@router.get("/api/login/code")
def code_step(request: Request, portal: Site, user: MaybeUser) -> EmailStep:
    steps = portal.cookies.steps(request)
    if user or not steps.code_id:
        raise Problem(404, "START_OVER")
    return EmailStep(email=steps.email, name=steps.name, joining=steps.wedding_code is not None)


@router.post("/api/login/code")
def check_code(form: CodeForm, request: Request, response: Response, portal: Site) -> Next:
    steps = portal.cookies.steps(request)
    if not steps.code_id:
        raise Problem(409, "START_OVER")
    user = email.sign_in(portal.db, steps.code_id, form.code)
    if user is None:
        raise Problem(400, "WRONG" if email.still_works(portal.db, steps.code_id) else "OVER")
    with portal.db.transaction() as conn:
        token = people.start_sign_in(conn, user.person_id, None, portal.cookies.read(request, SIGN_IN))
    _signed_in(portal, response, token)
    portal.cookies.keep_steps(response, Steps(wedding_code=steps.wedding_code))
    return Next(next="/home")


@router.get(GOOGLE_SIGN_IN)
def to_google(request: Request, portal: Site) -> RedirectResponse:
    address, trip = portal.google.leave(base_address(request) + GOOGLE_RETURN)
    response = RedirectResponse(address, 302)
    portal.cookies.keep_trip(response, trip)
    return response


@router.get(GOOGLE_RETURN)
def from_google(request: Request, portal: Site, state: str = "", code: str = "") -> RedirectResponse:
    response = RedirectResponse("/home", 302)
    try:
        google = portal.google.come_back(
            portal.cookies.trip(request), state, code, base_address(request) + GOOGLE_RETURN
        )
        with portal.db.transaction() as conn:
            user = people.with_google(conn, google, portal.settings.admin_email)
            token = people.start_sign_in(conn, user.person_id, google.email, portal.cookies.read(request, SIGN_IN))
        _signed_in(portal, response, token)
    except GoogleError, people.EmailNotVerifiedError:
        response = RedirectResponse("/login?error", 302)
    portal.cookies.remove(response, GOOGLE)
    return response


@router.get("/home")
def home(request: Request, portal: Site, user: SignedIn) -> RedirectResponse:
    """Where everyone lands after signing in. Someone who typed a wedding code first joins it here."""
    address = "/planner" if user.is_planner else "/weddings"
    if not user.is_planner:
        result, _ = _kept_code(
            request, portal, user, lambda conn, code: (weddings.join(conn, user.person_id, code), None)
        )
        if result not in (None, JoinResult.JOINED):
            address = JOIN_PROBLEM_PAGES[result]
    response = RedirectResponse(address, 302)
    portal.cookies.remove(response, STEPS)
    return response


@router.post("/api/logout", status_code=204)
def sign_out(request: Request, response: Response, portal: Site, conn: Tx) -> None:
    people.end_sign_in(conn, portal.cookies.read(request, SIGN_IN))
    portal.cookies.remove(response, SIGN_IN)


@router.post("/api/sign-out-everywhere", status_code=204)
def sign_out_everywhere(response: Response, portal: Site, user: SignedIn, conn: Tx) -> None:
    people.end_everywhere(conn, user.person_id)
    portal.cookies.remove(response, SIGN_IN)


def _signed_in(portal: Site, response: Response, token: str) -> None:
    portal.cookies.keep_sign_in(response, token)
    # A fresh token for the forms too, now that they can do more.
    portal.cookies.remove(response, FORM)


def _tries(request: Request, user: User | None) -> tuple[str, str, int]:
    """Whose tries at a wedding code are counted, and how many they get in an hour."""
    return (
        ("wedding code", f"person {user.person_id}", 10)
        if user
        else ("wedding code", f"address {_address(request)}", 60)
    )


def _kept_code(
    request: Request,
    portal: Portal,
    user: User | None,
    use: Callable[[Connection, str], tuple[JoinResult, str | None]],
) -> tuple[JoinResult | None, str | None]:
    """The code they typed a step ago, which waits in their own cookie. Nothing happens if there is none.

    Anyone can write another code into that cookie, so a wrong one is a try like any other. A right one is free.
    """
    code = portal.cookies.steps(request).wedding_code
    if not code:
        return None, None
    action, who, most = _tries(request, user)
    if not limits.allow(portal.db, action, who, most, limits.HOUR):
        return JoinResult.LOCKED, None
    with portal.db.transaction() as conn:
        result, wedding = use(conn, code)
    if result is not JoinResult.WRONG_CODE:
        limits.give_back(portal.db, action, who)
    return result, wedding


def _join_problem(result: JoinResult) -> Problem:
    status = {JoinResult.CODE_USED_UP: 409, JoinResult.LOCKED: 429}.get(result, 400)
    return Problem(status, result)


def _address(request: Request) -> str:
    return request.client.host if request.client else "unknown"
