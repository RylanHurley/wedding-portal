"""The planner's public website, open to everyone. Plain HTML without scripts, so search engines read all of it."""

from pathlib import Path

from fastapi import APIRouter, Request, Response
from fastapi.responses import PlainTextResponse
from fastapi.templating import Jinja2Templates

from portal import people, site
from portal.context import Tx, TxRoute, base_address
from portal.database import value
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
