"""Contact me: a visitor's message goes to the planner's email, and nowhere else."""

import pytest
from httpx2 import Response

from localdev.internet import FakeInternet
from tests.world import Phone, World

LENA = {"name": "Lena Park", "email": "lena@example.com", "message": "Are you free on June 19?\n\nWe'd love to talk."}


@pytest.fixture
def open_box(boss: Phone) -> None:
    """The planner has an email on her website, so people can write to it."""
    website = {"name": "Juniper & Vale", "email": "planner@example.com"}
    assert boss.put("/api/planner/website", website).status_code == 204


def write(phone: Phone, **changes: str) -> Response:
    """The way a browser sends a plain form: no script, so no token."""
    return phone.client.post("/write", data=LENA | changes)


@pytest.mark.usefixtures("open_box")
def test_a_message_reaches_the_planner_and_reply_goes_to_them(world: World, internet: FakeInternet) -> None:
    visitor = world.phone()
    assert visitor.get("/write").status_code == 200
    answer = write(visitor)
    assert (answer.status_code, answer.headers["location"]) == (303, "/write?sent")
    assert "Thank you" in visitor.get("/write?sent").text
    [mail] = internet.mails
    assert (mail.to, mail.reply_to) == ("planner@example.com", "lena@example.com")
    assert mail.subject == "Lena Park wrote to you"
    assert LENA["message"] in mail.text


@pytest.mark.usefixtures("open_box")
@pytest.mark.parametrize(
    "wrong",
    [{"name": " "}, {"email": "lena"}, {"email": "a@b.co\nBcc: c@d.co"}, {"message": ""}, {"message": "x" * 5001}],
)
def test_a_message_with_something_missing_stays_on_the_page(
    world: World, internet: FakeInternet, wrong: dict[str, str]
) -> None:
    answer = write(world.phone(), **wrong)
    assert answer.status_code == 400
    assert "Not sent yet" in answer.text
    assert "Lena Park" in answer.text or "name" in wrong
    assert not internet.mails


@pytest.mark.usefixtures("open_box")
def test_what_they_type_stays_text(world: World) -> None:
    answer = write(world.phone(), name='"><script>alert(1)</script>', email="", message="</textarea><b>")
    assert "<script" not in answer.text
    assert "<b>" not in answer.text


@pytest.mark.usefixtures("open_box")
def test_a_name_cannot_add_lines_to_the_subject(world: World, internet: FakeInternet) -> None:
    write(world.phone(), name="Lena\r\nBcc: someone@example.com")
    assert internet.mails[0].subject == "Lena Bcc: someone@example.com wrote to you"


@pytest.mark.usefixtures("open_box")
def test_a_message_that_could_not_be_sent_is_not_lost_quietly(world: World, internet: FakeInternet) -> None:
    internet.email_status = 500
    answer = write(world.phone())
    assert answer.status_code == 502
    assert "That didn't send" in answer.text.replace("&#39;", "'")
    assert "Are you free on June 19?" in answer.text
    assert 'href="mailto:planner@example.com"' in answer.text


@pytest.mark.usefixtures("open_box")
def test_nobody_can_flood_her_inbox(world: World, internet: FakeInternet) -> None:
    assert [write(world.phone()).status_code for _ in range(7)] == [303] * 5 + [429] * 2
    assert len(internet.mails) == 5


@pytest.mark.usefixtures("open_box")
def test_new_addresses_from_one_home_count_as_one(world: World, internet: FakeInternet) -> None:
    answers = [write(world.phone(f"2001:db8:1:2::{i}")).status_code for i in range(7)]
    assert answers == [303] * 5 + [429] * 2
    assert len(internet.mails) == 5


@pytest.mark.usefixtures("open_box")
def test_many_addresses_together_stop_at_the_daily_limit(world: World, internet: FakeInternet) -> None:
    world.sql("insert into attempt (action, who) select 'write today', 'everyone' from generate_series(1, 40)")
    assert write(world.phone()).status_code == 429
    assert not internet.mails


@pytest.mark.usefixtures("open_box")
def test_a_robot_that_fills_every_box_is_turned_away(world: World, internet: FakeInternet) -> None:
    assert write(world.phone(), leave_empty="https://example.com").status_code == 429
    assert not internet.mails


@pytest.mark.usefixtures("open_box")
def test_writing_never_acts_as_the_person_signed_in(boss: Phone, internet: FakeInternet) -> None:
    """It takes no token, so another site could send it. All that does is send one more email as nobody."""
    assert write(boss).status_code == 303
    assert internet.mails[0].reply_to == "lena@example.com"
    assert boss.client.put("/api/planner/website", json={"name": "Changed"}).status_code == 403


def test_without_an_email_there_is_nowhere_to_write(world: World, internet: FakeInternet) -> None:
    assert world.phone().get("/write").status_code == 404
    assert write(world.phone()).status_code == 404
    assert not internet.mails
