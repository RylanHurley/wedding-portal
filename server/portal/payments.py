"""A record of what is due and what arrived. No money moves through the portal."""

from datetime import date
from decimal import Decimal
from uuid import UUID, uuid4

from psycopg import Connection

from portal.answers import Answer
from portal.database import change_one, rows


class Payment(Answer):
    id: UUID
    title: str
    amount: Decimal
    due_date: date | None
    received_on: date | None
    late: bool


def of(conn: Connection, wedding_id: UUID, today: date) -> list[Payment]:
    return rows(
        conn,
        Payment,
        """
        select id, title, amount, due_date, received_on,
            received_on is null and due_date is not null and due_date < %(today)s as late
        from payment where wedding_id = %(wedding)s order by due_date nulls last, title
        """,
        wedding=wedding_id,
        today=today,
    )


def add(conn: Connection, wedding_id: UUID, title: str, amount: Decimal, due: date | None) -> None:
    conn.execute(
        "insert into payment (id, wedding_id, title, amount, due_date) values (%s, %s, %s, %s, %s)",
        (uuid4(), wedding_id, title, amount, due),
    )


def change(
    conn: Connection,
    wedding_id: UUID,
    payment_id: UUID,
    title: str,
    amount: Decimal,
    due: date | None,
    received_on: date | None,
) -> None:
    change_one(
        conn,
        """
        update payment set title = %(title)s, amount = %(amount)s, due_date = %(due)s, received_on = %(received)s
        where id = %(id)s and wedding_id = %(wedding)s
        """,
        {
            "title": title,
            "amount": amount,
            "due": due,
            "received": received_on,
            "id": payment_id,
            "wedding": wedding_id,
        },
    )


def set_received(conn: Connection, wedding_id: UUID, payment_id: UUID, received: bool, today: date) -> None:
    change_one(
        conn,
        """
        update payment set received_on = case when %(received)s then coalesce(received_on, %(today)s) end
        where id = %(id)s and wedding_id = %(wedding)s
        """,
        {"received": received, "today": today, "id": payment_id, "wedding": wedding_id},
    )


def delete(conn: Connection, wedding_id: UUID, payment_id: UUID) -> None:
    change_one(
        conn,
        "delete from payment where id = %(id)s and wedding_id = %(wedding)s",
        {"id": payment_id, "wedding": wedding_id},
    )
