"""The public website, and the page where the planner writes it."""

from io import BytesIO
from uuid import UUID

import pytest
from httpx2 import Response
from PIL import Image

from localdev.internet import FakeInternet
from tests.world import Phone, World

RED, BLUE, WHITE = (255, 0, 0), (0, 0, 255), (255, 255, 255)


def save(boss: Phone, **changes: str) -> Response:
    return boss.put("/api/planner/website", {"name": "Juniper & Vale"} | changes)


def website(world: World) -> str:
    answer = world.phone().get("/")
    assert answer.status_code == 200
    return answer.text


def upload(boss: Phone, photo: bytes) -> Response:
    return boss.upload("PUT", "/api/planner/website/photo", "photo", photo)


def shown(world: World) -> Image.Image:
    answer = world.phone().get("/photo")
    assert answer.status_code == 200
    return Image.open(BytesIO(answer.content))


def encode(image: Image.Image, kind: str) -> bytes:
    saved = BytesIO()
    image.save(saved, kind)
    return saved.getvalue()


def with_phone_notes(jpeg: bytes, turn: int, text: str) -> bytes:
    """Puts an Exif part at the start of the JPEG, the way phones do: which way to turn it, and some text."""
    notes = b"Exif\0\0MM\0*\0\0\0\10\0\1\1\22\0\3\0\0\0\1\0" + bytes([turn]) + bytes(6) + text.encode()
    return jpeg[:2] + b"\xff\xe1" + (len(notes) + 2).to_bytes(2) + notes + jpeg[2:]


def pixel(image: Image.Image, x: int, y: int) -> tuple[int, int, int]:
    found = image.convert("RGB").getpixel((x, y))
    assert isinstance(found, tuple)
    return found[0], found[1], found[2]


def test_what_the_planner_writes_is_what_everyone_sees(world: World, boss: Phone) -> None:
    saved = save(
        boss,
        tagline="Weddings and private events",
        about="First line.\n\nSecond line.",
        email="hello@example.com",
        phone="(555) 010-0199",
        instagram="@juniper.vale",
        facebook="junipervale",
        tiktok="junipervale",
    )
    assert saved.status_code == 204
    page = website(world)
    for part in (
        "<title>Juniper &amp; Vale | Weddings and private events</title>",
        "First line.\n\nSecond line.",
        'href="/write">hello@example.com<',
        "https://www.instagram.com/juniper.vale",
        "https://www.facebook.com/junipervale",
        "https://www.tiktok.com/@junipervale",
        ">Login<",
        'property="og:title" content="Juniper &amp; Vale"',
    ):
        assert part in page


def test_the_phone_number_is_only_for_couples_who_joined(
    world: World, wedding: UUID, boss: Phone, sofia: Phone
) -> None:
    save(boss, phone="(555) 010-0199")
    for path in ("/", "/write", "/privacy", "/join", "/api/me"):
        for phone in (world.phone(), world.sign_in("Stranger"), sofia, boss):
            assert "010-0199" not in phone.get(path).text, path
    assert "010-0199" not in sofia.get("/api/weddings").text
    assert sofia.json(f"/api/weddings/{wedding}")["plannerPhone"] == "(555) 010-0199"
    assert boss.json(f"/api/planner/weddings/{wedding}/preview")["plannerPhone"] == "(555) 010-0199"


def test_someone_signed_in_gets_a_way_back_from_the_website(
    world: World, wedding: UUID, boss: Phone, sofia: Phone
) -> None:
    for phone, words, home in ((boss, "Your weddings", "/planner"), (sofia, "Your wedding", "/weddings")):
        page = phone.get("/").text
        assert f'<a href="/home">{words}</a>' in page
        assert ">Login<" not in page
        assert phone.follow("/home")[0] == home
    assert "/home" not in world.phone().get("/").text


