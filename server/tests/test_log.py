"""What the live server writes down about its visitors."""

import logging

import pytest
import uvicorn

from portal.__main__ import OnlyThePage
from tests.world import World


def test_the_log_has_the_page_but_not_what_was_searched_for(world: World, capsys: pytest.CaptureFixture[str]) -> None:
    log = logging.getLogger("uvicorn.access")
    only_the_page = OnlyThePage()
    # In the same order as the live server: ours first, then uvicorn sets up its log.
    log.addFilter(only_the_page)
    uvicorn.Config(world.app)
    try:
        for address in ("/api/planner/search?q=Sofia", "/login/oauth2/code/google?code=secret&state=x", "/planner"):
            log.info('%s - "%s %s HTTP/%s" %d', "192.0.2.1:0", "GET", address, "1.1", 200)
    finally:
        log.removeFilter(only_the_page)
        log.handlers.clear()
    said = capsys.readouterr().out
    assert '"GET /api/planner/search HTTP/1.1"' in said
    assert '"GET /login/oauth2/code/google HTTP/1.1"' in said
    assert '"GET /planner HTTP/1.1"' in said
    assert "Sofia" not in said
    assert "secret" not in said
