"""Uploads, who can open them, and the planner's search."""

import random
import time
from concurrent.futures import ThreadPoolExecutor
from io import BytesIO
from threading import Lock
from uuid import UUID

import pytest

from portal import documents, files, notes, search
from portal.files import MAX_BYTES, PIECE, FileChangedError, SharedFile
from portal.weddings import Audience
from tests.world import Phone, World

PDF = b"%PDF-1.7 seating"


@pytest.fixture
def uploads(wedding: UUID) -> str:
    return f"/api/planner/weddings/{wedding}/files"


def add(world: World, wedding: UUID, name: str, content: bytes, audience: Audience = Audience.COUPLE) -> UUID:
    made = files.add(world.db, wedding, name, BytesIO(content))
    world.run(files.share, wedding, made, audience)
    return made


def get(world: World, wedding: UUID, file: UUID) -> SharedFile:
    return world.run(files.get, wedding, file, world.settings.time_zone)


def test_an_upload_is_only_the_planners_until_shared(
    world: World, wedding: UUID, boss: Phone, sofia: Phone, uploads: str
) -> None:
    made = boss.upload("POST", uploads, "Seating.pdf", PDF)
    assert made.status_code == 201
    file = made.json()["id"]
    address = f"/weddings/{wedding}/files/{file}"
    assert sofia.get(address).status_code == 404
    assert "Seating.pdf" not in sofia.get(f"/api/weddings/{wedding}").text

    assert boss.put(f"{uploads}/{file}", {"audience": "COUPLE"}).status_code == 204
    opened = sofia.get(address)
    assert (opened.status_code, opened.content) == (200, PDF)
    assert "no-store" in opened.headers["cache-control"]


def test_clients_cannot_upload(world: World, sofia: Phone, uploads: str) -> None:
    assert sofia.upload("POST", uploads, "x.pdf", PDF).status_code == 403
    assert world.count("shared_file") == 0


def test_a_web_page_dressed_up_as_a_picture_is_only_ever_downloaded(world: World, wedding: UUID, sofia: Phone) -> None:
    for name in ("photo.png", "page.html", "drawing.svg"):
        file = add(world, wedding, name, b"<script>alert(1)</script>")
        opened = sofia.get(f"/weddings/{wedding}/files/{file}")
        assert opened.headers["content-type"] == "application/octet-stream"
        assert opened.headers["content-disposition"].startswith("attachment")
        assert opened.headers["x-content-type-options"] == "nosniff"


def test_pictures_and_pdfs_open_in_the_browser(world: World, wedding: UUID, sofia: Phone) -> None:
    for content, kind in (
        (PDF, "application/pdf"),
        (b"\x89PNG\r\n\x1a\n\0", "image/png"),
        (b"\xff\xd8\xff\0", "image/jpeg"),
    ):
        opened = sofia.get(f"/weddings/{wedding}/files/{add(world, wedding, 'file', content)}")
        assert opened.headers["content-type"] == kind
        assert opened.headers["content-disposition"].startswith("inline")


def test_replacing_keeps_the_place_and_who_can_see_it(
    world: World, wedding: UUID, boss: Phone, sofia: Phone, uploads: str
) -> None:
    file = add(world, wedding, "v1.pdf", PDF)
    assert boss.upload("PUT", f"{uploads}/{file}/content", "v2.pdf", b"%PDF-1.7 new").status_code == 204
    opened = sofia.get(f"/weddings/{wedding}/files/{file}")
    assert opened.content == b"%PDF-1.7 new"
    assert "v2.pdf" in opened.headers["content-disposition"]


def test_big_files_arrive_whole_and_never_half_of_two_versions(world: World, wedding: UUID, sofia: Phone) -> None:
    big = random.Random(1).randbytes(3_000_001)
    file = add(world, wedding, "big.zip", big)
    opened = sofia.get(f"/weddings/{wedding}/files/{file}")
    assert opened.content == big
    assert opened.headers["content-length"] == str(len(big))

    reading = files.content(world.db, get(world, wedding, file))
    assert next(reading) == big[:PIECE]
    files.replace(world.db, wedding, file, "big.zip", BytesIO(bytes(3_000_001)))
    with pytest.raises(FileChangedError):
        list(reading)


def test_uploads_at_the_same_time_take_turns_and_never_sit_in_memory(world: World, wedding: UUID) -> None:
    counting = Lock()
    now = most = biggest = 0

    class Slow(BytesIO):
        def read(self, size: int | None = -1, /) -> bytes:
            nonlocal now, most, biggest
            with counting:
                now += 1
                most = max(most, now)
                biggest = max(biggest, size if size is not None and size >= 0 else MAX_BYTES)
            time.sleep(0.01)
            with counting:
                now -= 1
            return super().read(size)

    with ThreadPoolExecutor(4) as pool:
        made = list(pool.map(lambda _: files.add(world.db, wedding, "big.zip", Slow(bytes(2_000_000))), range(4)))
    assert [get(world, wedding, file).size for file in made] == [2_000_000] * 4
    assert most == 1
    assert biggest <= PIECE


def test_empty_and_huge_files_are_refused_with_a_reason(world: World, boss: Phone, uploads: str) -> None:
    empty = boss.upload("POST", uploads, "empty.pdf", b"")
    assert (empty.status_code, empty.json()["problem"]) == (400, "EMPTY")
    huge = boss.upload("POST", uploads, "huge.pdf", bytes(MAX_BYTES + 1))
    assert (huge.status_code, huge.json()["problem"]) == (413, "TOO_BIG")
    assert world.count("shared_file") == 0


def test_files_cannot_be_touched_through_a_different_wedding(world: World, wedding: UUID, boss: Phone) -> None:
    file = add(world, wedding, "Seating.pdf", PDF, Audience.PLANNER)
    other = world.wedding("Priya & Dan")
    wrong = f"/api/planner/weddings/{other}/files/{file}"
    assert boss.get(f"/planner/weddings/{other}/files/{file}").status_code == 404
    assert boss.put(wrong, {"audience": "COUPLE"}).status_code == 404
    assert boss.delete(wrong).status_code == 404
    assert boss.upload("PUT", f"{wrong}/content", "x", PDF).status_code == 404
    kept = get(world, wedding, file)
    assert (kept.audience, kept.name) == (Audience.PLANNER, "Seating.pdf")


def test_names_are_cleaned_up(world: World, wedding: UUID) -> None:
    for name, clean in (("C:\\me\\Mood board.png", "Mood board.png"), ("bad\r\nname.pdf", "badname.pdf"), ("", "File")):
        assert get(world, wedding, add(world, wedding, name, PDF)).name == clean


def test_search_finds_everything_across_weddings(world: World, wedding: UUID, boss: Phone, sofia: Phone) -> None:
    def kinds(text: str) -> list[str]:
        return sorted(result.kind for result in world.run(search.find, text))

    other = world.wedding("Priya & Dan")
    add(world, wedding, "Florist quote.pdf", PDF)
    world.run(notes.add, other, "Call the FLORIST back")
    vendors = world.run(documents.create, other, "Vendors")
    world.run(documents.publish, other, vendors, "Florist: Fern & Field")
    assert kinds(" florist ") == ["Document", "File", "Private note"]
    assert kinds("priya") == ["Wedding"]
    assert kinds("100%_") == []
    assert kinds("  ") == []
    found = boss.json("/api/planner/search?q=florist")
    assert "Florist quote.pdf" in [result["title"] for result in found]
    assert sofia.get("/api/planner/search?q=florist").status_code == 403
