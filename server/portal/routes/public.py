"""The planner's public website, open to everyone. Plain HTML without scripts, so search engines read all of it."""

from pathlib import Path
from typing import Annotated, Any

from fastapi import APIRouter, Form, Request, Response
from fastapi.responses import PlainTextResponse, RedirectResponse
from fastapi.templating import Jinja2Templates
from pydantic import BaseModel, ValidationError, field_validator

from portal import icon, limits, people, site
from portal.context import MaybeUser, Portal, Site, Tx, TxRoute, base_address
from portal.database import value
from portal.errors import NotFoundError
from portal.forms import Email, Name, storable, text

router = APIRouter(route_class=TxRoute)
templates = Jinja2Templates(Path(__file__).parent.parent / "templates")


@router.get("/")
def website(request: Request, portal: Site, user: MaybeUser, conn: Tx) -> Response:
    page = site.get(conn)
    writing = "/write" if portal.settings.email_ready else f"mailto:{page.email}"
    context = {"page": page, "address": base_address(request), "writing": writing, "user": user}
    return templates.TemplateResponse(request, "site.html", context)


class Letter(BaseModel):
    """What a visitor writes to the planner. It is emailed to her and never saved here."""

    name: Name
    email: Email
    message: Annotated[str, text(5000)]

    @field_validator("*", mode="before")
    @classmethod
    def _storable(cls, value: Any) -> Any:
        return storable(value)


LETTERS_FROM_ONE_ADDRESS = 5
LETTERS_A_DAY = 40
"""The email service has a daily limit, and sign-in codes need most of it."""


def _write(
    request: Request, page: site.Site, status: int = 200, typed: dict[str, str] | None = None, problem: str = ""
) -> Response:
    context = {"page": page, "sent": "sent" in request.query_params, "typed": typed or {}, "problem": problem}
    return templates.TemplateResponse(request, "write.html", context, status)


def _page_to_write_to(portal: Portal) -> site.Site:
    with portal.db.transaction() as conn:
        page = site.get(conn)
    if not (page.email and portal.settings.email_ready):
        raise NotFoundError
    return page


@router.get("/write")
def write(request: Request, portal: Site) -> Response:
    return _write(request, _page_to_write_to(portal))


@router.post("/write")
def send_letter(
    request: Request,
    portal: Site,
    name: Annotated[str, Form()] = "",
    email: Annotated[str, Form()] = "",
    message: Annotated[str, Form()] = "",
    leave_empty: Annotated[str, Form()] = "",
) -> Response:
    """If anything goes wrong, they keep what they typed and see her address, so no message is lost quietly."""
    page = _page_to_write_to(portal)
    typed = {"name": name, "email": email, "message": message}
    try:
        letter = Letter(name=name, email=email, message=message)
    except ValidationError:
        return _write(request, page, 400, typed, "Not sent yet. Check your name, your email and your message.")
    not_sent = "That didn't send. Try again later, or email me at the address below."
    who = request.client.host if request.client else "unknown"
    if (
        leave_empty
        or not limits.allow(portal.db, "write", who, LETTERS_FROM_ONE_ADDRESS, limits.HOUR)
        or not limits.allow(portal.db, "write today", "everyone", LETTERS_A_DAY, limits.DAY)
    ):
        return _write(request, page, 429, typed, not_sent)
    one_line = " ".join(letter.name.split())
    words = (
        f"{one_line} wrote to you from your website:\n\n{letter.message}\n\n"
        f"Their email: {letter.email}\nPress Reply to answer them."
    )
    if not portal.email.send_now(page.email, f"{one_line} wrote to you", words, reply_to=letter.email):
        return _write(request, page, 502, typed, not_sent)
    return RedirectResponse("/write?sent", 303)


@router.get("/privacy")
def privacy(request: Request, conn: Tx) -> Response:
    """What the portal keeps about people. Change its words whenever that changes."""
    context = {"page": site.get(conn), "signed_in_days": people.LIFE.days}
    return templates.TemplateResponse(request, "privacy.html", context)


@router.get("/icon.png")
def tab_icon(portal: Site, conn: Tx) -> Response:
    ready = icon.draw(portal.shell.web, site.get(conn).initial)
    return Response(ready, media_type="image/png", headers={"Cache-Control": "max-age=86400, public"})


@router.get("/photo")
def photo(conn: Tx) -> Response:
    """Each version of the photo has its own address, so phones can keep it."""
    found = site.get_photo(conn)
    if found is None:
        raise NotFoundError
    return Response(found, media_type="image/jpeg", headers={"Cache-Control": "max-age=31536000, public"})


@router.get("/photo/{spot}")
def extra_photo(spot: site.Spot, conn: Tx) -> Response:
    found = site.get_extra_photo(conn, spot)
    if found is None:
        raise NotFoundError
    return Response(found, media_type="image/jpeg", headers={"Cache-Control": "max-age=31536000, public"})


@router.get("/health")
def health(conn: Tx) -> PlainTextResponse:
    """Asked by the host and the uptime check. Says ok only if the database answers too."""
    conn.execute("select 1")
    return PlainTextResponse("ok")


@router.get("/health/copies")
def copies(conn: Tx) -> PlainTextResponse:
    """Asked by the uptime check too. Says ok only while copies keep leaving the server and still open again."""
    late = value(
        conn,
        """
        select string_agg(name, ', ') from (values
            ('change log', (select last_archived_time from pg_stat_archiver), interval '5 minutes'),
            ('nightly copy', (select at from copy_check where what = 'nightly'), interval '26 hours'),
            ('restore test', (select at from copy_check where what = 'restored'), interval '8 days')
        ) as copy (name, at, allowed)
        where at is null or at < now() - allowed
        """,
    )
    return PlainTextResponse(f"late: {late}", 503) if late else PlainTextResponse("ok")
