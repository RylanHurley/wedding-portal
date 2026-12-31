"""To-dos, private notes and documents, including who must not see them."""

from datetime import timedelta
from io import BytesIO
from uuid import UUID

import pytest

from portal import documents, files, notes, questions, tasks
from portal.documents import Agreement, Document
from portal.weddings import Audience
from tests.routes import every_route, fill
from tests.world import Phone, World


@pytest.fixture
def other(world: World) -> UUID:
    return world.wedding("Priya & Dan")


@pytest.fixture
def planning(wedding: UUID) -> str:
    return f"/api/planner/weddings/{wedding}"


@pytest.fixture
def page(wedding: UUID) -> str:
    return f"/api/weddings/{wedding}"


def published(world: World, wedding: UUID, audience: Audience, text: str) -> UUID:
    made = world.run(documents.create, wedding, "Timeline")
    world.run(documents.change_settings, wedding, made, "Timeline", audience, True)
    world.run(documents.publish, wedding, made, text)
    return made


def document(world: World, wedding: UUID, document_id: UUID) -> Document:
    return world.run(documents.get, wedding, document_id, world.settings.time_zone)


def agreements(world: World, document_id: UUID) -> list[Agreement]:
    return world.run(documents.agreements, document_id, world.settings.time_zone)


def asked(world: World, wedding: UUID, words: str) -> UUID:
    world.run(questions.ask, wedding, words)
    found: UUID = world.sql("select id from question where wedding_id = %s and words = %s", wedding, words)
    return found


def test_no_wedding_page_opens_for_someone_in_another_wedding(world: World, wedding: UUID, other: UUID) -> None:
    priya = world.member("Priya", other)
    file = files.add(world.db, wedding, "budget.pdf", BytesIO(b"\1"))
    world.run(files.share, wedding, file, Audience.COUPLE)
    ids = {
        "wedding_id": wedding,
        "document_id": published(world, wedding, Audience.COUPLE, "secret plan"),
        "task_id": world.run(tasks.add, wedding, "Pick a cake", None, True),
        "file_id": file,
        "question_id": asked(world, wedding, "Who holds the rings?"),
    }
    # What each change needs to be a correct request, so only the wedding can be the reason it's refused.
    bodies = {"done": {"done": True}, "agree": {"version": 1, "name": "Priya"}}
    bodies["answer"] = {"answer": "Me", "insteadOf": None}
    checked = 0
    for method, path in every_route(world.app):
        if not path.startswith(("/weddings/{wedding_id}", "/api/weddings/{wedding_id}")):
            continue
        assert all(f"{{{gap}}}" in path for gap in ids if gap in path), f"this test must know every id in {path}"
        body = bodies[path.split("/")[-1]] if method != "GET" else None
        assert priya.send(method, fill(path, ids), body).status_code == 404, path
        checked += 1
    assert checked == 7
    assert not world.run(tasks.of, wedding)[0].done
    assert world.sql("select answer from question") is None
    assert world.count("agreement") == 0


def test_private_notes_never_reach_a_client_page(
    world: World, wedding: UUID, boss: Phone, sofia: Phone, planning: str, page: str
) -> None:
    world.run(notes.add, wedding, "their mom is hard to deal with")
    plan = published(world, wedding, Audience.COUPLE, "plan")
    assert "hard to deal with" in boss.get(planning).text
    for path in ("/api/weddings", page, f"{page}/documents/{plan}", f"{page}/calendar"):
        answer = sofia.get(path)
        assert answer.status_code == 200
        assert "hard to deal with" not in answer.text


def test_clients_keep_seeing_the_published_version_while_the_planner_drafts(
    world: World, wedding: UUID, boss: Phone, sofia: Phone, planning: str, page: str
) -> None:
    timeline = f"/documents/{world.run(documents.create, wedding, 'Timeline')}"
    boss.put(f"{planning}{timeline}/draft", {"text": "first try"})
    assert sofia.get(page + timeline).status_code == 404
    assert "Timeline" not in sofia.get(page).text

    boss.post(f"{planning}{timeline}/publish", {"text": "ceremony at 3"})
    boss.put(f"{planning}{timeline}/draft", {"text": "ceremony at 4"})
    assert boss.json(planning + timeline)["editorText"] == "ceremony at 4"
    assert sofia.json(page + timeline)["body"] == "ceremony at 3"
    assert "ceremony at 4" not in sofia.get(page + timeline).text

    boss.post(f"{planning}{timeline}/publish", {"text": "ceremony at 4"})
    seen = sofia.json(page + timeline)
    assert (seen["body"], seen["version"]) == ("ceremony at 4", 2)


