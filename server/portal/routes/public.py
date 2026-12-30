"""The planner's public website, open to everyone. Plain HTML without scripts, so search engines read all of it."""

from pathlib import Path

from fastapi import APIRouter, Request, Response
from fastapi.responses import PlainTextResponse
from fastapi.templating import Jinja2Templates

from portal import people, site
from portal.context import Tx, TxRoute, base_address
from portal.errors import NotFoundError

router = APIRouter(route_class=TxRoute)
templates = Jinja2Templates(Path(__file__).parent.parent / "templates")


@router.get("/")
def website(request: Request, conn: Tx) -> Response:
    page = site.get(conn)
    return templates.TemplateResponse(request, "site.html", {"page": page, "address": base_address(request)})


@router.get("/privacy")
def privacy(request: Request, conn: Tx) -> Response:
    """What the portal keeps about people. Change its words whenever that changes."""
    context = {"page": site.get(conn), "signed_in_days": people.LIFE.days}
    return templates.TemplateResponse(request, "privacy.html", context)


@router.get("/photo")
def photo(conn: Tx) -> Response:
    """Each version of the photo has its own address, so phones can keep it."""
    found = site.get_photo(conn)
    if found is None:
        raise NotFoundError
    return Response(found, media_type="image/jpeg", headers={"Cache-Control": "max-age=31536000, public"})


@router.get("/health")
def health(conn: Tx) -> PlainTextResponse:
    """Asked by the host and the uptime check. Says ok only if the database answers too."""
    conn.execute("select 1")
    return PlainTextResponse("ok")
