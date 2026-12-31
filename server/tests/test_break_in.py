"""Each test is someone trying to get at something that isn't theirs."""

import base64
import json
from concurrent.futures import ThreadPoolExecutor
from uuid import UUID, uuid4

from portal import weddings
from tests.routes import OPEN_TO_EVERYONE, every_route, fill
from tests.world import Phone, World


def open_wedding(phone: Phone, wedding: UUID) -> int:
    return phone.get(f"/api/weddings/{wedding}").status_code


def test_every_page_except_the_public_ones_needs_a_sign_in(world: World) -> None:
    stranger = world.phone()
    checked = 0
    for method, path in every_route(world.app):
        if path in OPEN_TO_EVERYONE:
            continue
        answer = stranger.send(method, fill(path))
        if path.startswith("/api/"):
            assert (answer.status_code, answer.json()["problem"]) == (401, "SIGNED_OUT"), path
        else:
            assert (answer.status_code, answer.headers["location"]) == (302, "/login"), path
        checked += 1
    assert checked >= 60


def test_a_form_with_a_null_character_is_turned_away(world: World, boss: Phone) -> None:
    stranger = world.phone()
    assert stranger.join("AB\0CD").status_code == 400
    assert stranger.ask_for_code("a\0@example.com").status_code == 400
    assert boss.post("/api/planner/weddings", {"name": "A\0B"}).status_code == 400
    # Half of an emoji can't be saved either.
    assert boss.post("/api/planner/weddings", {"name": "A\ud83dB"}).status_code == 400
    assert boss.get("/api/planner/search?q=%00").status_code == 400


def test_clients_cannot_use_any_planner_page(world: World, sofia: Phone) -> None:
    checked = 0
    for method, path in every_route(world.app):
        if not path.startswith(("/planner", "/api/planner")):
            continue
        assert sofia.send(method, fill(path)).status_code == 403, path
        checked += 1
    assert checked >= 50


def test_changing_the_id_in_the_link_does_not_open_another_wedding(world: World, wedding: UUID, sofia: Phone) -> None:
    someone_elses = world.wedding("Priya & Dan")
    world.member("Priya", someone_elses)

    assert open_wedding(sofia, wedding) == 200
    answer = sofia.get(f"/api/weddings/{someone_elses}")
    assert answer.status_code == 404
    assert "Priya" not in answer.text
    # The same answer as for a wedding that doesn't exist.
    assert sofia.get(f"/api/weddings/{uuid4()}").text == answer.text


def test_a_forwarded_code_stops_working_once_the_couple_is_in(
    world: World, wedding: UUID, sofia: Phone, boss: Phone
) -> None:
    world.member("James", wedding)
    stranger = world.sign_in("Stranger")
    assert stranger.join(world.code(wedding)).json()["problem"] == "CODE_USED_UP"
    assert open_wedding(stranger, wedding) == 404

    assert boss.post(f"/api/planner/weddings/{wedding}/let-one-more-in").status_code == 204
    assert stranger.join(world.code(wedding)).status_code == 200
    assert open_wedding(stranger, wedding) == 200
    assert world.run(weddings.get, wedding).open_spots == 0


def test_a_rush_of_people_with_the_code_still_only_gets_two_in(world: World) -> None:
    crowd = [world.sign_in(f"Guest{i}").person_id for i in range(12)]
    # Several rounds, because one rush can miss a mistake by luck.
    with ThreadPoolExecutor(12) as pool:
        for round_ in range(1, 9):
            code = world.code(world.wedding(f"Wedding {round_}"))
            list(pool.map(lambda person, code=code: world.run(weddings.join, person, code), crowd))
            assert world.count("membership") == 2 * round_


def test_removed_people_lose_access_at_once_and_the_old_code_stops_working(
    world: World, wedding: UUID, boss: Phone
) -> None:
    old_code = world.code(wedding)
    jake = world.member("Jake", wedding)
    assert open_wedding(jake, wedding) == 200

    membership = world.membership(jake, wedding)
    assert boss.delete(f"/api/planner/weddings/{wedding}/people/{membership}").status_code == 204
    assert open_wedding(jake, wedding) == 404

    assert jake.join(old_code).json()["problem"] == "WRONG_CODE"
    assert open_wedding(jake, wedding) == 404


def test_a_person_cannot_be_removed_through_a_different_wedding(
    world: World, wedding: UUID, sofia: Phone, boss: Phone
) -> None:
    other = world.wedding("Priya & Dan")
    membership = world.membership(sofia, wedding)
    assert boss.delete(f"/api/planner/weddings/{other}/people/{membership}").status_code == 404
    assert len(world.run(weddings.people, wedding)) == 1


def test_forms_forged_by_another_site_are_refused(world: World, wedding: UUID, boss: Phone) -> None:
    """Another site can make a browser send cookies, but not our token."""
    boss.form_token()
    assert boss.send("POST", "/api/planner/weddings", {"name": "Forged"}, token="").status_code == 403
    someone = world.sign_in("Sofia")
    someone.form_token()
    assert someone.send("POST", "/api/join", {"code": world.code(wedding)}, token="").status_code == 403
    assert world.count("wedding") == 1
    assert world.count("membership") == 0


