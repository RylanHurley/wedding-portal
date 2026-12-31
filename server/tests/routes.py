"""Every address the site answers, so a new one can't be forgotten by the break-in tests."""

import re
from collections.abc import Mapping
from uuid import uuid4

from fastapi import FastAPI
from fastapi.routing import iter_route_contexts

OPEN_TO_EVERYONE = {
    "/",
    "/privacy",
    "/photo",
    "/icon.png",
    "/photo/{spot}",
    "/write",
    "/login",
    "/login/code",
    "/join",
    "/join/account",
    "/health",
    "/health/copies",
    "/oauth2/authorization/google",
    "/login/oauth2/code/google",
    "/api/me",
    "/api/join",
    "/api/join/account",
    "/api/login/email",
    "/api/login/code",
    "/api/logout",
    "/assets",
    "/css",
    "/fonts",
    "/img",
}


def every_route(app: FastAPI) -> list[tuple[str, str]]:
    """Each method and address, like ("GET", "/weddings/{wedding_id}")."""
    found = []
    for route in iter_route_contexts(app.routes):
        assert route.path, f"this test doesn't know what {route} is"
        found += [(method, route.path) for method in sorted(route.methods or {"GET"}) if method != "HEAD"]
    return found


def fill(path: str, ids: Mapping[str, object] | None = None) -> str:
    """Puts an id in every gap. Ones not given are made up."""
    return re.sub(r"\{(\w+)[^}]*\}", lambda gap: str((ids or {}).get(gap[1], uuid4())), path)
