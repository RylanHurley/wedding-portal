"""The card at the top of a wedding's page, worded like a printed invitation."""

import re
from datetime import date

from portal.answers import Answer

ONES = """
    one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen
    eighteen nineteen
""".split()
TENS = "ten twenty thirty forty fifty sixty seventy eighty ninety".split()
DAYS = """
    first second third fourth fifth sixth seventh eighth ninth tenth eleventh twelfth thirteenth fourteenth fifteenth
    sixteenth seventeenth eighteenth nineteenth twentieth twenty-first twenty-second twenty-third twenty-fourth
    twenty-fifth twenty-sixth twenty-seventh twenty-eighth twenty-ninth thirtieth thirty-first
""".split()
WEEKDAYS = "Monday Tuesday Wednesday Thursday Friday Saturday Sunday".split()
MONTHS = "January February March April May June July August September October November December".split()


class Invitation(Answer):
    first: str
    second: str | None = None
    day: str | None = None
    year: str | None = None
    place: str | None = None
    days_to_go: int | None = None


def write(name: str, day: date | None, place: str | None, today: date) -> Invitation:
    first, *rest = re.split(r"\s+(?:&|and)\s+", name, maxsplit=1)
    second = rest[0] if rest else None
    if day is None:
        return Invitation(first=first, second=second, place=place)
    left = (day - today).days
    return Invitation(
        first=first,
        second=second,
        day=f"{WEEKDAYS[day.weekday()]}, the {DAYS[day.day - 1]} of {MONTHS[day.month - 1]}",
        year=_year(day.year),
        place=place,
        days_to_go=left if left >= 0 else None,
    )


def _year(year: int) -> str:
    rest = year - 2000
    if not 1 <= rest <= 99:
        return "two thousand" if rest == 0 else str(year)
    if rest < 20:
        return f"two thousand {ONES[rest - 1]}"
    tens, ones = divmod(rest, 10)
    return f"two thousand {TENS[tens - 1]}" + (f"-{ONES[ones - 1]}" if ones else "")
