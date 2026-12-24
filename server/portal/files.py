"""Files the planner uploads. They live in the database, so one backup holds everything."""

import re
from collections.abc import Iterator
from dataclasses import dataclass
from datetime import date, datetime
from threading import Lock
from typing import BinaryIO, LiteralString
from uuid import UUID, uuid4
from zoneinfo import ZoneInfo

from psycopg import Connection

from portal.answers import Answer
from portal.database import Database, change_one, row, rows
from portal.errors import NotFoundError
from portal.weddings import Audience

MAX_BYTES = 25 * 1024 * 1024
# Only one piece of a file is ever in memory. The same number is in the V10 migration.
PIECE = 512 * 1024
DOWNLOAD_ONLY = "application/octet-stream"

# Storing a big file is a lot of work for a small server, so they go one at a time. The rest wait their turn.
one_at_a_time = Lock()

SELECT: LiteralString = """
    select id, wedding_id, name, content_type, size, audience, uploaded_at,
        (uploaded_at at time zone %(zone)s)::date as uploaded_on
    from shared_file where wedding_id = %(wedding)s
"""


class FileChangedError(Exception):
    """Replaced or deleted while someone was still downloading it."""


@dataclass(frozen=True)
class SharedFile:
    """Everything about a file except its contents."""

    id: UUID
    wedding_id: UUID
    name: str
    content_type: str
    size: int
    audience: Audience
    uploaded_at: datetime
    uploaded_on: date

    @property
    def is_image(self) -> bool:
        return self.content_type.startswith("image/")

    @property
    def readable_size(self) -> str:
        return f"{max(1, self.size // 1024)} KB" if self.size < 1024 * 1024 else f"{self.size // (1024 * 1024)} MB"


class CoupleFile(Answer):
    id: UUID
    name: str
    size: str


class PlannerFile(CoupleFile):
    audience: Audience
    uploaded_on: date


def type_of(start: bytes) -> str:
    """Decides from a file's first bytes, never from its name or what the browser claims.

    Only pictures and PDFs open in the browser. Everything else, web pages included, can only be downloaded.
    """
    if start.startswith(b"%PDF-"):
        return "application/pdf"
    if start.startswith(b"\x89PNG\r\n\x1a\n"):
        return "image/png"
    if start.startswith(b"\xff\xd8\xff"):
        return "image/jpeg"
    if start.startswith(b"GIF8"):
        return "image/gif"
    if start.startswith(b"RIFF") and start[8:12] == b"WEBP":
        return "image/webp"
    return DOWNLOAD_ONLY


def clean_name(name: str | None) -> str:
    """Some browsers send a whole path. Keep the last part, without control characters."""
    last = re.split(r"[/\\]", name or "")[-1]
    return re.sub(r"[\x00-\x1f\x7f]", "", last).strip()[-255:].strip() or "File"


def of(conn: Connection, wedding_id: UUID, zone: ZoneInfo) -> list[SharedFile]:
    return rows(conn, SharedFile, SELECT + " order by name", wedding=wedding_id, zone=zone.key)


def get(conn: Connection, wedding_id: UUID, file_id: UUID, zone: ZoneInfo) -> SharedFile:
    found = row(conn, SharedFile, SELECT + " and id = %(id)s", wedding=wedding_id, id=file_id, zone=zone.key)
    if found is None:
        raise NotFoundError
    return found


def of_couple(conn: Connection, wedding_id: UUID, zone: ZoneInfo) -> list[SharedFile]:
    return [file for file in of(conn, wedding_id, zone) if file.audience == Audience.COUPLE]


def get_for_couple(conn: Connection, wedding_id: UUID, file_id: UUID, zone: ZoneInfo) -> SharedFile:
    file = get(conn, wedding_id, file_id, zone)
    if file.audience != Audience.COUPLE:
        raise NotFoundError
    return file


def content(db: Database, file: SharedFile) -> Iterator[bytes]:
    """Stops partway if the file is replaced while it is being read, so nobody gets half of each version."""
    for number in range((file.size + PIECE - 1) // PIECE):
        with db.transaction() as conn:
            piece = conn.execute(
                """
                select p.content from file_piece p join shared_file f on f.id = p.file_id
                where f.id = %s and f.wedding_id = %s and f.uploaded_at = %s and p.number = %s
                """,
                (file.id, file.wedding_id, file.uploaded_at, number),
                binary=True,
            ).fetchone()
        if piece is None:
            raise FileChangedError(file.id)
        yield piece[0]


def add(db: Database, wedding_id: UUID, name: str | None, upload: BinaryIO) -> UUID:
    """Only the planner sees a new file until she picks who it is for."""
    file_id = uuid4()
    with one_at_a_time, db.transaction() as conn:
        conn.execute(
            """
            insert into shared_file (id, wedding_id, name, content_type, size, audience)
            values (%s, %s, %s, %s, 0, 'PLANNER')
            """,
            (file_id, wedding_id, clean_name(name), DOWNLOAD_ONLY),
        )
        _store(conn, file_id, upload)
    return file_id


def replace(db: Database, wedding_id: UUID, file_id: UUID, name: str | None, upload: BinaryIO) -> None:
    """Same place, same audience, new contents."""
    with one_at_a_time, db.transaction() as conn:
        change_one(
            conn,
            """
            update shared_file set name = %(name)s, uploaded_at = clock_timestamp()
            where id = %(id)s and wedding_id = %(wedding)s
            """,
            {"name": clean_name(name), "id": file_id, "wedding": wedding_id},
        )
        conn.execute("delete from file_piece where file_id = %s", (file_id,))
        _store(conn, file_id, upload)


def _store(conn: Connection, file_id: UUID, upload: BinaryIO) -> None:
    """Goes from the disk to the database in pieces, so the whole file is never in memory."""
    size = 0
    kind = DOWNLOAD_ONLY
    for number, piece in enumerate(iter(lambda: upload.read(PIECE), b"")):
        if number == 0:
            kind = type_of(piece)
        conn.execute("insert into file_piece (file_id, number, content) values (%s, %s, %b)", (file_id, number, piece))
        size += len(piece)
    conn.execute("update shared_file set content_type = %s, size = %s where id = %s", (kind, size, file_id))


def share(conn: Connection, wedding_id: UUID, file_id: UUID, audience: Audience) -> None:
    change_one(
        conn,
        "update shared_file set audience = %(audience)s where id = %(id)s and wedding_id = %(wedding)s",
        {"audience": audience, "id": file_id, "wedding": wedding_id},
    )


def delete(conn: Connection, wedding_id: UUID, file_id: UUID) -> None:
    change_one(
        conn,
        "delete from shared_file where id = %(id)s and wedding_id = %(wedding)s",
        {"id": file_id, "wedding": wedding_id},
    )