def test_every_tab_has_her_name_and_her_seal(world: World, wedding: UUID, boss: Phone, sofia: Phone) -> None:
    assert boss.put("/api/planner/website", {"name": "<b>Vale & Co"}).status_code == 204
    name = "&lt;b&gt;Vale &amp; Co"
    # The name is there before any script runs, also on pages that are refused or don't exist.
    for phone, path, status in (
        (world.phone(), "/login", 200),
        (world.phone(), "/join", 200),
        (boss, "/planner", 200),
        (sofia, f"/weddings/{wedding}", 200),
        (sofia, "/planner", 403),
    ):
        page = phone.get(path)
        assert page.status_code == status, path
        assert f"<title>{name}</title>" in page.text, path
        assert f'<a href="/">{name}</a>' in page.text, path
        assert "<b>" not in page.text, path
        # The couple's pages are dark from the first moment, so they don't flash white.
        assert ('<body class="paper">' in page.text) == (path.startswith("/weddings") or status == 403), path
        assert ("pinyon-script.woff2" in page.text) == ('<body class="paper">' in page.text), path
    icons = []
    for each in ("Vale", "Vesper", "Juniper", "..."):
        save(boss, name=each)
        icon = world.phone().get("/icon.png")
        assert (icon.status_code, icon.headers["content-type"]) == (200, "image/png")
        assert Image.open(BytesIO(icon.content)).size == (180, 180)
        icons.append(icon.content)
    assert icons[0] == icons[1]
    assert len(set(icons)) == 3


def test_each_photo_says_what_is_in_it(world: World, boss: Phone, sofia: Phone) -> None:
    """For people who hear the page. The words belong to one photo, so a new one starts without."""
    save(boss)
    words = "/api/planner/website/photo-words"
    photo = encode(Image.new("RGB", (40, 30), "pink"), "png")
    for spot in (None, "WIDE"):
        where = f"/api/planner/website/photo{f'/{spot}' if spot else ''}"
        assert boss.put(words, {"spot": spot, "words": "Too early"}).status_code == 204
        assert boss.upload("PUT", where, "x.png", photo).status_code == 204
        assert 'alt="Photo from Juniper &amp; Vale"' in website(world)
        assert boss.put(words, {"spot": spot, "words": 'A "blush" table'}).status_code == 204
        assert 'alt="A &#34;blush&#34; table"' in website(world)
        assert boss.upload("PUT", where, "x.png", photo).status_code == 204
        assert "blush" not in website(world)
    assert sofia.put(words, {"spot": None, "words": "Mine"}).status_code == 403
    assert boss.put(words, {"spot": None, "words": "x" * 201}).status_code == 400


def test_empty_boxes_leave_nothing_behind(world: World, boss: Phone) -> None:
    assert save(boss).status_code == 204
    page = website(world)
    assert "<title>Juniper &amp; Vale</title>" in page
    assert ">Login<" in page
    for part in ("About", "Contact", "Instagram", "Facebook", "TikTok", "mailto:", "/write", "<main", "<img"):
        assert part not in page


def test_the_business_name_is_on_every_page_and_in_the_emails(
    world: World, wedding: UUID, boss: Phone, sofia: Phone, internet: FakeInternet
) -> None:
    """Every page's header shows the name this gives it."""
    save(boss)
    for phone in (sofia, boss, world.phone()):
        assert phone.json("/api/me")["businessName"] == "Juniper & Vale"
    world.phone().ask_for_code("sofia@example.com")
    assert "Juniper & Vale" in internet.wait_for_mail(1).text


def test_anyone_can_read_what_is_kept_about_them(world: World, boss: Phone) -> None:
    assert '<a href="/privacy">' in website(world)
    page = world.phone().get("/privacy")
    assert page.status_code == 200
    assert "up to 400 days" in page.text
    assert "ask your planner. Copies in backups" in page.text
    assert "mailto:" not in page.text

    save(boss, name="<b>Juniper</b>", email="hello@example.com")
    page = world.phone().get("/privacy")
    assert "<title>Privacy | &lt;b&gt;Juniper&lt;/b&gt;</title>" in page.text
    assert 'or write to <a href="mailto:hello@example.com">' in page.text


def test_whatever_she_types_stays_text(world: World, boss: Phone) -> None:
    save(
        boss,
        name="<script>alert(1)</script>",
        about="</p><img src=x onerror=alert(1)>",
        tagline='"><b>',
        phone='" onclick="x',
    )
    page = website(world)
    assert "alert(1)" in page
    for part in ("<script", "<img", "<b>", 'onclick="x'):
        assert part not in page
    assert "script-src" not in world.phone().get("/").headers["content-security-policy"]


