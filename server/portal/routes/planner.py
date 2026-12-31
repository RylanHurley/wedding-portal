"""Everything only the planner can do. The gate lets nobody else reach these."""

from datetime import date
from typing import Annotated, Any
from uuid import UUID

from fastapi import APIRouter, Query, Request, UploadFile
from psycopg import Connection
from pydantic import AfterValidator, Field, StringConstraints

from portal import (
    checklist,
    couple_pages,
    documents,
    files,
    links,
    months,
    notes,
    payments,
    questions,
    search,
    site,
    tasks,
    weddings,
)
from portal.answers import Answer
from portal.checklist import ChecklistItem, Unit
from portal.context import Site, Tx, TxRoute, base_address
from portal.couple_pages import CoupleCalendar, CoupleDocumentPage, CoupleWedding
from portal.documents import Agreement
from portal.errors import Problem
from portal.files import MAX_BYTES, PlannerFile
from portal.forms import LONG, Day, Email, Form, Money, Name, Title, storable, text
from portal.links import SharedLink
from portal.months import MonthPage
from portal.notes import PrivateNote
from portal.payments import Payment
from portal.questions import Question
from portal.search import SearchResult
from portal.site import SocialNetwork, Spot
from portal.tasks import PlannerTask
from portal.weddings import Audience, Member, WeddingSummary

router = APIRouter(prefix="/api/planner", route_class=TxRoute)
in_wedding = APIRouter(prefix="/weddings/{wedding_id}", route_class=TxRoute)


class PlannerHome(Answer):
    tasks: list[PlannerTask]
    weddings: list[WeddingSummary]


class DocumentLine(Answer):
    id: UUID
    title: str
    published: bool
    unpublished_changes: bool
    audience: Audience


class PlannerWedding(Answer):
    id: UUID
    name: str
    wedding_date: date | None
    place: str | None
    open_spots: int
    turned_away: bool
    join_code: str
    join_message: str
    people: list[Member]
    tasks: list[PlannerTask]
    later: list[PlannerTask]
    finished: list[PlannerTask]
    questions: list[Question]
    documents: list[DocumentLine]
    files: list[PlannerFile]
    links: list[SharedLink]
    payments: list[Payment]
    notes: list[PrivateNote]


class PlannerDocument(Answer):
    id: UUID
    title: str
    wedding_id: UUID
    wedding_name: str
    editor_text: str
    has_draft: bool
    version: int | None
    published_on: date | None
    audience: Audience
    needs_agreement: bool
    agreements: list[Agreement]


class Made(Answer):
    id: UUID


LongText = Annotated[str, StringConstraints(max_length=LONG)]
Words = Annotated[str, text(LONG)]


class WeddingForm(Form):
    name: Name
    date: Day = None


class DetailsForm(WeddingForm):
    place: Annotated[str, text(200, least=0)] = ""


class TaskForm(Form):
    title: Title
    due: Day = None
    for_couple: bool = False


class DoneForm(Form):
    done: bool


class NoteForm(Form):
    body: Words


class QuestionForm(Form):
    words: Annotated[str, text(2000)]


class TitleForm(Form):
    title: Title


class DraftForm(Form):
    text: LongText


class PublishForm(Form):
    """Spaces at the start of the first line are kept. A document that is only spaces is refused."""

    text: Annotated[LongText, AfterValidator(lambda text: _not_blank(text))]


class PhotoWordsForm(Form):
    spot: Spot | None
    """None is the main photo."""
    words: Annotated[str, text(200, least=0)]


class DocumentSettingsForm(Form):
    title: Title
    audience: Audience
    needs_agreement: bool = False


class AudienceForm(Form):
    audience: Audience


class LinkForm(Form):
    title: Title
    url: Annotated[str, text(2000, least=0)]
    audience: Audience


class PaymentForm(Form):
    title: Title
    amount: Money
    due: Day = None


class ChangedPaymentForm(PaymentForm):
    received_on: Day = None


class ReceivedForm(Form):
    received: bool


class StepForm(Form):
    title: Title
    amount: Annotated[int, Field(ge=1, le=999)] | None = None
    unit: Unit = Unit.MONTHS
    for_couple: bool = False


