"""Slows down guessing. Kept in the database, so a restart doesn't hand out fresh tries."""

from datetime import timedelta

from portal.database import Database, value

HOUR = timedelta(hours=1)
DAY = timedelta(days=1)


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
