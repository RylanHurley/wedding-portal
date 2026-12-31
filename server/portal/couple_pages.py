"""Builds the pages a couple sees.

The planner's preview goes through here too, so it can't show her anything different from what they get. Whoever calls
this has already checked that the person may see this wedding. `preview_of` is the name of whoever joined first. It is
only set when the planner is looking.
"""

from datetime import date
from uuid import UUID
from zoneinfo import ZoneInfo

from psycopg import Connection

from portal import documents, files, invitation, links, months, payments, questions, site, tasks
from portal.answers import Answer
from portal.files import CoupleFile
from portal.invitation import Invitation
from portal.links import CoupleLink
from portal.months import MonthPage
from portal.payments import Payment
from portal.questions import Question
from portal.tasks import CoupleTask
from portal.weddings import Wedding


class CoupleDocument(Answer):
    id: UUID
    title: str
    updated_on: date
    needs_your_ok: bool


class CoupleWedding(Answer):
    id: UUID
    name: str
    preview_of: str | None
    invitation: Invitation
    tasks: list[CoupleTask]
    later: list[CoupleTask]
    finished: list[CoupleTask]
    questions: list[Question]
    documents: list[CoupleDocument]
    files: list[CoupleFile]
    pictures: list[CoupleFile]
    links: list[CoupleLink]
    payments: list[Payment]
    planner_phone: str
    """Only here. The public website never shows it."""


class CoupleDocumentPage(Answer):
    id: UUID
    title: str
    wedding_name: str
    preview_of: str | None
    updated_on: date
    version: int
    body: str
    can_agree: bool
    agreed_as: str | None
    agreed_on: date | None


class CoupleCalendar(Answer):
    preview_of: str | None
    month: MonthPage


def wedding_page(
    conn: Connection, wedding: Wedding, preview_of: str | None, today: date, zone: ZoneInfo
) -> CoupleWedding:
    todo = tasks.of_couple(conn, wedding.id)
    shared = files.of_couple(conn, wedding.id, zone)
    return CoupleWedding(
        id=wedding.id,
        name=wedding.name,
        preview_of=preview_of,
        invitation=invitation.write(wedding.name, wedding.wedding_date, wedding.place, today),
        tasks=[tasks.for_couple_page(task, today) for task in todo if task.is_soon(today)],
        later=[tasks.for_couple_page(task, today) for task in todo if task.is_for_later(today)],
        finished=[tasks.for_couple_page(task, today) for task in todo if task.done],
        questions=questions.of(conn, wedding.id, zone),
        documents=[
            CoupleDocument(
                id=document.id,
                title=document.title,
                updated_on=_published(document.published_on),
                needs_your_ok=document.needs_agreement and documents.agreement(conn, document, zone) is None,
            )
            for document in documents.of_couple(conn, wedding.id, zone)
        ],
        files=[_file(file) for file in shared if not file.is_image],
        pictures=[_file(file) for file in shared if file.is_image],
        links=links.of_couple(conn, wedding.id),
        payments=payments.of(conn, wedding.id, today),
        planner_phone=site.get(conn).phone,
    )


def document_page(
    conn: Connection, wedding: Wedding, document_id: UUID, preview_of: str | None, zone: ZoneInfo
) -> CoupleDocumentPage:
    document = documents.get_for_couple(conn, wedding.id, document_id, zone)
    agreed = documents.agreement(conn, document, zone)
    return CoupleDocumentPage(
        id=document.id,
        title=document.title,
        wedding_name=wedding.name,
        preview_of=preview_of,
        updated_on=_published(document.published_on),
        version=document.version or 0,
        body=document.body or "",
        can_agree=document.needs_agreement,
        agreed_as=agreed.typed_name if agreed else None,
        agreed_on=agreed.agreed_on if agreed else None,
    )


def calendar_page(
    conn: Connection, wedding: Wedding, month: str | None, preview_of: str | None, today: date
) -> CoupleCalendar:
    day = {wedding.wedding_date: ["Your wedding"]} if wedding.wedding_date else {}
    todo = tasks.of_couple(conn, wedding.id)
    return CoupleCalendar(
        preview_of=preview_of, month=months.page(months.pick(month, today), today, todo, day, planner=False)
    )


def _file(file: files.SharedFile) -> CoupleFile:
    return CoupleFile(id=file.id, name=file.name, size=file.readable_size)


def _published(day: date | None) -> date:
    """A couple only ever sees published documents, and those have a date."""
    assert day is not None  # noqa: S101
    return day
