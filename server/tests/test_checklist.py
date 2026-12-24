"""The steps every wedding starts with, how their dates follow the wedding, and the calendar."""

from datetime import date, timedelta
from uuid import UUID, uuid4

import pytest

from portal import checklist, tasks, weddings
from portal.checklist import ChecklistItem, Unit
from portal.tasks import Task
from tests.world import Phone, World


@pytest.fixture(autouse=True)
def short_checklist(world: World) -> None:
    world.sql("delete from checklist_item")
    world.run(checklist.add, "Book the venue", 12, Unit.MONTHS, False)
    world.run(checklist.add, "Buy the rings", 3, Unit.MONTHS, True)
    world.run(checklist.add, "Confirm vendors", 2, Unit.WEEKS, False)
    world.run(checklist.add, "Pack the kit", 1, Unit.DAYS, False)
    world.run(checklist.add, "Pick a song", None, Unit.MONTHS, True)


@pytest.fixture
def far(world: World) -> date:
    """A wedding day a year and a half away."""
    return months_after(world.today, 18)


def months_after(day: date, months: int) -> date:
    return Unit.MONTHS.before(day, -months)


def task(world: World, wedding: UUID, title: str) -> Task:
    return next(t for t in world.run(tasks.of, wedding) if t.title == title)


def due(world: World, wedding: UUID, title: str) -> date | None:
    return task(world, wedding, title).due_date


def create(world: World, name: str, day: date | None) -> UUID:
    return world.run(weddings.create, name, day, world.today)


def move(world: World, wedding: UUID, name: str, day: date | None) -> None:
    world.run(weddings.change, wedding, name, day, None, world.today)


def test_every_new_wedding_gets_the_same_steps_dated_from_its_day(world: World, boss: Phone, far: date) -> None:
    made = boss.post("/api/planner/weddings", {"name": "Sofia & James", "date": far.isoformat()})
    wedding = UUID(made.json()["id"])
    assert len(world.run(tasks.of, wedding)) == 5
    assert due(world, wedding, "Book the venue") == months_after(far, -12)
    assert due(world, wedding, "Buy the rings") == months_after(far, -3)
    assert due(world, wedding, "Confirm vendors") == far - timedelta(days=14)
    assert due(world, wedding, "Pack the kit") == far - timedelta(days=1)
    assert due(world, wedding, "Pick a song") is None
    assert [t.title for t in world.run(tasks.of_couple, wedding)] == ["Buy the rings", "Pick a song"]


def test_a_wedding_two_months_away_does_not_start_out_late(world: World, boss: Phone) -> None:
    soon = months_after(world.today, 2)
    wedding = create(world, "Soon & Sooner", soon)
    assert due(world, wedding, "Book the venue") is None
    assert due(world, wedding, "Buy the rings") is None
    assert due(world, wedding, "Confirm vendors") == soon - timedelta(days=14)
    assert not any(t.is_late(world.today) for t in world.run(tasks.of, wedding))
    assert "Book the venue" not in boss.get("/api/planner").text
    assert len(boss.json(f"/api/planner/weddings/{wedding}")["later"]) == 5


def test_the_dates_appear_once_the_wedding_has_one_and_move_with_it(world: World, far: date) -> None:
    wedding = create(world, "No & Date", None)
    assert all(t.due_date is None for t in world.run(tasks.of, wedding))

    move(world, wedding, "No & Date", far)
    assert due(world, wedding, "Book the venue") == months_after(far, -12)
    week_later = far + timedelta(days=7)
    move(world, wedding, "No & Date", week_later)
    assert due(world, wedding, "Book the venue") == months_after(week_later, -12)
    move(world, wedding, "No & Date", None)
    assert due(world, wedding, "Book the venue") is None


def test_a_date_she_picked_stays_put_and_so_does_anything_done(world: World, boss: Phone, far: date) -> None:
    wedding = create(world, "Sofia & James", far)
    picked = world.today + timedelta(days=9)

    def change(title: str, form: dict[str, object]) -> None:
        path = f"/api/planner/weddings/{wedding}/tasks/{task(world, wedding, title).id}"
        assert boss.put(path, form).status_code == 204

    change("Book the venue", {"title": "Book the barn", "due": f"{picked}"})
    change("Buy the rings", {"title": "Buy both rings", "due": f"{months_after(far, -3)}", "forCouple": True})
    world.run(tasks.set_done, wedding, task(world, wedding, "Pack the kit").id, True)
    world.run(tasks.add, wedding, "Typed by hand", world.today + timedelta(days=3), False)

    later = months_after(far, 1)
    move(world, wedding, "Sofia & James", later)
    assert due(world, wedding, "Book the barn") == picked
    assert due(world, wedding, "Buy both rings") == months_after(later, -3), "only the words changed"
    assert due(world, wedding, "Pack the kit") == far - timedelta(days=1)
    assert due(world, wedding, "Typed by hand") == world.today + timedelta(days=3)


