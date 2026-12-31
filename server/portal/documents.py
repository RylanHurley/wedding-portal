"""Documents with a private draft and numbered published versions."""

from dataclasses import dataclass
from datetime import date
from typing import LiteralString
from uuid import UUID, uuid4
from zoneinfo import ZoneInfo

from psycopg import Connection

from portal.answers import Answer
from portal.database import change_one, row, rows, value
from portal.errors import NotFoundError
from portal.weddings import Audience

# Dates are in the planner's time zone.
SELECT: LiteralString = """
    select d.id, d.title, d.draft, d.audience, d.needs_agreement,
        v.number as version, v.body, (v.published_at at time zone %(zone)s)::date as published_on
    from document d
    left join lateral (
        select number, body, published_at from document_version
        where document_id = d.id order by number desc limit 1) v on true
    where d.wedding_id = %(wedding)s
"""


@dataclass(frozen=True)
class Document:
    """With its newest published version. Version, body and date are None until it is first published."""

    id: UUID
    title: str
    draft: str | None
    audience: Audience
    needs_agreement: bool
    version: int | None
    body: str | None
    published_on: date | None

    @property
    def editor_text(self) -> str:
        """What the planner sees in the editor: unfinished work if there is any."""
        return self.draft if self.draft is not None else self.body or ""

    @property
    def couple_can_see(self) -> bool:
        return self.version is not None and self.audience == Audience.COUPLE


class Agreement(Answer):
    person_id: UUID
    number: int
    typed_name: str
    email: str
    agreed_on: date


def of(conn: Connection, wedding_id: UUID, zone: ZoneInfo) -> list[Document]:
    return rows(conn, Document, SELECT + " order by d.title", wedding=wedding_id, zone=zone.key)


def get(conn: Connection, wedding_id: UUID, document_id: UUID, zone: ZoneInfo) -> Document:
    found = row(conn, Document, SELECT + " and d.id = %(id)s", wedding=wedding_id, id=document_id, zone=zone.key)
    if found is None:
        raise NotFoundError
    return found


def create(conn: Connection, wedding_id: UUID, title: str) -> UUID:
    """A new document is a draft, so nobody but the planner sees it until she publishes."""
    document_id = uuid4()
    conn.execute(
        """
        insert into document (id, wedding_id, title, draft, audience, needs_agreement)
        values (%s, %s, %s, '', 'COUPLE', false)
        """,
        (document_id, wedding_id, title),
    )
    return document_id


def change_settings(
    conn: Connection, wedding_id: UUID, document_id: UUID, title: str, audience: Audience, needs_agreement: bool
) -> None:
    change_one(
        conn,
        """
        update document set title = %(title)s, audience = %(audience)s, needs_agreement = %(agree)s
        where id = %(id)s and wedding_id = %(wedding)s
        """,
        {"title": title, "audience": audience, "agree": needs_agreement, "id": document_id, "wedding": wedding_id},
    )


def save_draft(conn: Connection, wedding_id: UUID, document_id: UUID, text: str | None) -> None:
    """The couple keeps seeing the last published version."""
    change_one(
        conn,
        "update document set draft = %(draft)s where id = %(id)s and wedding_id = %(wedding)s",
        {"draft": text, "id": document_id, "wedding": wedding_id},
    )


def discard_draft(conn: Connection, wedding_id: UUID, document_id: UUID) -> None:
    change_one(
        conn,
        """
        update document set draft = null where id = %(id)s and wedding_id = %(wedding)s
            and exists (select 1 from document_version where document_id = %(id)s)
        """,
        {"id": document_id, "wedding": wedding_id},
    )


def publish(conn: Connection, wedding_id: UUID, document_id: UUID, text: str) -> None:
    # Clearing the draft also locks the row, so two publishes can't take the same number.
    save_draft(conn, wedding_id, document_id, None)
    conn.execute(
        """
        insert into document_version (document_id, number, body)
        select %(id)s, coalesce(max(number), 0) + 1, %(body)s from document_version where document_id = %(id)s
        """,
        {"id": document_id, "body": text},
    )


def delete(conn: Connection, wedding_id: UUID, document_id: UUID) -> bool:
    """False if someone has agreed to it. Those records stay, so the planner can hide it instead."""
    if (
        value(
            conn,
            "select id from document where id = %(id)s and wedding_id = %(wedding)s for update",
            id=document_id,
            wedding=wedding_id,
        )
        is None
    ):
        raise NotFoundError
    if value(conn, "select count(*) from agreement where document_id = %(id)s", id=document_id):
        return False
    conn.execute("delete from document where id = %s", (document_id,))
    return True


def agreements(conn: Connection, document_id: UUID, zone: ZoneInfo) -> list[Agreement]:
    return rows(
        conn,
        Agreement,
        """
        select a.person_id, a.number, a.typed_name, p.email, (a.agreed_at at time zone %(zone)s)::date as agreed_on
        from agreement a join person p on p.id = a.person_id
        where a.document_id = %(id)s order by a.number desc, a.agreed_at
        """,
        id=document_id,
        zone=zone.key,
    )


# The couple


def of_couple(conn: Connection, wedding_id: UUID, zone: ZoneInfo) -> list[Document]:
    return [document for document in of(conn, wedding_id, zone) if document.couple_can_see]


def get_for_couple(conn: Connection, wedding_id: UUID, document_id: UUID, zone: ZoneInfo) -> Document:
    document = get(conn, wedding_id, document_id, zone)
    if not document.couple_can_see:
        raise NotFoundError
    return document


def agreement(conn: Connection, document: Document, zone: ZoneInfo) -> Agreement | None:
    """One of the couple agrees for both. Not for an older version, and not from someone who was removed since."""
    return row(
        conn,
        Agreement,
        """
        select a.person_id, a.number, a.typed_name, p.email, (a.agreed_at at time zone %(zone)s)::date as agreed_on
        from agreement a join person p on p.id = a.person_id join document d on d.id = a.document_id
            join membership m on m.wedding_id = d.wedding_id and m.person_id = a.person_id
        where a.document_id = %(id)s and a.number = %(version)s order by a.agreed_at limit 1
        """,
        id=document.id,
        version=document.version,
        zone=zone.key,
    )


def agree(
    conn: Connection, wedding_id: UUID, document_id: UUID, version: int, person_id: UUID, name: str, zone: ZoneInfo
) -> bool:
    """False if a newer version came out while they were reading, so nobody agrees to text they didn't see."""
    conn.execute("select id from document where id = %s for update", (document_id,))
    document = get_for_couple(conn, wedding_id, document_id, zone)
    if not document.needs_agreement:
        raise NotFoundError
    if document.version != version:
        return False
    conn.execute(
        """
        insert into agreement (document_id, number, person_id, typed_name) values (%s, %s, %s, %s)
        on conflict do nothing
        """,
        (document_id, version, person_id, name),
    )
    return True
