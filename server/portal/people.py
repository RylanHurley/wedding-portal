"""Accounts, and who is signed in."""

import hashlib
import hmac
import secrets
from dataclasses import dataclass
from datetime import timedelta
from uuid import UUID, uuid4

from psycopg import Connection

from portal.database import row, value

GOOGLE = "https://accounts.google.com"
# The longest a browser will keep a cookie.
LIFE = timedelta(days=400)


@dataclass(frozen=True)
class User:
    """Who is signed in: the planner or one of a couple, never both."""

    person_id: UUID
    is_planner: bool


@dataclass(frozen=True)
class GoogleAccount:
    issuer: str
    subject: str
    email: str | None
    email_verified: bool | None
    name: str | None


class EmailNotVerifiedError(Exception):
    pass


def fingerprint(secret: str) -> str:
    """Kept in the database instead of the secret itself."""
    return hashlib.sha256(secret.encode()).hexdigest()


def matches(secret: str, known: str) -> bool:
    return hmac.compare_digest(fingerprint(secret), known)


def is_planner(email: str | None, admin_email: str) -> bool:
    return email is not None and email.isascii() and email.lower() == admin_email.lower()


# Accounts. The same confirmed email is always the same person.


def with_google(conn: Connection, google: GoogleAccount, admin_email: str) -> User:
    """Only Google is trusted to confirm an email. Some other providers let people put any address on their account."""
    email = google.email
    if google.issuer != GOOGLE or not email or not email.isascii() or google.email_verified is not True:
        raise EmailNotVerifiedError
    name = (google.name or "").strip() or email
    person = value(
        conn, "select person_id from identity where issuer = %(i)s and subject = %(s)s", i=GOOGLE, s=google.subject
    )
    if person is None:
        person = _find_or_create(conn, email, name)
        conn.execute(
            "insert into identity (issuer, subject, person_id) values (%s, %s, %s) on conflict do nothing",
            (GOOGLE, google.subject, person),
        )
    # Follows changes made at Google, unless the new address already belongs to someone else here.
    conn.execute(
        """
        update person set name = %(name)s, email = case when exists (
            select 1 from person other where lower(other.email) = lower(%(email)s) and other.id <> %(id)s)
            then email else %(email)s end
        where id = %(id)s
        """,
        {"name": name, "email": email, "id": person},
    )
    return User(person, is_planner(email, admin_email))


def with_confirmed_email(conn: Connection, email: str, name: str | None) -> User:
    """Never the planner, even with her address. Her side needs Google."""
    return User(_find_or_create(conn, email, (name or "").strip() or email), False)


def exists(conn: Connection, email: str) -> bool:
    return _by_email(conn, email) is not None


def _by_email(conn: Connection, email: str) -> UUID | None:
    found: UUID | None = value(conn, "select id from person where lower(email) = lower(%(email)s)", email=email)
    return found


def _find_or_create(conn: Connection, email: str, name: str) -> UUID:
    """The unique email decides, so two sign-ins at the same moment can't make two accounts."""
    conn.execute(
        "insert into person (id, email, name) values (%s, %s, %s) on conflict (lower(email)) do nothing",
        (uuid4(), email, name),
    )
    person = _by_email(conn, email)
    assert person is not None  # noqa: S101
    return person


# Staying signed in. The browser holds a random cookie and the database knows who it belongs to, so a restart or a
# new version signs nobody out, and deleting the row signs that device out at once.


def start_sign_in(conn: Connection, person_id: UUID, google_email: str | None, old_token: str | None) -> str:
    """Returns the new cookie. Google's email is None for someone who signed in with an emailed code."""
    end_sign_in(conn, old_token)
    conn.execute("delete from sign_in where created_at < now() - %s", (LIFE,))
    token = secrets.token_urlsafe(32)
    conn.execute(
        "insert into sign_in (token_hash, person_id, google_email) values (%s, %s, %s)",
        (fingerprint(token), person_id, google_email),
    )
    return token


def signed_in(conn: Connection, token: str, admin_email: str) -> User | None:
    @dataclass
    class Row:
        person_id: UUID
        google_email: str | None

    found = row(
        conn,
        Row,
        "select person_id, google_email from sign_in where token_hash = %(hash)s and created_at > now() - %(life)s",
        hash=fingerprint(token),
        life=LIFE,
    )
    return User(found.person_id, is_planner(found.google_email, admin_email)) if found else None


def end_sign_in(conn: Connection, token: str | None) -> None:
    if token:
        conn.execute("delete from sign_in where token_hash = %s", (fingerprint(token),))


def end_everywhere(conn: Connection, person_id: UUID) -> None:
    conn.execute("delete from sign_in where person_id = %s", (person_id,))
