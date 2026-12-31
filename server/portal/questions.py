"""What the planner asks a couple, one question at a time, and what they answer."""

from collections.abc import Mapping
from datetime import date
from typing import Any, LiteralString
from uuid import UUID, uuid4
from zoneinfo import ZoneInfo

from psycopg import Connection

from portal.answers import Answer
from portal.database import change_one, rows, value
from portal.errors import NotFoundError


class Question(Answer):
    """The couple and the planner see the same thing."""

    id: UUID
    words: str
    answer: str | None
    answered_by: str | None
    answered_on: date | None


def of(conn: Connection, wedding_id: UUID, zone: ZoneInfo) -> list[Question]:
    """The ones still waiting first, oldest on top. Then the newest answers."""
    return rows(
        conn,
        Question,
        """
        select q.id, q.words, q.answer, p.name as answered_by,
            (q.answered_at at time zone %(zone)s)::date as answered_on
        from question q left join person p on p.id = q.answered_by
        where q.wedding_id = %(wedding)s
        order by q.answered_at desc nulls first, q.asked_at, q.id
        """,
        wedding=wedding_id,
        zone=zone.key,
    )


def ask(conn: Connection, wedding_id: UUID, words: str) -> None:
    conn.execute("insert into question (id, wedding_id, words) values (%s, %s, %s)", (uuid4(), wedding_id, words))


def reword(conn: Connection, wedding_id: UUID, question_id: UUID, words: str) -> bool:
    """False once it's answered, because new words could change what their answer means."""
    return _change_if(
        conn,
        "update question set words = %(words)s where id = %(id)s and wedding_id = %(wedding)s and answer is null",
        {"words": words, "id": question_id, "wedding": wedding_id},
    )


def delete(conn: Connection, wedding_id: UUID, question_id: UUID) -> None:
    change_one(
        conn,
        "delete from question where id = %(id)s and wedding_id = %(wedding)s",
        {"id": question_id, "wedding": wedding_id},
    )


def answer(
    conn: Connection, wedding_id: UUID, question_id: UUID, person_id: UUID, words: str, instead_of: str | None
) -> bool:
    """False if the other one answered since this person's page was opened, so neither writes over the other unseen."""
    return _change_if(
        conn,
        """
        update question set answer = %(words)s, answered_by = %(person)s, answered_at = now()
        where id = %(id)s and wedding_id = %(wedding)s and answer is not distinct from %(before)s
        """,
        {"words": words, "person": person_id, "id": question_id, "wedding": wedding_id, "before": instead_of},
    )


def _change_if(conn: Connection, sql: LiteralString, params: Mapping[str, Any]) -> bool:
    """False if the question is there but no longer how they saw it. Not found if it isn't there at all."""
    if conn.execute(sql, params).rowcount == 1:
        return True
    found = value(
        conn,
        "select id from question where id = %(id)s and wedding_id = %(wedding)s",
        id=params["id"],
        wedding=params["wedding"],
    )
    if found is None:
        raise NotFoundError
    return False
