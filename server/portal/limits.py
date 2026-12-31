"""Slows down guessing. Kept in the database, so a restart doesn't hand out fresh tries."""

from datetime import timedelta
from ipaddress import IPv6Address, ip_address, ip_network

from fastapi import Request

from portal.database import Database, value

HOUR = timedelta(hours=1)
DAY = timedelta(days=1)


def visitor(request: Request) -> str:
    """Who to count tries for when nobody is signed in: the internet address they come from.

    With the newer, longer addresses (IPv6) one home gets a whole block and can pick a new one for every try, so the
    block counts as one visitor.
    """
    host = request.client.host if request.client else "unknown"
    try:
        address = ip_address(host)
    except ValueError:
        return host
    if isinstance(address, IPv6Address):
        return str(address.ipv4_mapped or ip_network((address.packed, 64), strict=False))
    return host


def allow(db: Database, action: str, who: str, most: int, window: timedelta) -> bool:
    """Counts this try first and looks second, so tries sent at the same moment can't slip past together."""
    with db.transaction() as conn:
        conn.execute("delete from attempt where at < now() - interval '1 day'")
        conn.execute("insert into attempt (action, who) values (%s, %s)", (action, who))
    with db.transaction() as conn:
        tries: int = value(
            conn,
            "select count(*) from attempt where action = %(action)s and who = %(who)s and at > now() - %(window)s",
            action=action,
            who=who,
            window=window,
        )
    return tries <= most


def give_back(db: Database, action: str, who: str) -> None:
    """For a try that turned out to be right, so someone who does nothing wrong never runs out."""
    with db.transaction() as conn:
        conn.execute(
            """
            delete from attempt where ctid = (
                select ctid from attempt where action = %s and who = %s order by at desc limit 1)
            """,
            (action, who),
        )
