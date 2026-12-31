"""Making an account, signing in with Google or an emailed code, and staying signed in."""

import time
from concurrent.futures import ThreadPoolExecutor
from datetime import timedelta
from urllib.parse import parse_qs, urlsplit
from uuid import UUID

import pytest
from httpx2 import Response

from localdev.internet import FakeInternet, wait_until
from portal import email, limits, people, weddings
from portal.people import GOOGLE, EmailNotVerifiedError, GoogleAccount
from tests.world import FORM, PLANNER_EMAIL, SIGN_IN, Phone, World


@pytest.fixture
def phone(world: World) -> Phone:
    return world.phone()


def join_by_email(world: World, wedding: UUID, phone: Phone, address: str, name: str) -> Response:
    before = len(world.internet.mails)
    phone.join(world.code(wedding))
    phone.ask_for_code(address, name)
    return phone.type_code(world.internet.wait_for_mail(before + 1).code)


def open_wedding(phone: Phone, wedding: UUID) -> int:
    return phone.get(f"/api/weddings/{wedding}").status_code


def test_a_code_an_email_and_they_are_in(world: World, wedding: UUID, phone: Phone, internet: FakeInternet) -> None:
    for page in ("/", "/login", "/join"):
        assert phone.get(page).status_code == 200
    assert phone.join(world.code(wedding).lower()).json() == {"next": "/join/account"}
    assert phone.json("/api/join/account") == {"wedding": "Sofia & James"}
    assert phone.ask_for_code(" Sofia@Example.com ", "Sofia Reyes").json() == {"next": "/login/code"}
    assert phone.json("/api/login/code") == {"email": "Sofia@Example.com", "name": "Sofia Reyes", "joining": True}

    mail = internet.wait_for_mail(1)
    assert mail.to == "Sofia@Example.com"
    assert mail.subject.startswith(mail.code)
    assert "don't share it" in mail.text
    assert internet.last_key == "Bearer test-key"
    assert phone.type_code(f"{mail.code[:3]} {mail.code[3:]}").json() == {"next": "/home"}

    assert phone.follow("/home")[0] == "/weddings"
    assert phone.weddings() == [str(wedding)]
    assert [person.name for person in world.run(weddings.people, wedding)] == ["Sofia Reyes"]


def test_only_someone_signed_in_is_offered_sign_out(phone: Phone) -> None:
    """The page offers it to anyone with a role."""
    assert phone.json("/api/me")["role"] is None
    phone.google("g2", "maya@example.com", True, "Maya")
    assert phone.json("/api/me")["role"] == "COUPLE"


def test_a_code_and_google_and_they_are_in(world: World, wedding: UUID, phone: Phone) -> None:
    phone.join(world.code(wedding))
    assert phone.google("g1", "james@example.com", True, "James")[0] == "/weddings"
    assert phone.weddings() == [str(wedding)]


def test_they_stay_signed_in_after_the_server_restarts(world: World, wedding: UUID, phone: Phone) -> None:
    signed_in = join_by_email(world, wedding, phone, "sofia@example.com", "Sofia")
    phone.follow("/home")
    world.restart()
    assert phone.follow("/home")[0] == "/weddings"
    assert open_wedding(phone, wedding) == 200
    cookie = next(c for c in signed_in.headers.get_list("set-cookie") if c.startswith(f"{SIGN_IN}="))
    assert {f"Max-Age={400 * 24 * 3600}", "HttpOnly", "Secure", "SameSite=lax", "Path=/"} <= set(cookie.split("; "))
    assert "domain" not in cookie.lower()
    assert world.sql("select token_hash from sign_in") != phone.cookies[SIGN_IN]


def test_a_page_left_open_still_saves_after_the_server_restarts(world: World, phone: Phone) -> None:
    assert phone.google("p", PLANNER_EMAIL, True, "Planner")[0] == "/planner"
    token = phone.form_token()
    world.restart()
    saved = phone.send("POST", "/api/planner/weddings", {"name": "Written before the restart"}, token)
    assert saved.status_code == 201
    assert [w["name"] for w in phone.json("/api/planner")["weddings"]] == ["Written before the restart"]