class SiteForm(Form):
    name: Annotated[str, text(80)]
    tagline: Annotated[str, text(120, least=0)] = ""
    about: Annotated[str, text(5000, least=0)] = ""
    email: Email | Annotated[str, StringConstraints(max_length=0)] = ""
    phone: Annotated[str, text(40, least=0)] = ""
    instagram: Annotated[str, text(300, least=0)] = ""
    facebook: Annotated[str, text(300, least=0)] = ""
    tiktok: Annotated[str, text(300, least=0)] = ""


def _not_blank(text: str) -> str:
    if not text.strip():
        raise ValueError("is empty")
    return text


# Across every wedding


@router.get("")
def home(portal: Site, conn: Tx) -> PlannerHome:
    today = portal.settings.today()
    return PlannerHome(
        tasks=[tasks.for_planner_page(task, today) for task in tasks.all_open(conn) if task.is_soon(today)],
        weddings=weddings.summaries(conn),
    )


@router.get("/weddings")
def list_of_weddings(conn: Tx) -> list[WeddingSummary]:
    """For the side of every page."""
    return weddings.summaries(conn)


@router.get("/search")
def find(conn: Tx, q: Annotated[str, Query(max_length=200), AfterValidator(storable)] = "") -> list[SearchResult]:
    return search.find(conn, q)


@router.get("/calendar")
def every_wedding(portal: Site, conn: Tx, month: str | None = None) -> MonthPage:
    """Every wedding's to-dos on one calendar."""
    today = portal.settings.today()
    shown = months.pick(month, today)
    due = tasks.between(conn, months.first_day(shown), months.last_day(shown))
    days: dict[date, list[str]] = {}
    for wedding in weddings.summaries(conn):
        if wedding.wedding_date:
            days.setdefault(wedding.wedding_date, []).append(wedding.name)
    return months.page(shown, today, due, days, planner=True)


# The steps every new wedding starts with


@router.get("/checklist")
def steps(conn: Tx) -> list[ChecklistItem]:
    return checklist.items(conn)


@router.post("/checklist", status_code=204)
def add_step(form: StepForm, conn: Tx) -> None:
    checklist.add(conn, form.title, form.amount, form.unit, form.for_couple)


@router.put("/checklist/{item_id}", status_code=204)
def change_step(item_id: UUID, form: StepForm, conn: Tx) -> None:
    checklist.change(conn, item_id, form.title, form.amount, form.unit, form.for_couple)


@router.delete("/checklist/{item_id}", status_code=204)
def delete_step(item_id: UUID, conn: Tx) -> None:
    checklist.delete(conn, item_id)


# The public website


@router.get("/website")
def website(conn: Tx) -> site.Site:
    return site.get(conn)


@router.put("/website", status_code=204)
def save_website(form: SiteForm, conn: Tx) -> None:
    """If a link looks wrong, nothing is saved."""
    links_found = {
        network: network.link(typed)
        for network, typed in (
            (SocialNetwork.INSTAGRAM, form.instagram),
            (SocialNetwork.FACEBOOK, form.facebook),
            (SocialNetwork.TIKTOK, form.tiktok),
        )
    }
    wrong = [network.label for network, link in links_found.items() if link is None]
    if wrong:
        raise Problem(400, "LINKS", wrong)
    site.save(
        conn,
        name=form.name,
        tagline=form.tagline,
        about=form.about,
        email=form.email,
        phone=form.phone,
        instagram=links_found[SocialNetwork.INSTAGRAM] or "",
        facebook=links_found[SocialNetwork.FACEBOOK] or "",
        tiktok=links_found[SocialNetwork.TIKTOK] or "",
    )


@router.put("/website/photo", status_code=204)
def change_photo(file: UploadFile, portal: Site) -> None:
    if (file.size or 0) > MAX_BYTES:
        raise Problem(413, "TOO_BIG")
    if not site.change_photo(portal.db, file.file):
        raise Problem(400, "NOT_A_PHOTO")


