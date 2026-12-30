"""What the routes ask for by name: the settings, a database connection, who is signed in."""

import inspect
from collections.abc import Callable
from dataclasses import dataclass
from functools import wraps
from typing import Annotated, Any

from fastapi import Depends, Request
from fastapi.routing import APIRoute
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
# A database connection for as long as the route runs. Routers need route_class=TxRoute for it.
Tx = Annotated[Connection, "one transaction"]
MaybeUser = Annotated[User | None, Depends(_maybe_user)]
SignedIn = Annotated[User, Depends(_user)]


class TxRoute(APIRoute):
    """Opens the transaction, runs the route and saves, all in one worker thread and before the answer is sent.

    FastAPI's usual way, a dependency that yields, gives the thread back in between. In a crowd, every thread can
    then be waiting for a connection while everyone who has a connection waits for a thread.
    """

    def __init__(self, path: str, endpoint: Callable[..., Any], **options: Any) -> None:
        super().__init__(path, _in_one_transaction(endpoint), **options)


def _in_one_transaction(route: Callable[..., Any]) -> Callable[..., Any]:
    asks_for = inspect.signature(route)
    if not any(each.annotation == Tx for each in asks_for.parameters.values()):
        return route

    @wraps(route)
    def run(tx_site: Portal, **rest: Any) -> Any:
        with tx_site.db.transaction() as conn:
            return route(conn=conn, **rest)

    # FastAPI reads this to know what to pass in: the same as before, with the site in place of the connection.
    named = [each.replace(kind=inspect.Parameter.KEYWORD_ONLY) for each in asks_for.parameters.values()]
    site = inspect.Parameter("tx_site", inspect.Parameter.KEYWORD_ONLY, annotation=Site)
    run.__signature__ = asks_for.replace(  # type: ignore[attr-defined]
        parameters=[site, *(each for each in named if each.name != "conn")]
    )
    return run


def base_address(request: Request) -> str:
    return str(request.base_url).rstrip("/")
