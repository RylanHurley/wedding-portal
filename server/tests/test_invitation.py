from datetime import date

from portal import invitation
from portal.invitation import Invitation

TODAY = date(2026, 12, 22)


def on(year: int, month: int, day: int) -> Invitation:
    return invitation.write("Sofia & James", date(year, month, day), None, TODAY)


def test_writes_the_date_in_words() -> None:
    assert on(2027, 6, 19).day == "Saturday, the nineteenth of June"
    assert on(2027, 6, 19).year == "two thousand twenty-seven"
    assert on(2030, 1, 31).day == "Thursday, the thirty-first of January"
    assert on(2030, 1, 31).year == "two thousand thirty"


def test_counts_the_days() -> None:
    assert on(2026, 12, 23).days_to_go == 1
    assert on(2026, 12, 22).days_to_go == 0
    assert on(2026, 12, 21).days_to_go is None
    assert invitation.write("Sofia & James", None, None, TODAY).days_to_go is None


def test_splits_two_names_and_leaves_anything_else_whole() -> None:
    assert (on(2027, 6, 19).first, on(2027, 6, 19).second) == ("Sofia", "James")
    assert invitation.write("Priya and Dan", None, None, TODAY).second == "Dan"
    sandy = invitation.write("Sandy", None, None, TODAY)
    assert (sandy.first, sandy.second) == ("Sandy", None)