def test_only_the_planner_can_change_it(world: World, sofia: Phone) -> None:
    stranger = world.phone()
    for method, path in (
        ("PUT", "/api/planner/website"),
        ("PUT", "/api/planner/website/photo"),
        ("DELETE", "/api/planner/website/photo"),
    ):
        assert sofia.send(method, path, {"name": "Hacked"}).status_code == 403
        assert stranger.send(method, path, {"name": "Hacked"}).status_code == 401
    assert "Wedding Portal" in website(world)
    assert "Hacked" not in website(world)


@pytest.mark.parametrize(
    ("box", "typed", "link"),
    [
        ("instagram", "https://www.instagram.com/example?igsh=abc123", "https://www.instagram.com/example"),
        ("instagram", "instagram.com/example/", "https://instagram.com/example/"),
        ("tiktok", "@some.one_1", "https://www.tiktok.com/@some.one_1"),
        ("tiktok", "https://vm.tiktok.com/ZM123/", "https://vm.tiktok.com/ZM123/"),
        ("facebook", "http://m.facebook.com/example", "https://m.facebook.com/example"),
        (
            "facebook",
            "https://www.facebook.com/profile.php?id=100",
            "https://www.facebook.com/profile.php?id=100",
        ),
        ("facebook", "https://www.facebook.com/profile.php", "https://www.facebook.com/profile.php"),
    ],
)
def test_a_name_or_a_copied_link_both_work(world: World, boss: Phone, box: str, typed: str, link: str) -> None:
    assert save(boss, **{box: typed}).status_code == 204
    assert f'href="{link}"' in website(world)


@pytest.mark.parametrize(
    "typed",
    [
        "javascript:alert(1)",
        "https://evil.example.com/instagram.com",
        "https://instagram.com",
        "https://instagram.com.evil.example/x",
        "https://notinstagram.com/x",
        "https://instagram.com@evil.example/x",
        "https://instagram.com:8443/x",
        "my page",
        "data:text/html,x",
        "https://instagram.com/a b",
        "//evil.example/x",
    ],
)
def test_a_link_to_anywhere_else_is_not_saved_and_nothing_she_typed_is_lost(
    world: World, boss: Phone, typed: str
) -> None:
    """The page keeps what she typed. The web tests check that."""
    answer = save(boss, instagram=typed, about="A long story she just wrote")
    assert (answer.status_code, answer.json()) == (400, {"problem": "LINKS", "fields": ["Instagram"]})
    assert "Wedding Portal" in website(world)
    assert "A long story" not in website(world)


