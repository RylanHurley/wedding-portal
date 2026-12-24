"""What the routes ask for by name: the settings, a database connection, who is signed in."""

from collections.abc import Iterator
from dataclasses import dataclass
from typing import Annotated

from fastapi import Depends, Request
from psycopg import Connection

from portal.cookies import Cookies
from portal.database import Database
from portal.email import EmailSender
from portal.errors import NotFoundError
from portal.google import Google
from portal.people import User
from portal.settings import Settings
from portal.shell import Shell


@dataclass(frozen=True)
class Portal:
    """The parts that live as long as the server does."""

    settings: Settings
    db: Database
    cookies: Cookies
    email: EmailSender
    google: Google
    shell: Shell


def _portal(request: Request) -> Portal:
    portal: Portal = request.app.state.portal
    return portal


def _transaction(portal: Annotated[Portal, Depends(_portal)]) -> Iterator[Connection]:
    with portal.db.transaction() as conn:
        yield conn


def _maybe_user(request: Request) -> User | None:
    """Looked up by the gate."""
    user: User | None = request.state.user
    return user


def _user(request: Request) -> User:
    user = _maybe_user(request)
    if user is None:
        raise NotFoundError
    return user


Site = Annotated[Portal, Depends(_portal)]
# "function" saves before the answer is sent, so a page that asks again right away sees its own change.
Tx = Annotated[Connection, Depends(_transaction, scope="function")]
MaybeUser = Annotated[User | None, Depends(_maybe_user)]
SignedIn = Annotated[User, Depends(_user)]


def base_address(request: Request) -> str:
    return str(request.base_url).rstrip("/")
