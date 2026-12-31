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


def test_the_planner_sees_when_someone_was_turned_away(world: World, wedding: UUID, sofia: Phone, boss: Phone) -> None:
    path = f"/api/planner/weddings/{wedding}"
    code = world.code(wedding)

    def told() -> bool:
        [line] = boss.json("/api/planner")["weddings"]
        assert line["turnedAway"] == boss.json(path)["turnedAway"]
        return bool(line["turnedAway"])

    world.member("James", wedding)
    assert sofia.join(code).status_code == 200  # Already in, so nobody was turned away.
    assert world.phone().join("ABCD-2345").json()["problem"] == "WRONG_CODE"
    assert not told()

    # Someone without an account yet, then someone signed in.
    assert world.phone().join(code).json()["problem"] == "CODE_USED_UP"
    assert told()
    assert boss.delete(f"{path}/turned-away").status_code == 204
    assert not told()
    cousin = world.sign_in("Cousin")
    assert cousin.join(code).json()["problem"] == "CODE_USED_UP"
    assert told()

    assert boss.post(f"{path}/let-one-more-in").status_code == 204
    assert not told()
    assert cousin.join(code).status_code == 200

    # A new code answers it too: the one they have is dead.
    assert world.phone().join(code).json()["problem"] == "CODE_USED_UP"
    assert boss.post(f"{path}/code").status_code == 204
    assert not told()


def test_removing_someone_frees_their_spot_but_a_couple_stays_two(world: World, wedding: UUID, boss: Phone) -> None:
    path = f"/api/planner/weddings/{wedding}"

    def remove(phone: Phone) -> int:
        assert boss.delete(f"{path}/people/{world.membership(phone, wedding)}").status_code == 204
        spots: int = boss.json(path)["openSpots"]
        return spots

    sofia, james = world.member("Sofia", wedding), world.member("James", wedding)
    assert remove(james) == 1

    # Room made for the right email first, and then the wrong one removed: still one spot, not two.
    wrong = world.member("Wrong", wedding)
    boss.post(f"{path}/let-one-more-in")
    assert remove(wrong) == 1
    james = world.member("James", wedding)

    # A third person was let in on purpose. Without them it's the couple again, so there is no spot to fill.
    boss.post(f"{path}/let-one-more-in")
    assert remove(world.member("Cousin", wedding)) == 0
    assert remove(james) == 1
    assert remove(sofia) == 2


def test_bad_input_is_refused_without_saving_anything(world: World, boss: Phone) -> None:
    for name in ("", "   ", "x" * 121):
        answer = boss.post("/api/planner/weddings", {"name": name})
        assert (answer.status_code, answer.json()) == (400, {"problem": "INVALID", "fields": ["name"]})
    assert boss.post("/api/planner/weddings", {"name": "A", "date": "soon"}).status_code == 400
    assert world.count("wedding") == 0