def test_a_phone_photo_comes_out_small_the_right_way_up_and_without_its_location(world: World, boss: Phone) -> None:
    # 3000 wide as stored, red on the left, with the note "turn me a quarter to the right" and a place in it.
    stored = Image.new("RGB", (3000, 2000), BLUE)
    stored.paste(RED, (0, 0, 1500, 2000))
    original = with_phone_notes(encode(stored, "jpeg"), 6, "GPS 41.5N 90.5W")
    assert Image.open(BytesIO(original)).getexif()[0x0112] == 6

    assert upload(boss, original).status_code == 204
    photo = shown(world)
    assert 1400 <= photo.height <= 1600
    assert 1.49 <= photo.height / photo.width <= 1.51
    assert pixel(photo, photo.width // 2, 100)[0] > 230
    assert pixel(photo, photo.width // 2, photo.height - 100)[2] > 230
    saved = world.sql("select photo from site")
    assert b"GPS" in original
    assert b"GPS" not in saved
    assert b"Exif" not in saved


@pytest.mark.parametrize(
    ("turn", "right", "bottom", "width"),
    [
        (1, False, False, 300),
        (2, True, False, 300),
        (3, True, True, 300),
        (4, False, True, 300),
        (5, False, False, 200),
        (6, True, False, 200),
        (7, True, True, 200),
        (8, False, True, 200),
    ],
)
def test_every_way_a_phone_can_be_held(
    world: World, boss: Phone, turn: int, right: bool, bottom: bool, width: int
) -> None:
    """A corner that starts top left must land where a viewer that follows the note would put it."""
    stored = Image.new("RGB", (300, 200))
    stored.paste(WHITE, (0, 0, 60, 60))
    upload(boss, with_phone_notes(encode(stored, "jpeg"), turn, "x"))
    photo = shown(world)
    assert photo.width == width
    x = photo.width - 20 if right else 20
    y = photo.height - 20 if bottom else 20
    assert pixel(photo, x, y)[0] > 200


def test_a_see_through_png_gets_a_white_background(world: World, boss: Phone) -> None:
    upload(boss, encode(Image.new("RGBA", (50, 50)), "png"))
    assert pixel(shown(world), 25, 25)[1] > 250


def test_a_file_that_is_not_a_photo_changes_nothing(world: World, boss: Phone) -> None:
    upload(boss, encode(Image.new("RGB", (50, 50)), "png"))
    before = world.sql("select photo_version from site")
    real = encode(Image.new("RGB", (400, 400)), "png")
    # The last one claims to be two billion pixels wide.
    huge = real[:16] + b"\x7f" + real[17:]
    for bad in (b"", b"<html><script>", b"%PDF-1.7", real[:40], huge):
        answer = upload(boss, bad)
        assert (answer.status_code, answer.json()["problem"]) == (400, "NOT_A_PHOTO")
    assert world.sql("select photo_version from site") == before


def test_a_photo_can_be_taken_down(world: World, boss: Phone) -> None:
    phone = world.phone()
    assert phone.get("/photo").status_code == 404
    upload(boss, encode(Image.new("RGB", (50, 50)), "png"))
    photo = phone.get("/photo")
    assert photo.headers["cache-control"] == "max-age=31536000, public"
    assert photo.headers["content-type"] == "image/jpeg"
    assert "<img" in website(world)
    assert 'og:image" content="https://localhost/photo?v=' in website(world)
    assert boss.delete("/api/planner/website/photo").status_code == 204
    assert "<img" not in website(world)
    assert phone.get("/photo").status_code == 404


def test_every_spot_for_a_photo_is_its_own(world: World, boss: Phone, sofia: Phone) -> None:
    save(boss, about="Hello.")
    phone = world.phone()
    picture = encode(Image.new("RGB", (60, 40), RED), "png")
    for spot in ("ABOUT", "WIDE", "TALL"):
        address = f"/api/planner/website/photo/{spot}"
        assert phone.get(f"/photo/{spot}").status_code == 404
        assert f"/photo/{spot}" not in website(world)
        assert sofia.upload("PUT", address, "photo", picture).status_code == 403
        assert boss.upload("PUT", address, "photo", b"<html>").json()["problem"] == "NOT_A_PHOTO"
        assert boss.upload("PUT", address, "photo", picture).status_code == 204
        shown_now = phone.get(f"/photo/{spot}")
        assert shown_now.headers["content-type"] == "image/jpeg"
        assert f'src="/photo/{spot}?v=' in website(world)
    assert phone.get("/photo").status_code == 404

    before = boss.json("/api/planner/website")["extraPhotos"]
    assert boss.upload("PUT", "/api/planner/website/photo/WIDE", "photo", picture).status_code == 204
    after = boss.json("/api/planner/website")["extraPhotos"]
    assert after["WIDE"] != before["WIDE"]
    assert after["TALL"] == before["TALL"]

    assert sofia.delete("/api/planner/website/photo/WIDE").status_code == 403
    assert boss.delete("/api/planner/website/photo/WIDE").status_code == 204
    assert sorted(boss.json("/api/planner/website")["extraPhotos"]) == ["ABOUT", "TALL"]
    assert boss.upload("PUT", "/api/planner/website/photo/ANYWHERE", "photo", picture).status_code in (400, 404, 422)


@pytest.mark.parametrize(
    ("name", "letter"),
    [("Juniper & Vale", "J"), ("juniper", "J"), ("& Vale", "V"), ("<>", "")],
)
def test_the_wax_seal_has_the_first_letter(world: World, boss: Phone, name: str, letter: str) -> None:
    save(boss, name=name)
    assert f'<span class="seal" aria-hidden="true">{letter}</span>' in website(world)
