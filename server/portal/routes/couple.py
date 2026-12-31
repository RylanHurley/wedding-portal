"""What a couple can do. Every route starts by checking that this person is in this wedding."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter
from pydantic import StringConstraints

from portal import couple_pages, documents, questions, tasks, weddings
from portal.answers import Answer
from portal.context import SignedIn, Site, Tx, TxRoute
from portal.couple_pages import CoupleCalendar, CoupleDocumentPage, CoupleWedding
from portal.errors import Problem
from portal.forms import LONG, Form, Title, text

router = APIRouter(prefix="/api/weddings", route_class=TxRoute)


class MyWedding(Answer):
    id: UUID
    name: str
    wedding_date: str | None


class DoneForm(Form):
    done: bool


class AgreeForm(Form):
    version: int
    name: Title


class AnswerForm(Form):
    answer: Annotated[str, text(10_000)]
    instead_of: Annotated[str, StringConstraints(max_length=LONG)] | None
    """The answer that was on their page, if there was one."""


@router.get("")
def my_weddings(user: SignedIn, conn: Tx) -> list[MyWedding]:
    return [
        MyWedding(id=w.id, name=w.name, wedding_date=w.wedding_date.isoformat() if w.wedding_date else None)
        for w in weddings.joined(conn, user.person_id)
    ]


@router.get("/{wedding_id}")
def wedding(wedding_id: UUID, user: SignedIn, portal: Site, conn: Tx) -> CoupleWedding:
    theirs = weddings.require_member(conn, user.person_id, wedding_id)
    return couple_pages.wedding_page(conn, theirs, None, portal.settings.today(), portal.settings.time_zone)


@router.get("/{wedding_id}/calendar")
def calendar(wedding_id: UUID, user: SignedIn, portal: Site, conn: Tx, month: str | None = None) -> CoupleCalendar:
    theirs = weddings.require_member(conn, user.person_id, wedding_id)
    return couple_pages.calendar_page(conn, theirs, month, None, portal.settings.today())


@router.put("/{wedding_id}/tasks/{task_id}/done", status_code=204)
def set_task_done(wedding_id: UUID, task_id: UUID, form: DoneForm, user: SignedIn, conn: Tx) -> None:
    weddings.require_member(conn, user.person_id, wedding_id)
    tasks.set_done_by_couple(conn, wedding_id, task_id, form.done)


@router.put("/{wedding_id}/questions/{question_id}/answer", status_code=204)
def answer(wedding_id: UUID, question_id: UUID, form: AnswerForm, user: SignedIn, conn: Tx) -> None:
    weddings.require_member(conn, user.person_id, wedding_id)
    if not questions.answer(conn, wedding_id, question_id, user.person_id, form.answer, form.instead_of):
        raise Problem(409, "ANSWERED")


@router.get("/{wedding_id}/documents/{document_id}")
def document(wedding_id: UUID, document_id: UUID, user: SignedIn, portal: Site, conn: Tx) -> CoupleDocumentPage:
    theirs = weddings.require_member(conn, user.person_id, wedding_id)
    return couple_pages.document_page(conn, theirs, document_id, None, portal.settings.time_zone)


@router.post("/{wedding_id}/documents/{document_id}/agree", status_code=204)
def agree(wedding_id: UUID, document_id: UUID, form: AgreeForm, user: SignedIn, portal: Site, conn: Tx) -> None:
    weddings.require_member(conn, user.person_id, wedding_id)
    if not documents.agree(
        conn, wedding_id, document_id, form.version, user.person_id, form.name, portal.settings.time_zone
    ):
        raise Problem(409, "NEWER_VERSION")
