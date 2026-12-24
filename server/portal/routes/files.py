"""Opening files. These addresses are clicked, not asked for by a page, so they aren't under /api."""

from urllib.parse import quote
from uuid import UUID

from fastapi import APIRouter, Request, Response
from fastapi.responses import StreamingResponse

from portal import export, files, weddings
from portal.context import Portal, SignedIn, Site
from portal.files import SharedFile

router = APIRouter()


@router.get("/weddings/{wedding_id}/files/{file_id}")
def open_file(wedding_id: UUID, file_id: UUID, request: Request, portal: Site, user: SignedIn) -> Response:
    with portal.db.transaction() as conn:
        weddings.require_member(conn, user.person_id, wedding_id)
        file = files.get_for_couple(conn, wedding_id, file_id, portal.settings.time_zone)
    return _send(portal, file, request)


@router.get("/planner/weddings/{wedding_id}/files/{file_id}")
def open_as_planner(wedding_id: UUID, file_id: UUID, request: Request, portal: Site) -> Response:
    with portal.db.transaction() as conn:
        file = files.get(conn, wedding_id, file_id, portal.settings.time_zone)
    return _send(portal, file, request)


@router.get("/planner/weddings/{wedding_id}/preview/files/{file_id}")
def open_as_preview(wedding_id: UUID, file_id: UUID, request: Request, portal: Site) -> Response:
    """Only what the couple can open, so the preview shows it if something isn't shared yet."""
    with portal.db.transaction() as conn:
        file = files.get_for_couple(conn, wedding_id, file_id, portal.settings.time_zone)
    return _send(portal, file, request)


@router.get("/planner/download")
def download_everything(portal: Site) -> StreamingResponse:
    today = portal.settings.today()
    return StreamingResponse(
        export.write(portal.db, today, portal.settings.time_zone),
        media_type="application/zip",
        headers={"Content-Disposition": f'attachment; filename="weddings-{today}.zip"'},
    )


def _send(portal: Portal, file: SharedFile, request: Request) -> Response:
    opens_in_browser = file.is_image or file.content_type == "application/pdf"
    headers = {
        "Content-Disposition": f"{'inline' if opens_in_browser else 'attachment'}; filename*=UTF-8''{quote(file.name)}",
        "Content-Length": str(file.size),
    }
    if file.is_image:
        # The phone may keep a picture, but it asks here first every time, so losing access still works.
        version = f'"{file.uploaded_at.isoformat()}"'
        headers |= {"Cache-Control": "no-cache, private", "ETag": version}
        if request.headers.get("if-none-match") in (version, f"W/{version}"):
            return Response(status_code=304, headers={"Cache-Control": "no-cache, private", "ETag": version})
    response = StreamingResponse(files.content(portal.db, file), headers=headers)
    # Set by hand: the type must be exactly what the file's own bytes say.
    response.headers["Content-Type"] = file.content_type
    return response
