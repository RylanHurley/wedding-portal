import os
from collections.abc import Iterator
from typing import Any
from uuid import UUID

import pytest
from pydantic import SecretStr

from localdev.internet import FakeInternet
from localdev.postgres import Postgres, create
from portal.settings import Settings
from tests.world import PLANNER_EMAIL, Phone, World

# One database server for the whole run. Tests run side by side, each group in its own database on it.
SERVER = pytest.StashKey[Postgres]()


def pytest_configure(config: pytest.Config) -> None:
    if not hasattr(config, "workerinput") and not config.option.collectonly:
        config.stash[SERVER] = Postgres()


@pytest.hookimpl(optionalhook=True)
def pytest_configure_node(node: Any) -> None:
    node.workerinput["postgres_port"] = node.config.stash[SERVER].port


def pytest_unconfigure(config: pytest.Config) -> None:
    if SERVER in config.stash:
        config.stash[SERVER].stop()


@pytest.fixture(scope="session")
def everything(request: pytest.FixtureRequest) -> Iterator[World]:
    group = os.environ.get("PYTEST_XDIST_WORKER", "alone")
    worker = getattr(request.config, "workerinput", None)
    port = worker["postgres_port"] if worker else request.config.stash[SERVER].port
    create(port, group)
    internet = FakeInternet()
    world = World(
        Settings(
            database_host="127.0.0.1",
            database_port=port,
            database_name=group,
            database_user=Postgres.user,
            database_password=SecretStr(Postgres.password),
            admin_email=PLANNER_EMAIL,
            google_client_id="test",
            google_client_secret=SecretStr("test"),
            google_token_url=internet.address("/token"),
            google_keys_url=internet.address("/keys"),
            email_api_key=SecretStr("test-key"),
            email_from="Portal <codes@example.com>",
            email_api_url=internet.address("/emails"),
        ),
        internet,
    )
    yield world
    world.stop()
    internet.close()


@pytest.fixture
def world(everything: World) -> World:
    everything.reset()
    return everything


@pytest.fixture
def internet(world: World) -> FakeInternet:
    return world.internet


@pytest.fixture
def wedding(world: World) -> UUID:
    return world.wedding("Sofia & James")


@pytest.fixture
def boss(world: World) -> Phone:
    return world.sign_in("Planner")


@pytest.fixture
def sofia(world: World, wedding: UUID) -> Phone:
    return world.member("Sofia", wedding)