def test_guessing_codes_locks_the_account_even_if_the_next_guess_is_right(world: World, wedding: UUID) -> None:
    guesser = world.sign_in("Guesser")
    for i in range(10):
        assert guesser.join(f"WRONG{i}").json()["problem"] == "WRONG_CODE"
    answer = guesser.join(world.code(wedding))
    assert (answer.status_code, answer.json()["problem"]) == (429, "LOCKED")
    assert world.count("membership") == 0


def test_guessing_codes_without_an_account_locks_that_address(world: World, wedding: UUID) -> None:
    stranger = world.phone()
    for i in range(60):
        assert stranger.join(f"WRONG{i}").json()["problem"] == "WRONG_CODE"
    # Throwing the cookies away doesn't help.
    assert world.phone().join(world.code(wedding)).json()["problem"] == "LOCKED"


def test_a_new_address_from_the_same_home_does_not_help(world: World, wedding: UUID) -> None:
    for i in range(60):
        assert world.phone(f"2001:db8:1:2::{i:x}").join(f"WRONG{i}").json()["problem"] == "WRONG_CODE"
    right = world.code(wedding)
    assert world.phone("2001:db8:1:2:ffff::1").join(right).json()["problem"] == "LOCKED"
    # Somebody else's home isn't locked with it.
    assert world.phone("2001:db8:1:3::1").join(right).status_code == 200


def holding(phone: Phone, code: str) -> Phone:
    """Writes a wedding code into the phone's own cookie, without ever typing it on the site."""
    steps = base64.urlsafe_b64encode(json.dumps({"wedding_code": code}).encode()).decode()
    phone.cookies.set("__Host-steps", steps, "localhost.local")
    return phone


def test_a_code_written_into_the_cookie_counts_as_a_guess(world: World, wedding: UUID) -> None:
    guesses = [
        lambda phone: phone.get("/api/join/account"),
        lambda phone: phone.ask_for_code("someone@example.com", joining=True),
    ]
    for i in range(60):
        assert guesses[i % 2](holding(world.phone(), f"WRONG{i}")).status_code in (400, 404)
    right = world.code(wedding)
    assert holding(world.phone(), right).get("/api/join/account").status_code == 404
    answer = holding(world.phone(), right).ask_for_code("someone@example.com", joining=True)
    assert (answer.status_code, answer.json()["problem"]) == (429, "LOCKED")
    assert world.phone().join(right).json()["problem"] == "LOCKED"


def test_signing_in_with_guesses_in_the_cookie_locks_the_account(world: World, wedding: UUID) -> None:
    guesser = world.sign_in("Guesser")
    for i in range(10):
        assert holding(guesser, f"WRONG{i}").get("/home").headers["location"] == "/join?problem=WRONG_CODE"
    assert holding(guesser, world.code(wedding)).get("/home").headers["location"] == "/join?problem=LOCKED"
    assert world.count("membership") == 0


def test_someone_with_the_right_code_never_runs_out_of_tries(world: World, wedding: UUID) -> None:
    phone = world.phone()
    assert phone.join(world.code(wedding)).status_code == 200
    for _ in range(70):
        assert phone.get("/api/join/account").status_code == 200
    assert world.count("attempt") == 1


def test_a_replaced_code_stops_working(world: World, wedding: UUID, boss: Phone) -> None:
    old_code = world.code(wedding)
    assert boss.post(f"/api/planner/weddings/{wedding}/code").status_code == 204
    assert world.sign_in("Late").join(old_code).json()["problem"] == "WRONG_CODE"
    assert world.count("membership") == 0


def test_code_typed_into_a_name_is_shown_as_text_not_run(world: World, boss: Phone) -> None:
    """The web tests check the page itself. Here: the data can't be opened as a page, and no foreign script may run."""
    wedding = world.wedding("<script>alert(1)</script>")
    sofia = world.member("Sofia", wedding)
    for phone, path in ((sofia, f"/weddings/{wedding}"), (boss, f"/planner/weddings/{wedding}")):
        data = phone.get(f"/api{path}")
        assert data.headers["content-type"] == "application/json"
        assert data.headers["x-content-type-options"] == "nosniff"
        page = phone.get(path)
        assert "alert(1)" not in page.text
        rules = page.headers["content-security-policy"]
        assert "default-src 'none'" in rules
        assert "script-src 'self';" in rules
        assert "unsafe" not in rules


def test_pages_nobody_has_listed_are_refused(world: World, boss: Phone) -> None:
    for path in ("/actuator/env", "/docs", "/openapi.json", "/api", "/api/nothing"):
        assert boss.get(path).status_code == 403, path
    answer = world.phone().get("/dev-login")
    assert (answer.status_code, answer.headers["location"]) == (302, "/login")
