"""The planner's preview must be the couple's real page: nothing extra, nothing missing, nothing that can change it."""

from dataclasses import dataclass
from datetime import timedelta
from io import BytesIO
from uuid import UUID

import pytest

from portal import documents, files, questions, tasks, weddings
from portal.weddings import Audience
from tests.routes import every_route
from tests.world import Phone, World

GIF = b"GIF89a"


@dataclass
class Things:
    contract: UUID
    draft: UUID
    photo: UUID
    secret: UUID


@pytest.fixture
def things(world: World, wedding: UUID) -> Things:
    in_a_year = world.today + timedelta(days=365)
    world.run(weddings.change, wedding, "Sofia & James", in_a_year, "The barn", world.today)
    world.run(tasks.add, wedding, "Pick readings", None, True)
    world.run(tasks.add, wedding, "Far away", world.today + timedelta(days=240), True)
    world.run(tasks.add, wedding, "Planner only task", None, False)
    world.run(questions.ask, wedding, "Any allergies?")
    contract = world.run(documents.create, wedding, "Contract")
    world.run(documents.change_settings, wedding, contract, "Contract", Audience.COUPLE, True)
    world.run(documents.publish, wedding, contract, "The published words")
    world.run(documents.save_draft, wedding, contract, "Unfinished words")
    draft = world.run(documents.create, wedding, "Not ready yet")
    photo = files.add(world.db, wedding, "Roses.gif", BytesIO(GIF))
    world.run(files.share, wedding, photo, Audience.COUPLE)
    secret = files.add(world.db, wedding, "Budget.gif", BytesIO(GIF))
    return Things(contract, draft, photo, secret)


def test_every_previewed_page_is_the_couples_own_page(
    world: World, wedding: UUID, things: Things, boss: Phone, sofia: Phone
) -> None:
    for page in ("", f"/documents/{things.contract}", "/calendar"):
        theirs = sofia.json(f"/api/weddings/{wedding}{page}")
        preview = boss.json(f"/api/planner/weddings/{wedding}/preview{page}")
        assert preview.pop("previewOf") == "Sofia"
        assert theirs.pop("previewOf") is None
        assert preview == theirs
    # Also after she has agreed to something, because the page says who agreed.
    sofia.post(f"/api/weddings/{wedding}/documents/{things.contract}/agree", {"version": 1, "name": "Sofia Reyes"})
    preview = boss.json(f"/api/planner/weddings/{wedding}/preview/documents/{things.contract}")
    assert preview["agreedAs"] == "Sofia Reyes"


def test_what_is_not_shared_is_not_in_the_preview_either(
    world: World, wedding: UUID, things: Things, boss: Phone
) -> None:
    base = f"/planner/weddings/{wedding}/preview"
    preview = boss.get(f"/api{base}").text
    for shared in ("Pick readings", "Any allergies?", "Contract", "Roses.gif"):
        assert shared in preview
    for private in ("Planner only task", "Not ready yet", "Budget.gif"):
        assert private not in preview
    # Nobody has joined yet, so there is no name to show.
    assert boss.json(f"/api{base}")["previewOf"] is None
    contract = boss.get(f"/api{base}/documents/{things.contract}").text
    assert "The published words" in contract
    assert "Unfinished" not in contract
    assert boss.get(f"{base}/files/{things.photo}").status_code == 200
    assert boss.get(f"{base}/files/{things.secret}").status_code == 404
    assert boss.get(f"/api{base}/documents/{things.draft}").status_code == 404


def test_every_link_in_the_preview_opens_for_the_planner(
    world: World, wedding: UUID, things: Things, boss: Phone
) -> None:
    """The web tests check that these are the addresses the page links to."""
    base = f"/planner/weddings/{wedding}/preview"
    page = boss.json(f"/api{base}")
    addresses = [base, f"{base}/calendar", f"/planner/weddings/{wedding}", "/planner"]
    addresses += [f"{base}/documents/{document['id']}" for document in page["documents"]]
    addresses += [f"{base}/files/{file['id']}" for file in page["pictures"] + page["files"]]
    assert len(addresses) == 6
    for address in addresses:
        assert boss.get(address).status_code == 200, address


def test_looking_cannot_change_anything(world: World, wedding: UUID, things: Things, boss: Phone) -> None:
    """The web tests check that the buttons are switched off."""
    base = f"/api/planner/weddings/{wedding}/preview"
    assert {method for method, path in every_route(world.app) if "/preview" in path} == {"GET"}
    task = world.run(tasks.of_couple, wedding)[0].id
    assert boss.put(f"{base}/tasks/{task}/done", {"done": True}).status_code == 404
    agree = f"{base}/documents/{things.contract}/agree"
    assert boss.post(agree, {"version": 1, "name": "Forged"}).status_code == 404
    question = world.run(questions.of, wedding, world.settings.time_zone)[0].id
    forged = {"answer": "Forged", "insteadOf": None}
    assert boss.put(f"{base}/questions/{question}/answer", forged).status_code == 404
    assert boss.put(f"/api/weddings/{wedding}/questions/{question}/answer", forged).status_code == 403
    # Her own sign-in doesn't open the couple's side either.
    assert boss.put(f"/api/weddings/{wedding}/tasks/{task}/done", {"done": True}).status_code == 403
    assert not any(task.done for task in world.run(tasks.of_couple, wedding))
    assert world.count("agreement") == 0
