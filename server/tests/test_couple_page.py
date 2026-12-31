"""What the couple sees, plus links, payments and wedding details."""

from datetime import timedelta
from decimal import Decimal
from io import BytesIO
from uuid import UUID

import pytest

from portal import documents, files, links, payments, tasks
from portal.weddings import Audience
from tests.world import Phone, World

GIF = b"GIF89a"


@pytest.fixture
def planning(wedding: UUID) -> str:
    return f"/api/planner/weddings/{wedding}"


@pytest.fixture
def page(wedding: UUID) -> str:
    return f"/api/weddings/{wedding}"


def test_the_card_shows_the_edited_details_and_the_countdown(
    world: World, boss: Phone, sofia: Phone, planning: str, page: str
) -> None:
    soon = (world.today + timedelta(days=10)).isoformat()
    details = {"name": "Sofia & Jim", "date": soon, "place": "The Glasshouse"}
    assert boss.put(planning, details).status_code == 204
    card = sofia.json(page)["invitation"]
    assert (card["second"], card["place"], card["daysToGo"]) == ("Jim", "The Glasshouse", 10)
    boss.put(planning, {"name": "Sofia & Jim", "date": world.today.isoformat(), "place": ""})
    card = sofia.json(page)["invitation"]
    assert (card["place"], card["daysToGo"]) == (None, 0)


def test_the_couple_sees_only_what_is_theirs(world: World, wedding: UUID, sofia: Phone, page: str) -> None:
    world.run(tasks.add, wedding, "Pick readings", None, True)
    world.run(tasks.add, wedding, "Call the florist", None, False)
    world.run(payments.add, wedding, "Deposit", Decimal(1500), None)
    world.run(links.add, wedding, "Mood board", "https://www.canva.com/x", Audience.COUPLE)
    world.run(links.add, wedding, "My prices", "https://example.com/prices", Audience.PLANNER)
    seen = sofia.json(page)
    assert [task["title"] for task in seen["tasks"]] == ["Pick readings"]
    assert [payment["amount"] for payment in seen["payments"]] == ["1500.00"]
    assert [link["title"] for link in seen["links"]] == ["Mood board"]
    text = sofia.get(page).text
    assert "Call the florist" not in text
    assert "My prices" not in text


def test_an_agreement_asks_again_after_a_new_version(world: World, wedding: UUID, sofia: Phone, page: str) -> None:
    def needs_ok() -> bool:
        found: bool = sofia.json(page)["documents"][0]["needsYourOk"]
        return found

    terms = world.run(documents.create, wedding, "Terms")
    world.run(documents.change_settings, wedding, terms, "Terms", Audience.COUPLE, True)
    world.run(documents.publish, wedding, terms, "one")
    assert needs_ok()
    assert sofia.post(f"{page}/documents/{terms}/agree", {"version": 1, "name": "Sofia"}).status_code == 204
    assert not needs_ok()
    world.run(documents.publish, wedding, terms, "two")
    assert needs_ok()


def test_only_real_web_addresses_become_links(world: World, wedding: UUID, boss: Phone, planning: str) -> None:
    for bad in ("javascript:alert(1)", "http://example.com", "data:text/html,x", "canva.com", "https://", ""):
        answer = boss.post(f"{planning}/links", {"title": "x", "url": bad, "audience": "COUPLE"})
        assert (answer.status_code, answer.json()["problem"]) == (400, "BAD_LINK"), bad
    assert world.count("shared_link") == 0
    boss.post(f"{planning}/links", {"title": "Board", "url": "https://www.canva.com/design/a", "audience": "COUPLE"})
    assert world.count("shared_link") == 1


def test_a_payment_shows_as_received_once_the_planner_marks_it(
    world: World, boss: Phone, sofia: Phone, planning: str, page: str
) -> None:
    boss.post(f"{planning}/payments", {"title": "Deposit", "amount": "500", "due": "2027-05-19"})
    deposit = sofia.json(page)["payments"][0]
    assert (deposit["dueDate"], deposit["receivedOn"]) == ("2027-05-19", None)
    assert boss.put(f"{planning}/payments/{deposit['id']}/received", {"received": True}).status_code == 204
    assert sofia.json(page)["payments"][0]["receivedOn"] == world.today.isoformat()
    for bad in ("-5", "0", "1.234", "NaN", "1e30", "lots", ""):
        assert boss.post(f"{planning}/payments", {"title": "Bad", "amount": bad}).status_code == 400, bad
    assert world.count("payment") == 1


def test_a_payment_can_be_corrected_with_the_day_the_money_came(
    world: World, boss: Phone, sofia: Phone, planning: str, page: str
) -> None:
    boss.post(f"{planning}/payments", {"title": "Deposit", "amount": "500", "due": "2027-05-19"})
    address = f"{planning}/payments/{sofia.json(page)['payments'][0]['id']}"
    right = {"title": "Retainer", "amount": "200.50", "due": "", "receivedOn": "2026-11-09"}
    assert boss.put(address, right).status_code == 204
    seen = sofia.json(page)["payments"][0]
    assert (seen["title"], seen["amount"], seen["dueDate"], seen["receivedOn"]) == (
        "Retainer",
        "200.50",
        None,
        "2026-11-09",
    )
    for bad in ({"amount": "0"}, {"title": " "}, {"receivedOn": "soon"}):
        assert boss.put(address, right | bad).status_code == 400, bad
    assert boss.put(address, right | {"receivedOn": ""}).status_code == 204
    assert sofia.json(page)["payments"][0]["receivedOn"] is None
    assert sofia.put(address, right).status_code == 403


def test_links_and_payments_cannot_be_touched_through_a_different_wedding(
    world: World, wedding: UUID, boss: Phone
) -> None:
    world.run(links.add, wedding, "Board", "https://www.canva.com", Audience.COUPLE)
    world.run(payments.add, wedding, "Deposit", Decimal(10), None)
    link = world.run(links.of, wedding)[0].id
    payment = world.run(payments.of, wedding, world.today)[0].id
    other = f"/api/planner/weddings/{world.wedding('Priya & Dan')}"
    assert boss.delete(f"{other}/links/{link}").status_code == 404
    assert boss.delete(f"{other}/payments/{payment}").status_code == 404
    assert boss.put(f"{other}/payments/{payment}/received", {"received": True}).status_code == 404
    changed = {"title": "Mine now", "amount": "1", "due": "", "receivedOn": ""}
    assert boss.put(f"{other}/payments/{payment}", changed).status_code == 404
    assert world.count("shared_link") == 1
    assert world.run(payments.of, wedding, world.today)[0].received_on is None


def test_a_saved_picture_is_still_checked_every_time(world: World, wedding: UUID, sofia: Phone, page: str) -> None:
    picture = files.add(world.db, wedding, "roses.gif", BytesIO(GIF))
    world.run(files.share, wedding, picture, Audience.COUPLE)
    assert [p["name"] for p in sofia.json(page)["pictures"]] == ["roses.gif"]
    address = f"/weddings/{wedding}/files/{picture}"
    first = sofia.get(address)
    assert first.content == GIF
    assert first.headers["cache-control"] == "no-cache, private"
    again = {"If-None-Match": first.headers["etag"]}
    assert sofia.get(address, **again).status_code == 304
    world.run(files.share, wedding, picture, Audience.PLANNER)
    assert sofia.get(address, **again).status_code == 404
