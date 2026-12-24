"""The planner's own notes. No page a couple sees may use this file."""

from uuid import UUID, uuid4

from psycopg import Connection

from portal.answers import Answer
from portal.database import change_one, rows


class PrivateNote(Answer):
    id: UUID
    body: str


def of(conn: Connection, wedding_id: UUID) -> list[PrivateNote]:
    return rows(
        conn,
        PrivateNote,
        "select id, body from private_note where wedding_id = %(wedding)s order by updated_at desc",
        wedding=wedding_id,
    )


def add(conn: Connection, wedding_id: UUID, body: str) -> None:
    conn.execute("insert into private_note (id, wedding_id, body) values (%s, %s, %s)", (uuid4(), wedding_id, body))


def change(conn: Connection, wedding_id: UUID, note_id: UUID, body: str) -> None:
    change_one(
        conn,
        "update private_note set body = %(body)s, updated_at = now() where id = %(id)s and wedding_id = %(wedding)s",
        {"body": body, "id": note_id, "wedding": wedding_id},
    )


def delete(conn: Connection, wedding_id: UUID, note_id: UUID) -> None:
    change_one(
        conn,
        "delete from private_note where id = %(id)s and wedding_id = %(wedding)s",
        {"id": note_id, "wedding": wedding_id},
    )
