"""The planner's public website. Its words, links and photo live in the database, so none are in this repo."""

import re
import secrets
from enum import Enum, StrEnum
from typing import BinaryIO
from urllib.parse import urlsplit

from psycopg import Connection

from portal import photo
from portal.answers import Answer
from portal.database import Database, row, value
from portal.files import one_at_a_time


class Spot(StrEnum):
    """Where an extra photo goes. The main one is separate: it is also what people see in a shared link."""

    ABOUT = "ABOUT"
    WIDE = "WIDE"
    TALL = "TALL"


class Site(Answer):
    """What the public website says. Anything left empty isn't shown."""

    name: str
    tagline: str
    about: str
    email: str
    phone: str
    instagram: str
    facebook: str
    tiktok: str
    photo_version: str
    extra_photos: dict[Spot, str]
    """The version of each one that is there."""

    @property
    def has_contact(self) -> bool:
        return any((self.email, self.phone, self.instagram, self.facebook, self.tiktok))

    @property
    def dial(self) -> str:
        """Only what a phone can dial."""
        return re.sub(r"[^0-9+]", "", self.phone)

    @property
    def initials(self) -> str:
        """For the wax seal: the first two words' first letters."""
        letters = [word[0].upper() for word in self.name.split() if word[0].isalnum()]
        return "&".join(letters[:2])


class SocialNetwork(Enum):
    """Turns whatever she has handy, a name or a copied link, into a safe link to that network and nowhere else."""

    INSTAGRAM = ("Instagram", "instagram.com", "https://www.instagram.com/")
    FACEBOOK = ("Facebook", "facebook.com", "https://www.facebook.com/")
    TIKTOK = ("TikTok", "tiktok.com", "https://www.tiktok.com/@")

    def __init__(self, label: str, domain: str, profile: str) -> None:
        self.label = label
        self.domain = domain
        self.profile = profile

    def link(self, typed: str) -> str | None:
        """Empty text for an empty box. None if it isn't a name or a link to this network."""
        text = typed.strip()
        if not text:
            return ""
        if re.fullmatch(r"@?[A-Za-z0-9._]{1,60}", text) and self.domain not in text.lower():
            return self.profile + text.replace("@", "")
        if not re.fullmatch(r"[A-Za-z0-9\-._~:/?#\[\]@!$&'()*+,;=%]+", text):
            return None
        try:
            link = urlsplit(text if re.match(r"https?://", text, re.IGNORECASE) else f"https://{text}")
            host = link.hostname or ""
            theirs = host == self.domain or host.endswith(f".{self.domain}")
            if not theirs or "@" in link.netloc or ":" in link.netloc or len(link.path) < 2:
                return None
        except ValueError:
            return None
        # Copied links end in tracking codes. Only Facebook ever needs that part, for people without a name.
        needs_query = self is SocialNetwork.FACEBOOK and link.path == "/profile.php" and link.query
        return f"https://{host}{link.path}" + (f"?{link.query}" if needs_query else "")


def get(conn: Connection) -> Site:
    found = row(
        conn,
        Site,
        """
        select name, tagline, about, email, phone, instagram, facebook, tiktok, photo_version,
            (select coalesce(json_object_agg(spot, version), '{}') from extra_photo) as extra_photos
        from site
        """,
    )
    assert found is not None  # noqa: S101
    return found


def save(
    conn: Connection,
    *,
    name: str,
    tagline: str,
    about: str,
    email: str,
    phone: str,
    instagram: str,
    facebook: str,
    tiktok: str,
) -> None:
    """Everything but the photo."""
    conn.execute(
        """
        update site set name = %s, tagline = %s, about = %s, email = %s, phone = %s, instagram = %s, facebook = %s,
            tiktok = %s
        """,
        (name, tagline, about, email, phone, instagram, facebook, tiktok),
    )


def get_photo(conn: Connection) -> bytes | None:
    found: bytes | None = value(conn, "select photo from site")
    return found


def get_extra_photo(conn: Connection, spot: Spot) -> bytes | None:
    found: bytes | None = value(conn, "select content from extra_photo where spot = %(spot)s", spot=spot)
    return found


def change_photo(db: Database, original: BinaryIO, spot: Spot | None = None) -> bool:
    """False if it isn't a photo. The new version makes phones that kept the old one fetch it again."""
    with one_at_a_time:
        ready = photo.for_the_web(original)
    if ready is None:
        return False
    with db.transaction() as conn:
        if spot is None:
            conn.execute("update site set photo = %s, photo_version = %s", (ready, secrets.token_hex(4)))
        else:
            conn.execute(
                """
                insert into extra_photo (spot, content, version) values (%s, %s, %s)
                on conflict (spot) do update set content = excluded.content, version = excluded.version
                """,
                (spot, ready, secrets.token_hex(4)),
            )
    return True


def remove_photo(conn: Connection) -> None:
    conn.execute("update site set photo = null, photo_version = ''")


def remove_extra_photo(conn: Connection, spot: Spot) -> None:
    conn.execute("delete from extra_photo where spot = %s", (spot,))
