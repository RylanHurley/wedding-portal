"""Signs someone in by sending six digits to their email. They work once, for ten minutes, with five tries."""

import logging
import re
import secrets
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass
from uuid import UUID, uuid4

import httpx2 as httpx

from portal import limits, people, site
from portal.database import Database, row, value
from portal.people import User
from portal.settings import Settings

log = logging.getLogger(__name__)

MINUTES = 10
TRIES = 5


class EmailSender:
    """Sends plain emails through Resend. Without a key, the site only offers Google sign-in."""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings
        self._waiting = ThreadPoolExecutor(max_workers=4, thread_name_prefix="email")

    def send(self, to: str, subject: str, text: str) -> None:
        """Returns at once. The wait would tell a stranger which addresses have an account."""
        self._waiting.submit(self.send_now, to, subject, text)

    def send_now(self, to: str, subject: str, text: str, reply_to: str | None = None) -> bool:
        """Waits for the answer. False if it wasn't sent."""
        mail = {"from": self._settings.email_from, "to": [to], "subject": subject, "text": text}
        try:
            httpx.post(
                self._settings.email_api_url,
                headers={"Authorization": f"Bearer {self._settings.email_api_key.get_secret_value()}"},
                json=mail | ({"reply_to": reply_to} if reply_to else {}),
                timeout=20,
            ).raise_for_status()
        except httpx.HTTPError as e:
            log.error("An email could not be sent: %s", type(e).__name__)
            return False
        return True

    def close(self) -> None:
        self._waiting.shutdown()


def send_code(db: Database, sender: EmailSender, address: str, name: str | None, has_wedding_code: bool) -> UUID | None:
    """None if this address was sent too many already.

    Nothing is really sent unless they have an account or a wedding code, so a bot can't use up the emails. The page
    looks the same either way.
    """
    who = address.lower()
    if not (
        limits.allow(db, "send code", who, 6, limits.HOUR) and limits.allow(db, "send code today", who, 12, limits.DAY)
    ):
        return None
    code_id = uuid4()
    code = f"{secrets.randbelow(1_000_000):06d}"
    with db.transaction() as conn:
        send = has_wedding_code or people.exists(conn, address)
        conn.execute("delete from email_code where expires_at < now()")
        conn.execute(
            """
            insert into email_code (id, email, name, code_hash, sent, expires_at)
            values (%s, %s, %s, %s, %s, now() + make_interval(mins => %s))
            """,
            (code_id, address, name, people.fingerprint(f"{code_id}{code}"), send, MINUTES),
        )
        business = site.get(conn).name
    if send:
        sender.send(
            address,
            f"{code} is your sign-in code",
            f"Your sign-in code is {code}\n\n"
            f"It works for {MINUTES} minutes. Type it on the page where you asked for it, and don't share it with "
            "anyone. Your planner will never ask for it.\n\n"
            "If you didn't ask for this, you can ignore it.\n\n"
            f"{business}\n",
        )
    return code_id


def sign_in(db: Database, code_id: UUID, typed: str) -> User | None:
    """Uses up a try before looking at the answer, so guesses sent at the same moment all count."""

    @dataclass
    class Sent:
        email: str
        name: str | None
        code_hash: str

    with db.transaction() as conn:
        sent = row(
            conn,
            Sent,
            """
            update email_code set tries = tries + 1
            where id = %(id)s and sent and tries < %(tries)s and expires_at > now()
            returning email, name, code_hash
            """,
            id=code_id,
            tries=TRIES,
        )
    if sent is None or not limits.allow(db, "guess code", sent.email.lower(), 20, limits.DAY):
        return None
    if not people.matches(f"{code_id}{re.sub(r'[^0-9]', '', typed)}", sent.code_hash):
        return None
    with db.transaction() as conn:
        if conn.execute("delete from email_code where id = %s", (code_id,)).rowcount != 1:
            return None
        return people.with_confirmed_email(conn, sent.email, sent.name)


def still_works(db: Database, code_id: UUID) -> bool:
    """False once it's too old, used, or out of tries, so the page can offer a new one."""
    with db.transaction() as conn:
        works: bool = value(
            conn,
            "select count(*) = 1 from email_code where id = %(id)s and tries < %(tries)s and expires_at > now()",
            id=code_id,
            tries=TRIES,
        )
    return works
