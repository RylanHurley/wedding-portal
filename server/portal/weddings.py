"""Weddings, and who is in them."""

import re
import secrets
from dataclasses import dataclass
from datetime import date
from enum import StrEnum
from uuid import UUID, uuid4

from psycopg import Connection

from portal import checklist
from portal.answers import Answer
from portal.database import change_one, row, rows, value
from portal.errors import NotFoundError

# Leaves out I, L, O, 0 and 1, which people misread. Eight of these make about 850 billion possible codes.
ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
COUPLE = 2


class Audience(StrEnum):
    """Who a shared item is for."""

    COUPLE = "COUPLE"
    PLANNER = "PLANNER"


class JoinResult(StrEnum):
    JOINED = "JOINED"
    WRONG_CODE = "WRONG_CODE"
    CODE_USED_UP = "CODE_USED_UP"
    LOCKED = "LOCKED"


@dataclass(frozen=True)
class Wedding:
    id: UUID
    name: str
    wedding_date: date | None
    place: str | None
    join_code: str
    open_spots: int
    turned_away: bool


class WeddingSummary(Answer):
    """One line in the planner's list of weddings."""

    id: UUID
    name: str
    wedding_date: date | None
    people: int
    questions_waiting: int
    turned_away: bool


class Member(Answer):
    """One half of the couple in one wedding."""

    id: UUID
    person_id: UUID
    name: str
    email: str


def random_code() -> str:
    return "".join(secrets.choice(ALPHABET) for _ in range(8))


def clean_code(typed: str) -> str:
    """Accepts what people really type: lower case, spaces, with or without the dash."""
    return re.sub(r"[^A-Z0-9]", "", typed.upper())


def display_code(code: str) -> str:
    return f"{code[:4]}-{code[4:]}"


# Only the planner


def summaries(conn: Connection) -> list[WeddingSummary]:
    return rows(
        conn,
        WeddingSummary,
        """
        select w.id, w.name, w.wedding_date, count(m.id) as people, w.turned_away,
            (select count(*) from question q where q.wedding_id = w.id and q.answer is null) as questions_waiting
        from wedding w left join membership m on m.wedding_id = w.id
        group by w.id order by w.wedding_date nulls last, w.name
        """,
    )


def create(conn: Connection, name: str, day: date | None, today: date) -> UUID:
    """Every wedding starts with the same checklist."""
    wedding_id = uuid4()
    conn.execute(
        "insert into wedding (id, name, wedding_date, join_code) values (%s, %s, %s, %s)",
        (wedding_id, name, day, random_code()),
    )
    checklist.start(conn, wedding_id, day, today)
    return wedding_id


def get(conn: Connection, wedding_id: UUID) -> Wedding:
    found = row(
        conn,
        Wedding,
        "select id, name, wedding_date, place, join_code, open_spots, turned_away from wedding where id = %(id)s",
        id=wedding_id,
    )
    if found is None:
        raise NotFoundError
    return found


def change(conn: Connection, wedding_id: UUID, name: str, day: date | None, place: str | None, today: date) -> None:
    before = value(conn, "select wedding_date from wedding where id = %(id)s for update", id=wedding_id)
    change_one(
        conn,
        "update wedding set name = %(name)s, wedding_date = %(day)s, place = %(place)s where id = %(id)s",
        {"name": name, "day": day, "place": place or None, "id": wedding_id},
    )
    if before != day:
        checklist.move(conn, wedding_id, day, today)


def people(conn: Connection, wedding_id: UUID) -> list[Member]:
    return rows(
        conn,
        Member,
        """
        select m.id, p.id as person_id, p.name, p.email from membership m join person p on p.id = m.person_id
        where m.wedding_id = %(wedding)s order by p.name
        """,
        wedding=wedding_id,
    )


def replace_code(conn: Connection, wedding_id: UUID) -> None:
    """The old code stops working. People who already joined stay."""
    change_one(
        conn,
        "update wedding set join_code = %(code)s, turned_away = false where id = %(id)s",
        {"code": random_code(), "id": wedding_id},
    )