@router.put("/website/photo/{spot}", status_code=204)
def change_extra_photo(spot: Spot, file: UploadFile, portal: Site) -> None:
    if (file.size or 0) > MAX_BYTES:
        raise Problem(413, "TOO_BIG")
    if not site.change_photo(portal.db, file.file, spot):
        raise Problem(400, "NOT_A_PHOTO")


@router.put("/website/photo-words", status_code=204)
def describe_photo(form: PhotoWordsForm, conn: Tx) -> None:
    site.describe_photo(conn, form.spot, form.words)


@router.delete("/website/photo", status_code=204)
def remove_photo(conn: Tx) -> None:
    site.remove_photo(conn)


@router.delete("/website/photo/{spot}", status_code=204)
def remove_extra_photo(spot: Spot, conn: Tx) -> None:
    site.remove_extra_photo(conn, spot)


# One wedding


@router.post("/weddings", status_code=201)
def create_wedding(form: WeddingForm, portal: Site, conn: Tx) -> Made:
    return Made(id=weddings.create(conn, form.name, form.date, portal.settings.today()))


@in_wedding.get("")
def wedding(wedding_id: UUID, request: Request, portal: Site, conn: Tx) -> PlannerWedding:
    today = portal.settings.today()
    zone = portal.settings.time_zone
    found = weddings.get(conn, wedding_id)
    code = weddings.display_code(found.join_code)
    todo = tasks.of(conn, wedding_id)
    return PlannerWedding(
        id=found.id,
        name=found.name,
        wedding_date=found.wedding_date,
        place=found.place,
        open_spots=found.open_spots,
        turned_away=found.turned_away,
        join_code=code,
        join_message=f"Hi! I made a private page for your wedding. Open {base_address(request)}/join and type this "
        f"code: {code}\n\nYou can each make your own account, and you'll stay signed in.",
        people=weddings.people(conn, wedding_id),
        tasks=[tasks.for_planner_page(task, today) for task in todo if task.is_soon(today)],
        later=[tasks.for_planner_page(task, today) for task in todo if task.is_for_later(today)],
        finished=[tasks.for_planner_page(task, today) for task in todo if task.done],
        questions=questions.of(conn, wedding_id, zone),
        documents=[
            DocumentLine(
                id=document.id,
                title=document.title,
                published=document.version is not None,
                unpublished_changes=document.version is not None and document.draft is not None,
                audience=document.audience,
            )
            for document in documents.of(conn, wedding_id, zone)
        ],
        files=[
            PlannerFile(
                id=file.id,
                name=file.name,
                size=file.readable_size,
                audience=file.audience,
                uploaded_on=file.uploaded_on,
            )
            for file in files.of(conn, wedding_id, zone)
        ],
        links=links.of(conn, wedding_id),
        payments=payments.of(conn, wedding_id, today),
        notes=notes.of(conn, wedding_id),
    )


@in_wedding.put("", status_code=204)
def change_wedding(wedding_id: UUID, form: DetailsForm, portal: Site, conn: Tx) -> None:
    weddings.change(conn, wedding_id, form.name, form.date, form.place, portal.settings.today())


@in_wedding.post("/code", status_code=204)
def replace_code(wedding_id: UUID, conn: Tx) -> None:
    weddings.replace_code(conn, wedding_id)


@in_wedding.post("/let-one-more-in", status_code=204)
def let_one_more_in(wedding_id: UUID, conn: Tx) -> None:
    weddings.let_one_more_in(conn, wedding_id)


@in_wedding.delete("/turned-away", status_code=204)
def leave_out(wedding_id: UUID, conn: Tx) -> None:
    weddings.leave_out(conn, wedding_id)


@in_wedding.delete("/people/{membership_id}", status_code=204)
def remove_person(wedding_id: UUID, membership_id: UUID, conn: Tx) -> None:
    weddings.remove(conn, wedding_id, membership_id)


@in_wedding.post("/tasks", status_code=204)
def add_task(wedding_id: UUID, form: TaskForm, conn: Tx) -> None:
    weddings.get(conn, wedding_id)
    tasks.add(conn, wedding_id, form.title, form.due, form.for_couple)


@in_wedding.put("/tasks/{task_id}", status_code=204)
def change_task(wedding_id: UUID, task_id: UUID, form: TaskForm, conn: Tx) -> None:
    tasks.change(conn, wedding_id, task_id, form.title, form.due, form.for_couple)