def test_throwing_away_a_draft_brings_back_the_published_text(
    world: World, wedding: UUID, boss: Phone, planning: str
) -> None:
    timeline = published(world, wedding, Audience.COUPLE, "good")
    world.run(documents.save_draft, wedding, timeline, "bad idea")
    assert boss.delete(f"{planning}/documents/{timeline}/draft").status_code == 204
    assert document(world, wedding, timeline).editor_text == "good"
    never = world.run(documents.create, wedding, "Never published")
    assert boss.delete(f"{planning}/documents/{never}/draft").status_code == 404


def test_the_couple_cannot_open_a_hidden_document(
    world: World, wedding: UUID, boss: Phone, sofia: Phone, planning: str, page: str
) -> None:
    budget = f"/documents/{published(world, wedding, Audience.COUPLE, 'budget')}"
    assert sofia.get(page + budget).status_code == 200
    assert boss.put(planning + budget, {"title": "Timeline", "audience": "PLANNER"}).status_code == 204
    assert sofia.get(page + budget).status_code == 404
    assert "Timeline" not in sofia.get(page).text


def test_an_agreement_counts_only_for_the_version_they_read(
    world: World, wedding: UUID, sofia: Phone, page: str
) -> None:
    terms = published(world, wedding, Audience.COUPLE, "version one terms")
    path = f"{page}/documents/{terms}"
    world.run(documents.publish, wedding, terms, "version two terms")
    late = sofia.post(f"{path}/agree", {"version": 1, "name": "Sofia Reyes"})
    assert (late.status_code, late.json()["problem"]) == (409, "NEWER_VERSION")
    assert agreements(world, terms) == []

    sofia.post(f"{path}/agree", {"version": 2, "name": "Sofia Reyes"})
    sofia.post(f"{path}/agree", {"version": 2, "name": "Changed Name"})
    assert [(a.number, a.typed_name) for a in agreements(world, terms)] == [(2, "Sofia Reyes")]
    assert sofia.json(path)["agreedAs"] == "Sofia Reyes"

    world.run(documents.publish, wedding, terms, "version three terms")
    seen = sofia.json(path)
    assert (seen["canAgree"], seen["agreedAs"]) == (True, None)
    assert len(agreements(world, terms)) == 1


def test_one_of_the_couple_agrees_for_both(
    world: World, wedding: UUID, sofia: Phone, boss: Phone, planning: str, page: str
) -> None:
    james = world.member("James", wedding)
    terms = published(world, wedding, Audience.COUPLE, "terms")
    path = f"{page}/documents/{terms}"

    def asked_to_agree(phone: Phone) -> bool:
        needs: bool = phone.json(page)["documents"][0]["needsYourOk"]
        assert needs == (phone.json(path)["agreedAs"] is None)
        return needs

    assert (asked_to_agree(sofia), asked_to_agree(james)) == (True, True)
    james.post(f"{path}/agree", {"version": 1, "name": "James Cole"})
    assert (asked_to_agree(sofia), asked_to_agree(james)) == (False, False)
    assert sofia.json(path)["agreedAs"] == "James Cole"

    # He turns out to be the wrong James. What he agreed to stays on record, but it isn't the couple's answer.
    assert boss.delete(f"{planning}/people/{world.membership(james, wedding)}").status_code == 204
    assert asked_to_agree(sofia)
    assert len(agreements(world, terms)) == 1


def test_dates_use_the_planners_time_zone_not_the_servers(world: World, wedding: UUID, sofia: Phone, page: str) -> None:
    path = f"{page}/documents/{published(world, wedding, Audience.COUPLE, 'terms')}"
    sofia.post(f"{path}/agree", {"version": 1, "name": "Sofia"})
    world.sql("update document_version set published_at = '2027-01-02T03:00:00Z'")
    world.sql("update agreement set agreed_at = '2027-01-03T03:00:00Z'")
    seen = sofia.json(path)
    assert (seen["updatedOn"], seen["agreedOn"]) == ("2027-01-01", "2027-01-02")


