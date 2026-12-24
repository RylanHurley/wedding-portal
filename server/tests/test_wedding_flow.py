"""The normal day: a wedding is made, the couple types the code and they are in."""

from uuid import UUID

from portal import weddings
from tests.world import Phone, World


def test_the_planner_gets_a_message_to_send_until_the_code_is_used_up(world: World, wedding: UUID, boss: Phone) -> None:
    code = weddings.display_code(world.code(wedding))
    page = boss.json(f"/api/planner/weddings/{wedding}")
    assert page["joinMessage"].startswith("Hi! I made")
    assert f"Open https://localhost/join and type this code: {code}" in page["joinMessage"]
    assert page["openSpots"] == 2
    world.member("Sofia", wedding)
    world.member("James", wedding)
    # The page hides the message once there is no room.
    assert boss.json(f"/api/planner/weddings/{wedding}")["openSpots"] == 0


def test_from_new_wedding_to_a_couple_seeing_it(world: World, boss: Phone) -> None:
    sofia = world.sign_in("Sofia")
    assert boss.follow("/home")[0] == "/planner"
    assert sofia.follow("/home")[0] == "/weddings"
    assert sofia.weddings() == []

    made = boss.post("/api/planner/weddings", {"name": " Sofia & James ", "date": "2027-06-19"})
    assert made.status_code == 201
    wedding = UUID(made.json()["id"])

    typed = weddings.display_code(world.code(wedding)).lower().replace("-", " ")
    assert sofia.join(typed).json() == {"next": "/home"}
    assert [p["email"] for p in boss.json(f"/api/planner/weddings/{wedding}")["people"]] == ["sofia@example.com"]

    assert sofia.weddings() == [str(wedding)]
    page = sofia.json(f"/api/weddings/{wedding}")
    assert page["name"] == "Sofia & James"
    assert page["invitation"]["day"] == "Saturday, the nineteenth of June"


def test_someone_in_two_weddings_gets_a_list(world: World, sofia: Phone) -> None:
    sofia.join(world.code(world.wedding("Priya & Dan")))
    assert {w["name"] for w in sofia.json("/api/weddings")} == {"Priya & Dan", "Sofia & James"}


def test_joining_twice_takes_only_one_spot(world: World, wedding: UUID, sofia: Phone) -> None:
    assert sofia.join(world.code(wedding)).status_code == 200
    assert len(world.run(weddings.people, wedding)) == 1
    assert world.run(weddings.get, wedding).open_spots == 1


def test_bad_input_is_refused_without_saving_anything(world: World, boss: Phone) -> None:
    for name in ("", "   ", "x" * 121):
        answer = boss.post("/api/planner/weddings", {"name": name})
        assert (answer.status_code, answer.json()) == (400, {"problem": "INVALID", "fields": ["name"]})
    assert boss.post("/api/planner/weddings", {"name": "A", "date": "soon"}).status_code == 400
    assert world.count("wedding") == 0
