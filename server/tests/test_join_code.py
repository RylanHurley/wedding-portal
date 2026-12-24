import re

from portal.weddings import clean_code, display_code, random_code


def test_codes_are_eight_clear_characters_and_do_not_repeat() -> None:
    codes = {random_code() for _ in range(10_000)}
    assert all(re.fullmatch(r"[A-HJKMNP-Z2-9]{8}", code) for code in codes)
    assert len(codes) == 10_000


def test_a_code_can_be_typed_however_people_type_it() -> None:
    assert clean_code(" abcd-2345 ") == "ABCD2345"
    assert clean_code(display_code("ABCD2345")) == "ABCD2345"
