"""Everything the planner has, as ordinary files in one zip. She can leave with her work at any time."""

import io
import re
import time
from collections.abc import Buffer, Iterable, Iterator
from datetime import date
from uuid import UUID
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo
from zoneinfo import ZoneInfo

from psycopg import Connection

from portal import documents, files, links, notes, payments, questions, tasks, weddings
from portal.database import Database
from portal.questions import Question


class _Waiting(io.RawIOBase):
    """Holds what the zip has written until it is sent."""

    def __init__(self) -> None:
        self._parts: list[bytes] = []

    def writable(self) -> bool:
        return True

    def write(self, data: Buffer) -> int:
        part = bytes(data)
        self._parts.append(part)
        return len(part)

    def take(self) -> bytes:
        ready = b"".join(self._parts)
        self._parts.clear()
        return ready


def write(db: Database, today: date, zone: ZoneInfo) -> Iterator[bytes]:
    """Sent as it is made, so its size doesn't matter to the server's memory."""
    waiting = _Waiting()
    with ZipFile(waiting, "w", ZIP_DEFLATED) as archive:
        for path, content in _everything(db, today, zone):
            entry = ZipInfo(path, time.localtime()[:6])
            entry.compress_type = ZIP_DEFLATED
            with archive.open(entry, "w") as out:
                for part in content:
                    out.write(part)
                    yield waiting.take()
    yield waiting.take()


def _everything(db: Database, today: date, zone: ZoneInfo) -> Iterator[tuple[str, Iterable[bytes]]]:
    used: set[str] = set()
    with db.transaction() as conn:
        everyone = weddings.summaries(conn)
    for summary in everyone:
        folder = _unused(used, "", summary.name) + "/"
        with db.transaction() as conn:
            overview = _overview(conn, summary.id, today, zone)
            written = [
                (document, _agreements(conn, document.id, zone)) for document in documents.of(conn, summary.id, zone)
            ]
            shared = files.of(conn, summary.id, zone)
        yield _unused(used, folder, "Wedding.txt"), _text(overview)
        for document, agreed in written:
            if document.version is not None:
                yield (
                    _unused(used, f"{folder}Documents/", f"{document.title}.txt"),
                    _text((document.body or "") + agreed),
                )
            if document.draft is not None:
                yield _unused(used, f"{folder}Documents/", f"{document.title} (draft).txt"), _text(document.draft)
        for file in shared:
            yield _unused(used, f"{folder}Files/", file.name), files.content(db, file)


def _overview(conn: Connection, wedding_id: UUID, today: date, zone: ZoneInfo) -> str:
    wedding = weddings.get(conn, wedding_id)
    lines = [
        wedding.name,
        f"Date: {wedding.wedding_date or 'not set'}",
        f"Place: {wedding.place or 'not set'}",
        "",
        "People",
        *(f"- {person.name}, {person.email}" for person in weddings.people(conn, wedding_id)),
        "",
        "To do",
        *(
            f"- [{'x' if task.done else ' '}] {task.title}{_due(task.due_date)}"
            f" ({'couple' if task.for_couple else 'planner'})"
            for task in tasks.of(conn, wedding_id)
        ),
        "",
        "Questions",
        *(f"- {each.words}\n  {_answer(each)}" for each in questions.of(conn, wedding_id, zone)),
        "",
        "Payments",
        *(
            f"- {payment.title}, ${payment.amount}{_due(payment.due_date)}, "
            + (f"received {payment.received_on}" if payment.received_on else "not received")
            for payment in payments.of(conn, wedding_id, today)
        ),
        "",
        "Links",
        *(f"- {link.title}: {link.url}" for link in links.of(conn, wedding_id)),
        "",
        "Private notes",
        *(f"- {note.body}" for note in notes.of(conn, wedding_id)),
        "",
    ]
    return "\n".join(lines)


def _due(day: date | None) -> str:
    return f", due {day}" if day else ""


def _answer(question: Question) -> str:
    if question.answer is None:
        return "Not answered yet"
    return f"{question.answered_by or 'The couple'}, {question.answered_on}: {question.answer}"


def _agreements(conn: Connection, document_id: UUID, zone: ZoneInfo) -> str:
    return "".join(
        f"\n\nAgreed to version {a.number} by {a.typed_name} ({a.email}) on {a.agreed_on}"
        for a in documents.agreements(conn, document_id, zone)
    )


def _text(text: str) -> list[bytes]:
    return [text.replace("\r\n", "\n").replace("\n", "\r\n").encode()]


def _unused(used: set[str], folder: str, name: str) -> str:
    """Names come from people, so take out anything a computer could read as a folder or refuse to save."""
    clean = re.sub(r'[\\/:*?"<>|\x00-\x1f\x7f]', "_", name)
    clean = re.sub(r"\.{2,}", ".", clean).strip(". ") or "Untitled"
    start, dot, end = clean.rpartition(".")
    if not start:
        start, dot, end = clean, "", ""
    path = folder + clean
    number = 2
    while path.lower() in used:
        path = f"{folder}{start} {number}{dot}{end}"
        number += 1
    used.add(path.lower())
    return path