def let_one_more_in(conn: Connection, wedding_id: UUID) -> None:
    """For example, when someone joined with the wrong email first. The same code works again."""
    change_one(
        conn,
        "update wedding set open_spots = open_spots + 1, turned_away = false where id = %(id)s",
        {"id": wedding_id},
    )


def leave_out(conn: Connection, wedding_id: UUID) -> None:
    """The planner saw that someone was turned away, and that's fine with her."""
    change_one(conn, "update wedding set turned_away = false where id = %(id)s", {"id": wedding_id})


def remove(conn: Connection, wedding_id: UUID, membership_id: UUID) -> None:
    """The code changes too, so they can't walk back in with the old one. Their half of the couple is free again."""
    change_one(
        conn,
        "delete from membership where id = %(id)s and wedding_id = %(wedding)s",
        {"id": membership_id, "wedding": wedding_id},
    )
    # This holds the wedding's row, so nobody can join while the people in it are counted.
    replace_code(conn, wedding_id)
    conn.execute(
        """
        update wedding set open_spots = greatest(
            open_spots, %(couple)s - (select count(*) from membership where wedding_id = %(id)s)
        ) where id = %(id)s
        """,
        {"couple": COUPLE, "id": wedding_id},
    )


# The couple


def check(conn: Connection, typed_code: str) -> tuple[JoinResult, str | None]:
    """What would happen if someone new joined with this code, and the wedding's name if it works."""
    found = conn.execute(
        "select id, name, open_spots from wedding where join_code = %s", (clean_code(typed_code),)
    ).fetchone()
    if found is None:
        return JoinResult.WRONG_CODE, None
    wedding_id, name, open_spots = found
    return (JoinResult.JOINED, name) if open_spots > 0 else (_turn_away(conn, wedding_id), None)


def _turn_away(conn: Connection, wedding_id: UUID) -> JoinResult:
    """They had the right code, so the planner should know. Not if she made room a moment ago."""
    conn.execute("update wedding set turned_away = true where id = %s and open_spots = 0", (wedding_id,))
    return JoinResult.CODE_USED_UP


def join(conn: Connection, person_id: UUID, typed_code: str) -> JoinResult:
    """The code lets the couple straight in, and switches off once they both are.

    Takes the wedding's row first, so two people joining at once can't share the last spot.
    """
    found = conn.execute(
        "select id, open_spots from wedding where join_code = %s for update", (clean_code(typed_code),)
    ).fetchone()
    if found is None:
        return JoinResult.WRONG_CODE
    wedding_id, open_spots = found
    if value(
        conn,
        "select id from membership where person_id = %(person)s and wedding_id = %(wedding)s",
        person=person_id,
        wedding=wedding_id,
    ):
        return JoinResult.JOINED
    if open_spots == 0:
        return _turn_away(conn, wedding_id)
    conn.execute(
        "insert into membership (id, wedding_id, person_id) values (%s, %s, %s)", (uuid4(), wedding_id, person_id)
    )
    conn.execute("update wedding set open_spots = open_spots - 1 where id = %s", (wedding_id,))
    return JoinResult.JOINED


def joined(conn: Connection, person_id: UUID) -> list[Wedding]:
    return rows(
        conn,
        Wedding,
        """
        select w.id, w.name, w.wedding_date, w.place, w.join_code, w.open_spots, w.turned_away
        from wedding w join membership m on m.wedding_id = w.id
        where m.person_id = %(person)s order by w.wedding_date, w.name
        """,
        person=person_id,
    )


def require_member(conn: Connection, person_id: UUID, wedding_id: UUID) -> Wedding:
    """The check behind every page a couple sees: this person is in this wedding, right now."""
    for wedding in joined(conn, person_id):
        if wedding.id == wedding_id:
            return wedding
    raise NotFoundError
