"""To-dos."""

from dataclasses import dataclass
from datetime import date, timedelta
from typing import LiteralString
from uuid import UUID, uuid4

from psycopg import Connection

from portal.answers import Answer
from portal.database import change_one, rows
from portal.errors import NotFoundError

SOON = timedelta(days=30)

SELECT: LiteralString = """
    select t.id, t.wedding_id, w.name as wedding_name, t.title, t.due_date, t.for_couple,
        t.done_at is not null as done, t.from_checklist
    from task t join wedding w on w.id = t.wedding_id
"""
ORDER: LiteralString = " order by t.done_at is not null, t.due_date nulls last, t.title"


@dataclass(frozen=True)
class Task:
    id: UUID
    wedding_id: UUID
    wedding_name: str
    title: str
    due_date: date | None
    for_couple: bool
    done: bool
    from_checklist: bool

    def is_late(self, today: date) -> bool:
        return not self.done and self.due_date is not None and self.due_date < today

    def is_soon(self, today: date) -> bool:
        """Worth showing now. Steps from the checklist without a date can wait; one she typed herself can't."""
        if self.done:
            return False
        return not self.from_checklist if self.due_date is None else self.due_date <= today + SOON

    def is_for_later(self, today: date) -> bool:
        return not self.done and not self.is_soon(today)


class CoupleTask(Answer):
    id: UUID
    title: str
    due_date: date | None
    done: bool
    late: bool


class PlannerTask(CoupleTask):
    wedding_id: UUID
    wedding_name: str
    for_couple: bool


def for_couple_page(task: Task, today: date) -> CoupleTask:
    return CoupleTask(id=task.id, title=task.title, due_date=task.due_date, done=task.done, late=task.is_late(today))


def for_planner_page(task: Task, today: date) -> PlannerTask:
    return PlannerTask(
        id=task.id,
        title=task.title,
        due_date=task.due_date,
        done=task.done,
        late=task.is_late(today),
        wedding_id=task.wedding_id,
        wedding_name=task.wedding_name,
        for_couple=task.for_couple,
    )


def all_open(conn: Connection) -> list[Task]:
    """Everything not done yet, across all weddings."""
    return rows(conn, Task, SELECT + "where t.done_at is null" + ORDER)


def of(conn: Connection, wedding_id: UUID) -> list[Task]:
    return rows(conn, Task, SELECT + "where t.wedding_id = %(wedding)s" + ORDER, wedding=wedding_id)


def of_couple(conn: Connection, wedding_id: UUID) -> list[Task]:
    return [task for task in of(conn, wedding_id) if task.for_couple]


def between(conn: Connection, first: date, last: date) -> list[Task]:
    """Done ones too, so a calendar shows what was finished."""
    return rows(conn, Task, SELECT + "where t.due_date between %(first)s and %(last)s" + ORDER, first=first, last=last)


def add(conn: Connection, wedding_id: UUID, title: str, due: date | None, for_couple: bool) -> UUID:
    task_id = uuid4()
    conn.execute(
        "insert into task (id, wedding_id, title, due_date, for_couple) values (%s, %s, %s, %s, %s)",
        (task_id, wedding_id, title, due, for_couple),
    )
    return task_id


def change(conn: Connection, wedding_id: UUID, task_id: UUID, title: str, due: date | None, for_couple: bool) -> None:
    """Once she picks a different date herself, it no longer moves with the wedding."""
    change_one(
        conn,
        """
        update task set title = %(title)s, for_couple = %(couple)s, due_date = %(due)s::date,
            before_amount = case when due_date is not distinct from %(due)s::date then before_amount end,
            before_unit = case when due_date is not distinct from %(due)s::date then before_unit end
        where id = %(id)s and wedding_id = %(wedding)s
        """,
        {"title": title, "couple": for_couple, "due": due, "id": task_id, "wedding": wedding_id},
    )


def set_done(conn: Connection, wedding_id: UUID, task_id: UUID, done: bool) -> None:
    change_one(
        conn,
        """
        update task set done_at = case when %(done)s then coalesce(done_at, now()) end
        where id = %(id)s and wedding_id = %(wedding)s
        """,
        {"done": done, "id": task_id, "wedding": wedding_id},
    )


def set_done_by_couple(conn: Connection, wedding_id: UUID, task_id: UUID, done: bool) -> None:
    """The couple can only touch to-dos that are theirs."""
    if all(task.id != task_id for task in of_couple(conn, wedding_id)):
        raise NotFoundError
    set_done(conn, wedding_id, task_id, done)


def delete(conn: Connection, wedding_id: UUID, task_id: UUID) -> None:
    change_one(
        conn, "delete from task where id = %(id)s and wedding_id = %(wedding)s", {"id": task_id, "wedding": wedding_id}
    )