def test_something_late_stays_late_when_the_wedding_moves_a_day(world: World, far: date) -> None:
    wedding = create(world, "Sofia & James", far)
    late = world.today - timedelta(days=5)
    world.sql("update task set due_date = %s where title = 'Book the venue'", late)
    move(world, wedding, "Sofia & James", months_after(world.today, 12) - timedelta(days=4))
    moved = due(world, wedding, "Book the venue")
    assert moved is not None
    assert moved < world.today


def test_changing_the_list_only_changes_the_next_weddings(world: World, boss: Phone) -> None:
    def when(item: ChecklistItem) -> str:
        return f"{item.title}: {item.amount} {item.unit}" if item.amount else f"{item.title}: any time"

    before = create(world, "First & Wedding", None)
    venue = world.run(checklist.items)[0].id
    new_venue = {"title": "Tour three venues", "amount": 11, "unit": "MONTHS"}
    assert boss.put(f"/api/planner/checklist/{venue}", new_venue).status_code == 204
    assert boss.post("/api/planner/checklist", {"title": "Write a card", "forCouple": True}).status_code == 204
    rings = world.run(checklist.items)[1].id
    assert boss.delete(f"/api/planner/checklist/{rings}").status_code == 204
    assert [when(item) for item in world.run(checklist.items)] == [
        "Tour three venues: 11 MONTHS",
        "Confirm vendors: 2 WEEKS",
        "Pack the kit: 1 DAYS",
        "Pick a song: any time",
        "Write a card: any time",
    ]
    assert {"Book the venue", "Buy the rings"} <= {t.title for t in world.run(tasks.of, before)}
    after = create(world, "Second & Wedding", None)
    assert sorted(t.title for t in world.run(tasks.of, after)) == [
        "Confirm vendors",
        "Pack the kit",
        "Pick a song",
        "Tour three venues",
        "Write a card",
    ]


def test_a_bad_step_is_refused(world: World, boss: Phone) -> None:
    for bad in (
        {"title": " "},
        {"title": "x", "amount": 0},
        {"title": "x", "amount": 1000},
        {"title": "x", "amount": "two"},
        {"title": "x", "amount": 2, "unit": "YEARS"},
    ):
        assert boss.post("/api/planner/checklist", bad).status_code == 400, bad
    assert boss.put(f"/api/planner/checklist/{uuid4()}", {"title": "x"}).status_code == 404
    assert len(world.run(checklist.items)) == 5


def test_the_planners_calendar_shows_every_wedding_and_the_couples_shows_theirs(world: World, boss: Phone) -> None:
    day = date(world.today.year + 1, 10, 16)
    wedding = create(world, "Sofia & James", day)
    world.run(tasks.add, wedding, "Secret surprise", day - timedelta(days=3), False)
    world.run(tasks.add, wedding, "Steam the veil", day - timedelta(days=2), True)
    other = create(world, "Priya & Dan", day + timedelta(days=1))
    world.run(tasks.add, other, "Dans speech", day - timedelta(days=2), True)
    sofia = world.member("Sofia", wedding)
    month = f"?month={day:%Y-%m}"

    everyone = boss.json(f"/api/planner/calendar{month}")
    assert everyone["title"] == f"October {day.year}"
    days = {d["date"]: d for d in everyone["days"]}
    assert [t["title"] for t in days[f"{day - timedelta(days=3)}"]["tasks"]] == ["Secret surprise"]
    assert "Dans speech" in [t["title"] for t in days[f"{day - timedelta(days=2)}"]["tasks"]]
    assert days[f"{day + timedelta(days=1)}"]["weddings"] == ["Priya & Dan"]

    theirs = sofia.json(f"/api/weddings/{wedding}/calendar{month}")
    days = {d["date"]: d for d in theirs["month"]["days"]}
    assert days[f"{day}"]["weddings"] == ["Your wedding"]
    assert [t["title"] for t in days[f"{day - timedelta(days=2)}"]["tasks"]] == ["Steam the veil"]
    text = sofia.get(f"/api/weddings/{wedding}/calendar{month}").text
    for hidden in ("Secret surprise", "Confirm vendors", "Dan"):
        assert hidden not in text
    assert sofia.get(f"/api/weddings/{other}/calendar").status_code == 404


def test_the_calendar_turns_pages_and_ignores_nonsense(world: World, boss: Phone) -> None:
    year = world.today.year + 1
    january = boss.json(f"/api/planner/calendar?month={year}-01")
    assert (january["previous"], january["next"]) == (f"{year - 1}-12", f"{year}-02")
    assert boss.get("/api/planner/calendar?month=soon").status_code == 400
    assert boss.get("/api/planner/calendar?month=9999-01").status_code == 404
    assert boss.get("/api/planner/calendar").status_code == 200