@in_wedding.put("/tasks/{task_id}/done", status_code=204)
def set_task_done(wedding_id: UUID, task_id: UUID, form: DoneForm, conn: Tx) -> None:
    tasks.set_done(conn, wedding_id, task_id, form.done)


@in_wedding.delete("/tasks/{task_id}", status_code=204)
def delete_task(wedding_id: UUID, task_id: UUID, conn: Tx) -> None:
    tasks.delete(conn, wedding_id, task_id)


@in_wedding.post("/questions", status_code=204)
def ask_question(wedding_id: UUID, form: QuestionForm, conn: Tx) -> None:
    weddings.get(conn, wedding_id)
    questions.ask(conn, wedding_id, form.words)


@in_wedding.put("/questions/{question_id}", status_code=204)
def reword_question(wedding_id: UUID, question_id: UUID, form: QuestionForm, conn: Tx) -> None:
    if not questions.reword(conn, wedding_id, question_id, form.words):
        raise Problem(409, "ANSWERED")


@in_wedding.delete("/questions/{question_id}", status_code=204)
def delete_question(wedding_id: UUID, question_id: UUID, conn: Tx) -> None:
    questions.delete(conn, wedding_id, question_id)


@in_wedding.post("/notes", status_code=204)
def add_note(wedding_id: UUID, form: NoteForm, conn: Tx) -> None:
    weddings.get(conn, wedding_id)
    notes.add(conn, wedding_id, form.body)


@in_wedding.put("/notes/{note_id}", status_code=204)
def change_note(wedding_id: UUID, note_id: UUID, form: NoteForm, conn: Tx) -> None:
    notes.change(conn, wedding_id, note_id, form.body)


@in_wedding.delete("/notes/{note_id}", status_code=204)
def delete_note(wedding_id: UUID, note_id: UUID, conn: Tx) -> None:
    notes.delete(conn, wedding_id, note_id)


@in_wedding.post("/documents", status_code=201)
def create_document(wedding_id: UUID, form: TitleForm, conn: Tx) -> Made:
    weddings.get(conn, wedding_id)
    return Made(id=documents.create(conn, wedding_id, form.title))


@in_wedding.get("/documents/{document_id}")
def document(wedding_id: UUID, document_id: UUID, portal: Site, conn: Tx) -> PlannerDocument:
    zone = portal.settings.time_zone
    found = documents.get(conn, wedding_id, document_id, zone)
    return PlannerDocument(
        id=found.id,
        title=found.title,
        wedding_id=wedding_id,
        wedding_name=weddings.get(conn, wedding_id).name,
        editor_text=found.editor_text,
        has_draft=found.draft is not None,
        version=found.version,
        published_on=found.published_on,
        audience=found.audience,
        needs_agreement=found.needs_agreement,
        agreements=documents.agreements(conn, document_id, zone),
    )


@in_wedding.put("/documents/{document_id}/draft", status_code=204)
def save_draft(wedding_id: UUID, document_id: UUID, form: DraftForm, conn: Tx) -> None:
    documents.save_draft(conn, wedding_id, document_id, form.text)


@in_wedding.delete("/documents/{document_id}/draft", status_code=204)
def discard_draft(wedding_id: UUID, document_id: UUID, conn: Tx) -> None:
    documents.discard_draft(conn, wedding_id, document_id)


@in_wedding.post("/documents/{document_id}/publish", status_code=204)
def publish(wedding_id: UUID, document_id: UUID, form: PublishForm, conn: Tx) -> None:
    documents.publish(conn, wedding_id, document_id, form.text)


@in_wedding.put("/documents/{document_id}", status_code=204)
def change_document(wedding_id: UUID, document_id: UUID, form: DocumentSettingsForm, conn: Tx) -> None:
    documents.change_settings(conn, wedding_id, document_id, form.title, form.audience, form.needs_agreement)


@in_wedding.delete("/documents/{document_id}", status_code=204)
def delete_document(wedding_id: UUID, document_id: UUID, conn: Tx) -> None:
    if not documents.delete(conn, wedding_id, document_id):
        raise Problem(409, "AGREED")