def test_a_form_without_the_pages_own_token_is_refused(world: World, wedding: UUID, phone: Phone) -> None:
    phone.google("p", PLANNER_EMAIL, True, "Planner")
    phone.form_token()
    for token in ("", "made-up"):
        answer = phone.send("POST", "/api/planner/weddings", {"name": "Forged"}, token)
        assert (answer.status_code, answer.json()["problem"]) == (403, "FORM_TOKEN")
    # An empty cookie doesn't match an empty token either.
    phone.cookies.set(FORM, "", "localhost.local")
    assert phone.send("POST", "/api/planner/weddings", {"name": "Forged"}, "").status_code == 403
    assert world.count("wedding") == 1


def test_signing_back_in_with_either_way_opens_the_same_account(
    world: World, wedding: UUID, phone: Phone, internet: FakeInternet
) -> None:
    join_by_email(world, wedding, phone, "sofia@example.com", "Sofia")
    phone.follow("/home")
    phone.post("/api/logout")
    assert SIGN_IN not in phone.cookies
    assert phone.follow(f"/weddings/{wedding}")[0] == "/login"

    phone.google("g1", "Sofia@example.com", True, "Sofia R")
    assert open_wedding(phone, wedding) == 200
    phone.post("/api/logout")

    phone.ask_for_code("SOFIA@example.com")
    phone.type_code(internet.wait_for_mail(2).code)
    assert open_wedding(phone, wedding) == 200
    assert world.count("person") == 1


def test_an_old_sign_in_cookie_is_useless_after_signing_out(world: World, wedding: UUID, phone: Phone) -> None:
    join_by_email(world, wedding, phone, "sofia@example.com", "Sofia")
    phone.follow("/home")
    stolen = phone.cookies[SIGN_IN]
    phone.post("/api/logout")
    thief = world.phone()
    thief.cookies.set(SIGN_IN, stolen, "localhost.local")
    assert thief.follow(f"/weddings/{wedding}")[0] == "/login"
    assert open_wedding(thief, wedding) == 401


def test_sign_out_everywhere_ends_every_device_but_nobody_elses(world: World, wedding: UUID, phone: Phone) -> None:
    lost_tablet, james = world.phone(), world.phone()
    join_by_email(world, wedding, phone, "sofia@example.com", "Sofia")
    phone.follow("/home")
    lost_tablet.google("g1", "sofia@example.com", True, "Sofia")
    join_by_email(world, wedding, james, "james@example.com", "James")
    james.follow("/home")
    assert open_wedding(lost_tablet, wedding) == 200
    assert phone.post("/api/sign-out-everywhere").status_code == 204
    assert open_wedding(phone, wedding) == 401
    assert open_wedding(lost_tablet, wedding) == 401
    assert open_wedding(james, wedding) == 200


def test_google_always_asks_which_account_so_a_shared_computer_can_switch(
    world: World, wedding: UUID, phone: Phone
) -> None:
    computer, tablet = phone, world.phone()
    join_by_email(world, wedding, tablet, "sofia@example.com", "Sofia")
    tablet.follow("/home")
    assert computer.google("g1", "sofia@example.com", True, "Sofia")[0] == "/weddings"
    computer.post("/api/logout")

    # Without this Google quietly picks whoever is already signed in to it on the computer.
    address, _ = computer.follow(computer.ask_for_code(PLANNER_EMAIL).json()["next"])
    assert parse_qs(urlsplit(address).query)["prompt"] == ["select_account"]
    assert computer.back_from_google(address, "p", PLANNER_EMAIL, True, "Planner")[0] == "/planner"
    # Switching here leaves her other device alone.
    assert open_wedding(tablet, wedding) == 200


