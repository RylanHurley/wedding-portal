"""One month of to-dos and weddings, in whole weeks that start on Sunday."""

import re
from calendar import monthrange
from collections.abc import Mapping, Sequence
from datetime import date, timedelta
from uuid import UUID

from portal.answers import Answer
from portal.errors import NotFoundError, Problem
from portal.invitation import MONTHS
from portal.tasks import Task


class DayTask(Answer):
    """The wedding and whose to-do it is are only there on the planner's calendar."""

    title: str
    done: bool
    late: bool
    wedding_id: UUID | None = None
    wedding_name: str | None = None
    for_couple: bool = False


class CalendarDay(Answer):
    date: date
    in_month: bool
    today: bool
    weddings: list[str]
    tasks: list[DayTask]


class MonthPage(Answer):
    title: str
    previous: str
    next: str
    days: list[CalendarDay]


def pick(asked: str | None, today: date) -> date:
    """The first day of the month someone asked for, or of this one."""
    if not asked:
        return today.replace(day=1)
    if not re.fullmatch(r"\d{4}-(0[1-9]|1[0-2])", asked):
        raise Problem(400, "INVALID")
    year, month = map(int, asked.split("-"))
    if abs(year - today.year) > 10:
        raise NotFoundError
    return date(year, month, 1)


def first_day(month: date) -> date:
    return month - timedelta(days=(month.weekday() + 1) % 7)


def last_day(month: date) -> date:
    end = month.replace(day=monthrange(month.year, month.month)[1])
    return end + timedelta(days=(5 - end.weekday()) % 7)


def page(
    month: date, today: date, tasks: Sequence[Task], weddings: Mapping[date, list[str]], planner: bool
) -> MonthPage:
    first = first_day(month)
    dates = [first + timedelta(days=n) for n in range((last_day(month) - first).days + 1)]
    return MonthPage(
        title=f"{MONTHS[month.month - 1]} {month.year}",
        previous=f"{month - timedelta(days=1):%Y-%m}",
        next=f"{month + timedelta(days=31):%Y-%m}",
        days=[
            CalendarDay(
                date=day,
                in_month=day.month == month.month,
                today=day == today,
                weddings=weddings.get(day, []),
                tasks=[_task(task, today, planner) for task in tasks if task.due_date == day],
            )
            for day in dates
        ],
    )


def _task(task: Task, today: date, planner: bool) -> DayTask:
    if not planner:
        return DayTask(title=task.title, done=task.done, late=task.is_late(today))
    return DayTask(
        title=task.title,
        done=task.done,
        late=task.is_late(today),
        wedding_id=task.wedding_id,
        wedding_name=task.wedding_name,
        for_couple=task.for_couple,
    )