@in_wedding.post("/files", status_code=201)
def upload(wedding_id: UUID, file: UploadFile, portal: Site) -> Made:
    with portal.db.transaction() as conn:
        weddings.get(conn, wedding_id)
    _check_size(file)
    return Made(id=files.add(portal.db, wedding_id, file.filename, file.file))


@in_wedding.put("/files/{file_id}/content", status_code=204)
def replace_file(wedding_id: UUID, file_id: UUID, file: UploadFile, portal: Site) -> None:
    _check_size(file)
    files.replace(portal.db, wedding_id, file_id, file.filename, file.file)


@in_wedding.put("/files/{file_id}", status_code=204)
def share_file(wedding_id: UUID, file_id: UUID, form: AudienceForm, conn: Tx) -> None:
    files.share(conn, wedding_id, file_id, form.audience)


@in_wedding.delete("/files/{file_id}", status_code=204)
def delete_file(wedding_id: UUID, file_id: UUID, conn: Tx) -> None:
    files.delete(conn, wedding_id, file_id)


@in_wedding.post("/links", status_code=204)
def add_link(wedding_id: UUID, form: LinkForm, conn: Tx) -> None:
    weddings.get(conn, wedding_id)
    if not links.add(conn, wedding_id, form.title, form.url, form.audience):
        raise Problem(400, "BAD_LINK")


@in_wedding.delete("/links/{link_id}", status_code=204)
def delete_link(wedding_id: UUID, link_id: UUID, conn: Tx) -> None:
    links.delete(conn, wedding_id, link_id)


@in_wedding.post("/payments", status_code=204)
def add_payment(wedding_id: UUID, form: PaymentForm, conn: Tx) -> None:
    weddings.get(conn, wedding_id)
    payments.add(conn, wedding_id, form.title, form.amount, form.due)


@in_wedding.put("/payments/{payment_id}", status_code=204)
def change_payment(wedding_id: UUID, payment_id: UUID, form: ChangedPaymentForm, conn: Tx) -> None:
    payments.change(conn, wedding_id, payment_id, form.title, form.amount, form.due, form.received_on)


@in_wedding.put("/payments/{payment_id}/received", status_code=204)
def set_received(wedding_id: UUID, payment_id: UUID, form: ReceivedForm, portal: Site, conn: Tx) -> None:
    payments.set_received(conn, wedding_id, payment_id, form.received, portal.settings.today())


@in_wedding.delete("/payments/{payment_id}", status_code=204)
def delete_payment(wedding_id: UUID, payment_id: UUID, conn: Tx) -> None:
    payments.delete(conn, wedding_id, payment_id)


# A wedding the way its couple sees it. Only looks: there is nothing here that changes anything.


def _someone(conn: Connection, wedding_id: UUID) -> str | None:
    """Whose page she is told this is. They both see the same one."""
    people = weddings.people(conn, wedding_id)
    return people[0].name if people else None


@in_wedding.get("/preview")
def preview(wedding_id: UUID, portal: Site, conn: Tx) -> CoupleWedding:
    found = weddings.get(conn, wedding_id)
    return couple_pages.wedding_page(
        conn, found, _someone(conn, wedding_id), portal.settings.today(), portal.settings.time_zone
    )


@in_wedding.get("/preview/documents/{document_id}")
def preview_document(wedding_id: UUID, document_id: UUID, portal: Site, conn: Tx) -> CoupleDocumentPage:
    found = weddings.get(conn, wedding_id)
    return couple_pages.document_page(conn, found, document_id, _someone(conn, wedding_id), portal.settings.time_zone)


@in_wedding.get("/preview/calendar")
def preview_calendar(wedding_id: UUID, portal: Site, conn: Tx, month: str | None = None) -> CoupleCalendar:
    found = weddings.get(conn, wedding_id)
    return couple_pages.calendar_page(conn, found, month, _someone(conn, wedding_id), portal.settings.today())


def _check_size(file: UploadFile) -> Any:
    if not file.size:
        raise Problem(400, "EMPTY")
    if file.size > MAX_BYTES:
        raise Problem(413, "TOO_BIG")


router.include_router(in_wedding)
