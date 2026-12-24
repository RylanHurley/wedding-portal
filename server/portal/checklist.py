"""The planner's standard steps, and giving each wedding its own dated copy."""

import calendar
from dataclasses import dataclass
from datetime import date, timedelta
from enum import StrEnum
from uuid import UUID, uuid4

from psycopg import Connection

from portal.answers import Answer
from portal.database import change_one, rows


class Unit(StrEnum):
    DAYS = "DAYS"
    WEEKS = "WEEKS"
    MONTHS = "MONTHS"

    def before(self, wedding: date, amount: int) -> date:
        if self is not Unit.MONTHS:
            return wedding - timedelta(days=amount * (7 if self is Unit.WEEKS else 1))
        year, month = divmod(wedding.year * 12 + wedding.month - 1 - amount, 12)
        # A month before March 31 is the last day of February.
        return date(year, month + 1, min(wedding.day, calendar.monthrange(year, month + 1)[1]))


class ChecklistItem(Answer):
    """One step of the list every new wedding starts with. Without an amount and unit it can happen any time."""

    id: UUID
    title: str
    amount: int | None
    unit: Unit | None
    for_couple: bool


def items(conn: Connection) -> list[ChecklistItem]:
    """Earliest step first."""
    return rows(
        conn,
        ChecklistItem,
        """
        select id, title, amount, unit, for_couple from checklist_item
        order by amount * case unit when 'MONTHS' then 30.4 when 'WEEKS' then 7 else 1 end desc nulls last, title
        """,
    )


def add(conn: Connection, title: str, amount: int | None, unit: Unit, for_couple: bool) -> None:
    conn.execute(
        "insert into checklist_item (id, title, amount, unit, for_couple) values (%s, %s, %s, %s, %s)",
        (uuid4(), title, amount, unit if amount else None, for_couple),
    )


def change(conn: Connection, item_id: UUID, title: str, amount: int | None, unit: Unit, for_couple: bool) -> None:
    change_one(
        conn,
        """
        update checklist_item set title = %(title)s, amount = %(amount)s, unit = %(unit)s, for_couple = %(couple)s
        where id = %(id)s
        """,
        {"title": title, "amount": amount, "unit": unit if amount else None, "couple": for_couple, "id": item_id},
    )


def delete(conn: Connection, item_id: UUID) -> None:
    change_one(conn, "delete from checklist_item where id = %(id)s", {"id": item_id})


def start(conn: Connection, wedding_id: UUID, wedding: date | None, today: date) -> None:
    """Gives a new wedding its own copy.

    A step whose time has already passed gets no date, so a wedding booked at short notice doesn't start out late.
    """
    with conn.cursor() as cursor:
        cursor.executemany(
            """
            insert into task (id, wedding_id, title, due_date, for_couple, from_checklist, before_amount, before_unit)
            values (%s, %s, %s, %s, %s, true, %s, %s)
            """,
            [
                (
                    uuid4(),
                    wedding_id,
                    i.title,
                    _due(wedding, i.amount, i.unit, None, today),
                    i.for_couple,
                    i.amount,
                    i.unit,
                )
                for i in items(conn)
            ],
        )


def move(conn: Connection, wedding_id: UUID, wedding: date | None, today: date) -> None:
    """Moves the open steps along with the wedding. A date the planner picked herself stays where she put it."""

    @dataclass
    class Step:
        id: UUID
        due_date: date | None
        before_amount: int
        before_unit: str

    steps = rows(
        conn,
        Step,
        """
        select id, due_date, before_amount, before_unit from task
        where wedding_id = %(wedding)s and before_amount is not null and done_at is null
        """,
        wedding=wedding_id,
    )
    with conn.cursor() as cursor:
        cursor.executemany(
            "update task set due_date = %s where id = %s",
            [(_due(wedding, s.before_amount, Unit(s.before_unit), s.due_date, today), s.id) for s in steps],
        )


def _due(wedding: date | None, amount: int | None, unit: Unit | None, current: date | None, today: date) -> date | None:
    """Something that had a date and was late stays late."""
    if wedding is None or amount is None or unit is None:
        return None
    due = unit.before(wedding, amount)
    return None if due < today and current is None else due
