from datetime import date
from decimal import Decimal
from io import BytesIO
from uuid import UUID
from zipfile import ZipFile

from portal import documents, files, links, notes, payments, questions, tasks
from portal.weddings import Audience
from tests.world import Phone, World


def download(boss: Phone, today: date) -> dict[str, str]:
    answer = boss.get("/planner/download")
    assert answer.status_code == 200
    assert answer.headers["content-disposition"] == f'attachment; filename="weddings-{today}.zip"'
    with ZipFile(BytesIO(answer.content)) as archive:
        assert archive.testzip() is None
        names = archive.namelist()
        assert len(names) == len(set(names))
        return {name: archive.read(name).decode() for name in names}


def test_holds_everything_the_planner_has(world: World, wedding: UUID, boss: Phone, sofia: Phone) -> None:
    world.run(tasks.add, wedding, "Book the florist", None, False)
    world.run(notes.add, wedding, "Ask about a tent")
    world.run(questions.ask, wedding, "Any allergies?")
    [question] = world.run(questions.of, wedding, world.settings.time_zone)
    world.run(questions.answer, wedding, question.id, sofia.person_id, "One peanut allergy", None)
    world.run(questions.ask, wedding, "Colors?")
    world.run(payments.add, wedding, "Deposit", Decimal(500), None)
    world.run(links.add, wedding, "Board", "https://www.canva.com/a", Audience.COUPLE)
    files.add(world.db, wedding, "Seating.pdf", BytesIO(b"seats"))
    terms = world.run(documents.create, wedding, "Terms")
    world.run(documents.change_settings, wedding, terms, "Terms", Audience.COUPLE, True)
    world.run(documents.publish, wedding, terms, "The terms")
    sofia.post(f"/api/weddings/{wedding}/documents/{terms}/agree", {"version": 1, "name": "Sofia Reyes"})
    world.run(documents.save_draft, wedding, terms, "Better terms")

    zipped = download(boss, world.today)
    overview = zipped["Sofia & James/Wedding.txt"]
    for part in ("sofia@example.com", "Book the florist", "Ask about a tent", "Deposit, $500.00", "canva.com/a"):
        assert part in overview
    for part in (f"- Any allergies?\r\n  Sofia, {world.today}: One peanut allergy", "- Colors?\r\n  Not answered yet"):
        assert part in overview
    assert "The terms" in zipped["Sofia & James/Documents/Terms.txt"]
    assert "Agreed to version 1 by Sofia Reyes" in zipped["Sofia & James/Documents/Terms.txt"]
    assert zipped["Sofia & James/Documents/Terms (draft).txt"] == "Better terms"
    assert zipped["Sofia & James/Files/Seating.pdf"] == "seats"
    assert len(zipped) == 4


def test_same_names_do_not_overwrite_and_odd_names_stay_in_their_folder(world: World, boss: Phone) -> None:
    odd = world.wedding('../../Sofia: "J"')
    world.wedding("Priya & Dan")
    world.wedding("priya & dan")
    files.add(world.db, odd, "a.pdf", BytesIO(b"x"))
    files.add(world.db, odd, "A.pdf", BytesIO(b"y"))
    world.run(documents.save_draft, odd, world.run(documents.create, odd, "..\\x"), "hi")
    zipped = download(boss, world.today)
    assert len({name.lower() for name in zipped}) == 6
    assert not any(".." in name or "\\" in name or name.startswith("/") for name in zipped)
    assert len([name for name in zipped if name.lower().startswith("priya & dan")]) == 2


def test_anyone_can_ask_if_the_site_is_up(world: World) -> None:
    answer = world.phone().get("/health")
    assert (answer.status_code, answer.text) == (200, "ok")


def test_the_copies_page_names_whatever_is_late(world: World) -> None:
    """The change log is always late here: this database sends none. ops/check-container.sh tests the real thing."""
    phone = world.phone()
    answer = phone.get("/health/copies")
    assert (answer.status_code, answer.text) == (503, "late: change log, nightly copy, restore test")
    try:
        world.sql("insert into copy_check values ('nightly', now() - interval '25 hours'), ('restored', now())")
        assert phone.get("/health/copies").text == "late: change log"
        world.sql("update copy_check set at = now() - interval '9 days'")
        assert phone.get("/health/copies").text == "late: change log, nightly copy, restore test"
    finally:
        world.sql("delete from copy_check")
