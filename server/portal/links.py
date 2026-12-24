"""Things that live somewhere else, like a Canva mood board."""

from urllib.parse import urlsplit
from uuid import UUID, uuid4

from psycopg import Connection

from portal.answers import Answer
from portal.database import change_one, rows
from portal.weddings import Audience


class CoupleLink(Answer):
    id: UUID
    title: str
    url: str


class SharedLink(CoupleLink):
    audience: Audience


def of(conn: Connection, wedding_id: UUID) -> list[SharedLink]:
    return rows(
        conn,
        SharedLink,
        "select id, title, url, audience from shared_link where wedding_id = %(wedding)s order by title",
        wedding=wedding_id,
    )


def of_couple(conn: Connection, wedding_id: UUID) -> list[CoupleLink]:
    return [
        CoupleLink(id=link.id, title=link.title, url=link.url)
        for link in of(conn, wedding_id)
        if link.audience is Audience.COUPLE
    ]


def add(conn: Connection, wedding_id: UUID, title: str, url: str, audience: Audience) -> bool:
    """False if it isn't a normal https address. A javascript: link would run in the client's browser."""
    if not _is_https(url):
        return False
    conn.execute(
        "insert into shared_link (id, wedding_id, title, url, audience) values (%s, %s, %s, %s, %s)",
        (uuid4(), wedding_id, title, url, audience),
    )
    return True


def delete(conn: Connection, wedding_id: UUID, link_id: UUID) -> None:
    change_one(
        conn,
        "delete from shared_link where id = %(id)s and wedding_id = %(wedding)s",
        {"id": link_id, "wedding": wedding_id},
    )


def _is_https(url: str) -> bool:
    if not url.isprintable() or any(c in url for c in ' "<>\\^`{|}'):
        return False
    try:
        parts = urlsplit(url)
        return parts.scheme == "https" and bool(parts.hostname)
    except ValueError:
        return False