def test_a_document_someone_agreed_to_cannot_be_deleted(
    world: World, wedding: UUID, boss: Phone, sofia: Phone, planning: str, page: str
) -> None:
    terms = published(world, wedding, Audience.COUPLE, "terms")
    sofia.post(f"{page}/documents/{terms}/agree", {"version": 1, "name": "Sofia"})
    refused = boss.delete(f"{planning}/documents/{terms}")
    assert (refused.status_code, refused.json()["problem"]) == (409, "AGREED")
    assert len(agreements(world, terms)) == 1

    unsigned = f"{planning}/documents/{published(world, wedding, Audience.COUPLE, 'draft')}"
    assert boss.delete(unsigned).status_code == 204
    assert boss.get(unsigned).status_code == 404


def test_the_couple_can_tick_only_their_own_to_dos(world: World, wedding: UUID, sofia: Phone, page: str) -> None:
    planners = world.run(tasks.add, wedding, "Call the florist", None, False)
    assert "florist" not in sofia.get(page).text
    theirs = world.run(tasks.add, wedding, "Send the guest count", None, True)
    assert sofia.put(f"{page}/tasks/{planners}/done", {"done": True}).status_code == 404
    world.run(tasks.delete, wedding, planners)

    assert len(world.run(tasks.all_open)) == 1
    assert sofia.put(f"{page}/tasks/{theirs}/done", {"done": True}).status_code == 204
    assert world.run(tasks.all_open) == []


def test_planner_home_lists_open_to_dos_from_every_wedding_by_date(
    world: World, wedding: UUID, other: UUID, boss: Phone
) -> None:
    path = "/api/planner/weddings"
    later, overdue = world.today + timedelta(days=30), world.today - timedelta(days=3)
    boss.post(f"{path}/{wedding}/tasks", {"title": "Later", "due": later.isoformat()})
    boss.post(f"{path}/{other}/tasks", {"title": "Overdue", "due": overdue.isoformat()})
    boss.post(f"{path}/{other}/tasks", {"title": "No date"})
    assert [t.title for t in world.run(tasks.all_open)] == ["Overdue", "Later", "No date"]
    first = boss.json("/api/planner")["tasks"][0]
    assert (first["title"], first["late"], first["weddingName"]) == ("Overdue", True, "Priya & Dan")


def test_nothing_can_be_changed_through_a_different_wedding(
    world: World, wedding: UUID, other: UUID, boss: Phone
) -> None:
    timeline = published(world, wedding, Audience.COUPLE, "text")
    world.run(notes.add, wedding, "note")
    wrong = f"/api/planner/weddings/{other}"
    task = f"{wrong}/tasks/{world.run(tasks.add, wedding, 'Task', None, True)}"
    note = f"{wrong}/notes/{world.run(notes.of, wedding)[0].id}"
    question = f"{wrong}/questions/{asked(world, wedding, 'Question')}"
    doc = f"{wrong}/documents/{timeline}"
    for answer in (
        boss.put(f"{task}/done", {"done": True}),
        boss.put(task, {"title": "changed"}),
        boss.delete(task),
        boss.put(note, {"body": "changed"}),
        boss.delete(note),
        boss.put(question, {"words": "changed"}),
        boss.delete(question),
        boss.get(doc),
        boss.put(f"{doc}/draft", {"text": "changed"}),
        boss.delete(f"{doc}/draft"),
        boss.post(f"{doc}/publish", {"text": "changed"}),
        boss.put(doc, {"title": "x", "audience": "COUPLE"}),
        boss.delete(doc),
    ):
        assert answer.status_code == 404, answer.request.url
    assert document(world, wedding, timeline).version == 1
    assert [n.body for n in world.run(notes.of, wedding)] == ["note"]
    assert world.sql("select words from question") == "Question"
    assert [t.title for t in world.run(tasks.of, wedding)] == ["Task"]