def test_the_planners_side_only_opens_through_google(world: World, phone: Phone) -> None:
    next_page = phone.ask_for_code(PLANNER_EMAIL.upper()).json()["next"]
    address, _ = phone.follow(next_page)
    assert address.startswith("https://accounts.google.com/")
    assert phone.back_from_google(address, "p", PLANNER_EMAIL, True, "Planner")[0] == "/planner"
    assert phone.get("/api/planner").status_code == 200

    assert not world.run(people.with_confirmed_email, PLANNER_EMAIL, None).is_planner
    other = world.phone()
    other.google("x", "other@example.com", True, "Other")
    assert other.get("/planner").status_code == 403
    assert other.get("/api/planner").status_code == 403


def test_only_a_google_account_with_a_confirmed_email_gets_in(world: World, phone: Phone) -> None:
    assert phone.google("1", PLANNER_EMAIL, False, "Fake")[0] == "/login?error"
    fakes = [
        GoogleAccount(GOOGLE, "1", PLANNER_EMAIL, False, "Fake"),
        GoogleAccount(GOOGLE, "1", PLANNER_EMAIL, None, "Fake"),
        GoogleAccount("https://login.example.com", "1", PLANNER_EMAIL, True, "Fake"),
    ]
    for fake in fakes:
        with pytest.raises(EmailNotVerifiedError):
            world.run(people.with_google, fake, PLANNER_EMAIL)
    assert world.count("person") == 0
    assert not phone.signed_in


def test_a_new_email_at_google_keeps_the_account_but_never_takes_someone_elses(world: World) -> None:
    def google(address: str, name: str | None) -> UUID:
        account = GoogleAccount(GOOGLE, "7", address, True, name)
        return world.run(people.with_google, account, PLANNER_EMAIL).person_id

    first = google("old@example.com", "Sofia")
    assert google("new@example.com", None) == first
    assert world.sql("select email || ' ' || name from person") == "new@example.com new@example.com"

    james = world.run(people.with_confirmed_email, "james@example.com", "James").person_id
    assert google("james@example.com", "Sofia") == first != james


def test_a_strangers_email_gets_nothing_and_the_page_does_not_say_so(
    world: World, phone: Phone, internet: FakeInternet
) -> None:
    world.run(people.with_confirmed_email, "sofia@example.com", "Sofia")
    known = world.phone()
    answers = []
    for who, address in ((phone, "stranger@example.com"), (known, "sofia@example.com")):
        asked = who.ask_for_code(address)
        page = who.get("/api/login/code")
        wrong = who.type_code("12345")
        answers.append([(a.status_code, a.text.replace(address, "x")) for a in (asked, page, wrong)])
    assert answers[0] == answers[1]
    internet.wait_for_mail(1)
    time.sleep(0.2)
    assert [mail.to for mail in internet.mails] == ["sofia@example.com"]


def test_guessing_an_email_code_runs_out_of_tries(world: World, phone: Phone, internet: FakeInternet) -> None:
    world.run(people.with_confirmed_email, "sofia@example.com", "Sofia")
    phone.ask_for_code("sofia@example.com")
    right = internet.wait_for_mail(1).code
    wrong = "222222" if right == "111111" else "111111"
    for _ in range(4):
        assert phone.type_code(wrong).json()["problem"] == "WRONG"
    assert phone.type_code(wrong).json()["problem"] == "OVER"
    assert phone.type_code(right).json()["problem"] == "OVER"
    assert SIGN_IN not in phone.cookies


def test_a_rush_of_guesses_still_only_gets_five_tries(world: World, internet: FakeInternet) -> None:
    world.run(people.with_confirmed_email, "sofia@example.com", "Sofia")
    code_id = email.send_code(world.db, world.portal.email, "sofia@example.com", None, False)
    assert code_id
    right = internet.wait_for_mail(1).code
    wrong = "222222" if right == "111111" else "111111"
    with ThreadPoolExecutor(16) as pool:
        assert not any(pool.map(lambda _: email.sign_in(world.db, code_id, wrong), range(40)))
    assert world.sql("select tries from email_code") == 5
    assert email.sign_in(world.db, code_id, right) is None


