"""The planner asks, either of the two answers, and both sides see the same thing."""

from typing import Any
from uuid import UUID

import pytest

from tests.world import Phone, World


@pytest.fixture
def planning(wedding: UUID) -> str:
    return f"/api/planner/weddings/{wedding}"


@pytest.fixture
def page(wedding: UUID) -> str:
    return f"/api/weddings/{wedding}"


def ask(boss: Phone, planning: str, words: str) -> str:
    assert boss.post(f"{planning}/questions", {"words": words}).status_code == 204
    found: str = next(each["id"] for each in boss.json(planning)["questions"] if each["words"] == words)
    return found


def answer(phone: Phone, page: str, question: str, words: str, instead_of: str | None = None) -> Any:
    return phone.put(f"{page}/questions/{question}/answer", {"answer": words, "insteadOf": instead_of})


def test_the_couple_answers_and_the_planner_sees_what_is_still_waiting(
    world: World, boss: Phone, sofia: Phone, planning: str, page: str
) -> None:
    def waiting() -> int:
        found: int = boss.json("/api/planner")["weddings"][0]["questionsWaiting"]
        return found

    allergies = ask(boss, planning, "Any allergies?")
    ask(boss, planning, "Who holds the rings?")
    assert waiting() == 2
    assert answer(sofia, page, allergies, "One peanut allergy.\nTwo gluten free.").status_code == 204
    assert waiting() == 1

    seen = boss.json(planning)["questions"]
    assert seen == sofia.json(page)["questions"]
    # Waiting ones come first.
    assert [(each["words"], each["answer"], each["answeredBy"]) for each in seen] == [
        ("Who holds the rings?", None, None),
        ("Any allergies?", "One peanut allergy.\nTwo gluten free.", "Sofia"),
    ]
    assert seen[1]["answeredOn"] == world.today.isoformat()


def test_every_question_stays_in_its_own_wedding(
    world: World, boss: Phone, sofia: Phone, planning: str, page: str
) -> None:
    other = world.wedding("Priya & Dan")
    priya = world.member("Priya", other)
    ask(boss, planning, "Any allergies?")
    ask(boss, f"/api/planner/weddings/{other}", "Is your uncle coming?")
    for path in (page, planning):
        phone = sofia if path == page else boss
        assert [each["words"] for each in phone.json(path)["questions"]] == ["Any allergies?"]
    assert [each["words"] for each in priya.json(f"/api/weddings/{other}")["questions"]] == ["Is your uncle coming?"]
    assert [line["questionsWaiting"] for line in boss.json("/api/planner")["weddings"]] == [1, 1]


def test_the_two_of_them_cannot_write_over_each_other_unseen(
    world: World, wedding: UUID, boss: Phone, sofia: Phone, planning: str, page: str
) -> None:
    james = world.member("James", wedding)
    question = ask(boss, planning, "First dance song?")
    assert answer(sofia, page, question, "At Last").status_code == 204
    late = answer(james, page, question, "Thunder Road")
    assert (late.status_code, late.json()["problem"]) == (409, "ANSWERED")
    assert boss.json(planning)["questions"][0]["answer"] == "At Last"
    # Now he has seen hers, so changing it is on purpose.
    assert answer(james, page, question, "Thunder Road", "At Last").status_code == 204
    [seen] = boss.json(planning)["questions"]
    assert (seen["answer"], seen["answeredBy"]) == ("Thunder Road", "James")


def test_a_question_keeps_its_words_once_it_is_answered(boss: Phone, sofia: Phone, planning: str, page: str) -> None:
    question = ask(boss, planning, "Do you want a tent?")
    path = f"{planning}/questions/{question}"
    assert boss.put(path, {"words": "Do you want a tent for $900?"}).status_code == 204
    answer(sofia, page, question, "Yes")
    late = boss.put(path, {"words": "Do you want to skip the tent?"})
    assert (late.status_code, late.json()["problem"]) == (409, "ANSWERED")
    assert boss.json(planning)["questions"][0]["words"] == "Do you want a tent for $900?"
    assert boss.delete(path).status_code == 204
    assert sofia.json(page)["questions"] == []
    assert answer(sofia, page, question, "Yes").status_code == 404


def test_empty_and_endless_words_are_refused(boss: Phone, sofia: Phone, planning: str, page: str) -> None:
    for words in ("", "   ", "x" * 2001):
        assert boss.post(f"{planning}/questions", {"words": words}).status_code == 400
    question = ask(boss, planning, "Colors?")
    for words in ("", " \n ", "x" * 10_001):
        assert answer(sofia, page, question, words).status_code == 400
    assert boss.json(planning)["questions"][0]["answer"] is None


def test_an_answer_stays_after_the_person_leaves(
    world: World, wedding: UUID, boss: Phone, sofia: Phone, planning: str, page: str
) -> None:
    question = ask(boss, planning, "Colors?")
    answer(sofia, page, question, "Sage and cream")
    assert boss.delete(f"{planning}/people/{world.membership(sofia, wedding)}").status_code == 204
    assert boss.json(planning)["questions"][0]["answer"] == "Sage and cream"
    assert answer(sofia, page, question, "Black", "Sage and cream").status_code == 404


def test_search_finds_answers_too(boss: Phone, sofia: Phone, planning: str, page: str) -> None:
    answer(sofia, page, ask(boss, planning, "Any allergies?"), "One peanut allergy")
    [found] = boss.json("/api/planner/search?q=PEANUT")
    assert (found["kind"], found["title"]) == ("Question", "Any allergies?")
