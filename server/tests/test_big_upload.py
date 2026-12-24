"""Needs a real server, because how it handles the connection is what matters here."""

import socket
import time
from collections.abc import Iterator
from threading import Thread

import httpx2 as httpx
import pytest
import uvicorn

from tests.world import FORM, SIGN_IN, Phone, World


@pytest.fixture
def address(world: World) -> Iterator[str]:
    with socket.socket() as free:
        free.bind(("127.0.0.1", 0))
        port = free.getsockname()[1]
    server = uvicorn.Server(uvicorn.Config(world.app, port=port, lifespan="off", log_level="error"))
    running = Thread(target=server.run)
    running.start()
    while not server.started:
        time.sleep(0.02)
    yield f"http://127.0.0.1:{port}"
    server.should_exit = True
    running.join()


def test_a_huge_upload_gets_a_clear_page_not_a_broken_connection(world: World, boss: Phone, address: str) -> None:
    path = f"/api/planner/weddings/{world.wedding('Sofia & James')}/files"
    token = boss.form_token()
    cookies = f"{SIGN_IN}={boss.cookies[SIGN_IN]}; {FORM}={token}"
    huge = {"file": ("a.zip", bytes(70 * 1024 * 1024))}
    answer = httpx.post(address + path, files=huge, headers={"Cookie": cookies, "X-Form-Token": token}, timeout=60)
    assert (answer.status_code, answer.json()["problem"]) == (413, "TOO_BIG")

    # Someone whose sign-in ended while they were sending gets an answer too.
    signed_out = {"Cookie": f"{FORM}={token}", "X-Form-Token": token}
    answer = httpx.post(address + path, files=huge, headers=signed_out, timeout=60)
    assert (answer.status_code, answer.json()["problem"]) == (401, "SIGNED_OUT")
    assert world.count("shared_file") == 0