def test_an_email_code_works_once_and_not_for_long(world: World, internet: FakeInternet) -> None:
    world.run(people.with_confirmed_email, "sofia@example.com", "Sofia")
    code_id = email.send_code(world.db, world.portal.email, "sofia@example.com", None, False)
    assert code_id
    code = internet.wait_for_mail(1).code
    with ThreadPoolExecutor(4) as pool:
        winners = [user for user in pool.map(lambda _: email.sign_in(world.db, code_id, code), range(4)) if user]
    assert len(winners) == 1

    late = email.send_code(world.db, world.portal.email, "sofia@example.com", None, False)
    assert late
    late_code = internet.wait_for_mail(2).code
    world.sql("update email_code set expires_at = now() - interval '1 second'")
    assert email.sign_in(world.db, late, late_code) is None


def test_one_address_cannot_be_flooded_with_codes(world: World, phone: Phone, internet: FakeInternet) -> None:
    world.run(people.with_confirmed_email, "sofia@example.com", "Sofia")
    for _ in range(6):
        assert phone.ask_for_code("sofia@example.com").json() == {"next": "/login/code"}
    refused = phone.ask_for_code("Sofia@example.com")
    assert (refused.status_code, refused.json()["problem"]) == (429, "TOO_MANY")
    internet.wait_for_mail(6)
    time.sleep(0.2)
    assert len(internet.mails) == 6


def test_a_limit_ends_with_its_window_and_only_affects_that_person(world: World) -> None:
    def allow(who: str) -> bool:
        return limits.allow(world.db, "test", who, 3, timedelta(hours=1))

    assert [allow("sofia") for _ in range(4)] == [True, True, True, False]
    assert allow("james")
    world.sql("update attempt set at = at - interval '61 minutes'")
    assert allow("sofia")


def test_the_code_from_one_phone_does_not_work_on_another(world: World, phone: Phone, internet: FakeInternet) -> None:
    world.run(people.with_confirmed_email, "sofia@example.com", "Sofia")
    phone.ask_for_code("sofia@example.com")
    thief = world.phone()
    answer = thief.type_code(internet.wait_for_mail(1).code)
    assert (answer.status_code, answer.json()["problem"]) == (409, "START_OVER")
    assert SIGN_IN not in thief.cookies


def test_when_the_email_service_is_down_the_page_still_works(
    world: World, phone: Phone, internet: FakeInternet
) -> None:
    world.run(people.with_confirmed_email, "sofia@example.com", "Sofia")
    internet.email_status = 500
    assert phone.ask_for_code("sofia@example.com").json() == {"next": "/login/code"}
    wait_until(lambda: internet.refused > 0)
    assert internet.refused == 1
    internet.email_status = 200
    phone.ask_for_code("sofia@example.com")
    phone.type_code(internet.wait_for_mail(1).code)
    assert SIGN_IN in phone.cookies


def test_someone_who_leaves_their_phone_halfway_is_told_to_start_over_not_left_waiting(
    world: World, wedding: UUID, phone: Phone, internet: FakeInternet
) -> None:
    phone.join(world.code(wedding))
    # The cookie that remembers these steps lasts an hour.
    phone.cookies.delete("__Host-steps")
    answer = phone.ask_for_code("sofia@example.com", "Sofia", joining=True)
    assert (answer.status_code, answer.json()["problem"]) == (409, "START_OVER")
    assert phone.get("/api/join/account").json()["problem"] == "START_OVER"
    assert internet.mails == []

    phone.join(world.code(wedding))
    phone.ask_for_code("sofia@example.com", "Sofia", joining=True)
    phone.type_code(internet.wait_for_mail(1).code)
    phone.follow("/home")
    assert open_wedding(phone, wedding) == 200


def test_a_wedding_code_that_fills_up_while_they_sign_up_says_so(world: World, wedding: UUID, phone: Phone) -> None:
    tablet = world.phone()
    phone.join(world.code(wedding))
    tablet.join(world.code(wedding))
    world.member("Sofia", wedding)
    world.member("James", wedding)
    assert phone.google("late", "late@example.com", True, "Late")[0] == "/join?problem=CODE_USED_UP"
    answer = tablet.ask_for_code("later@example.com", "Later", joining=True)
    assert (answer.status_code, answer.json()["problem"]) == (409, "CODE_USED_UP")
    assert world.count("membership") == 2
