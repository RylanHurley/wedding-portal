"""What people may type. Every form is checked here before any other code sees it."""

import re
from datetime import date
from decimal import Decimal
from typing import Annotated, Any

from pydantic import AfterValidator, BaseModel, BeforeValidator, ConfigDict, Field, StringConstraints, field_validator
from pydantic.alias_generators import to_camel


def storable(value: Any) -> Any:
    """The database can't store the null character or half of an emoji, and no keyboard types them."""
    if isinstance(value, str) and ("\0" in value or any("\ud800" <= c <= "\udfff" for c in value)):
        raise ValueError("has a character that can't be saved")
    return value


class Form(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, extra="forbid", frozen=True)

    @field_validator("*", mode="before")
    @classmethod
    def _storable(cls, value: Any) -> Any:
        return storable(value)


def _email(value: str) -> str:
    """Plain letters only. Look-alikes such as a dotted capital I can turn into someone else's address."""
    if not value.isascii() or not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", value):
        raise ValueError("is not an email address")
    return value


def _day(value: Any) -> Any:
    """Browsers send 2027-06-19, or nothing for an empty box."""
    if value is None or value == "":
        return None
    if not isinstance(value, str) or not re.fullmatch(r"\d{4}-\d{2}-\d{2}", value):
        raise ValueError("is not a date")
    day = date.fromisoformat(value)
    if not 2000 <= day.year < 2200:
        raise ValueError("is too far away")
    return day


def text(most: int, least: int = 1) -> Any:
    return StringConstraints(strip_whitespace=True, min_length=least, max_length=most)


Email = Annotated[str, StringConstraints(strip_whitespace=True, max_length=254), AfterValidator(_email)]
Title = Annotated[str, text(200)]
Name = Annotated[str, text(120)]
Day = Annotated[date | None, BeforeValidator(_day)]
Money = Annotated[Decimal, Field(ge=Decimal("0.01"), max_digits=9, decimal_places=2)]
LONG = 100_000
