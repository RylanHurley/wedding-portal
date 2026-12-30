"""What the rebuilt server promises beyond the ported tests: cookies, headers, limits and moving old files over."""

import asyncio
import random
from collections.abc import Iterator
from uuid import UUID, uuid4

import httpx2 as httpx
import psycopg
import pytest
from psycopg.conninfo import make_conninfo

from portal import weddings
from portal.database import MIGRATIONS, Database
from tests.world import FORM, SIGN_IN, Phone, World


def test_the_form_token_changes_when_someone_signs_in(world: World) -> None:
    """So a token planted before they signed in is worth nothing after."""
    phone = world.phone()
    before = phone.form_token()
    phone.google("g1", "sofia@example.com", True, "Sofia")
    assert FORM not in phone.cookies
    assert phone.form_token() != before


def test_an_email_that_only_looks_like_someone_elses_is_refused(world: World) -> None:
    for address in ("sof\u0130a@example.com", "s\u043efia@example.com", "sofia@ex\u00e4mple.com", "sofia@example"):
        assert world.phone().ask_for_code(address).status_code == 400, address


def test_every_answer_carries_the_safety_headers(world: World, wedding: UUID, sofia: Phone) -> None:
    paths = ["/", "/login", "/health", "/nothing", "/api/me", "/api/weddings", f"/api/weddings/{uuid4()}"]
    paths += ["/css/x", "/css/portal.css", "/assets/x.js"]
    for phone in (sofia, world.phone()):
        for path in paths:
            headers = phone.get(path).headers
            assert "default-src 'none'" in headers["content-security-policy"], path
            assert "frame-ancestors 'none'" in headers["content-security-policy"], path
            assert headers["x-content-type-options"] == "nosniff", path
            assert headers["referrer-policy"] == "same-origin", path
            assert headers["strict-transport-security"].startswith("max-age=31536000"), path
            assert "server" not in headers, path
    assert "no-store" in sofia.get(f"/api/weddings/{wedding}").headers["cache-control"]
    # A new version of the site gives its scripts new names. The styles keep theirs, so phones ask each time.
    assert "immutable" in sofia.get("/assets/x.js").headers["cache-control"]
    assert sofia.get("/css/portal.css").headers["cache-control"] == "no-cache"


def test_a_body_that_does_not_say_how_big_it_is_still_has_a_limit(world: World, boss: Phone) -> None:
    def endless() -> Iterator[bytes]:
        for _ in range(64):
            yield bytes(1024 * 1024)

    path = f"/api/planner/weddings/{world.wedding('Sofia & James')}/files"
    headers = {"X-Form-Token": boss.form_token(), "Content-Type": "multipart/form-data; boundary=x"}
    start = b'--x\r\nContent-Disposition: form-data; name="file"; filename="a.zip"\r\n\r\n'

    def body() -> Iterator[bytes]:
        yield start
        yield from endless()

    answer = boss.client.post(path, content=body(), headers=headers)
    assert (answer.status_code, answer.json()["problem"]) == (413, "TOO_BIG")
    # A couple and a stranger have no reason to send anything big at all.
    small = world.phone()
    headers["X-Form-Token"] = small.form_token()
    assert small.client.post("/api/join", content=body(), headers=headers).status_code == 413


def test_a_change_is_saved_before_the_page_hears_back(world: World, boss: Phone) -> None:
    """Otherwise a page that asks again right away could miss its own change."""
    seen: list[int] = []
    site = world.app

    async def watched(scope, receive, send):  # type: ignore[no-untyped-def]
        async def send_and_look(message):  # type: ignore[no-untyped-def]
            if message["type"] == "http.response.start" and scope["method"] == "POST":
                with psycopg.connect(world.settings.database) as other:
                    seen.append(other.execute("select count(*) from wedding").fetchone()[0])  # type: ignore[index]
            await send(message)

        await site(scope, receive, send_and_look)

    boss.form_token()
    world.app = watched  # type: ignore[assignment]
    try:
        assert boss.post("/api/planner/weddings", {"name": "Sofia & James"}).status_code == 201
    finally:
        world.app = site
    assert seen == [1]


def test_a_mistake_in_the_code_tells_nobody_anything(
    world: World, boss: Phone, monkeypatch: pytest.MonkeyPatch
) -> None:
    def broken(*_: object) -> None:
        raise RuntimeError("secret detail")

    monkeypatch.setattr(weddings, "summaries", broken)
    with pytest.raises(RuntimeError):
        boss.get("/api/planner")
    boss.client._transport.raise_server_exceptions = False  # type: ignore[attr-defined]
    answer = boss.get("/api/planner")
    assert answer.status_code == 500
    assert "secret" not in answer.text
    assert answer.headers["x-content-type-options"] == "nosniff"


def test_an_old_sign_in_ends_after_400_days(world: World, sofia: Phone) -> None:
    world.sql("update sign_in set created_at = now() - interval '399 days'")
    assert sofia.signed_in
    world.sql("update sign_in set created_at = now() - interval '401 days'")
    assert not sofia.signed_in
    assert SIGN_IN in sofia.cookies


def test_an_address_with_nonsense_in_it_is_a_page_that_does_not_exist(world: World, boss: Phone, sofia: Phone) -> None:
    for phone, path in ((boss, "/planner/weddings/x"), (sofia, "/weddings/x"), (boss, "/planner/nothing")):
        assert phone.get(path).status_code == 404, path
        assert phone.get(f"/api{path}").status_code == 404, path


def test_files_saved_by_the_java_version_move_over_whole(world: World) -> None:
    """That version kept a file in one column. This one keeps it in pieces."""
    contents = [random.Random(n).randbytes(size) for n, size in enumerate((0, 1, 524_288, 524_289, 1_300_000))]
    with psycopg.connect(world.settings.database) as conn:
        conn.execute("create schema old")
        conn.execute("set search_path to old")
        steps = sorted(MIGRATIONS.glob("V*.sql"), key=lambda f: int(f.name[1:].split("__")[0]))
        assert steps[9].name.startswith("V10__")
        for step in steps[:9]:
            conn.execute(step.read_bytes())
        wedding = uuid4()
        conn.execute(
            "insert into wedding (id, name, join_code, open_spots) values (%s, 'Sofia & James', 'ABCD2345', 2)",
            (wedding,),
        )
        saved = {uuid4(): content for content in contents}
        for file, content in saved.items():
            conn.execute(
                """
                insert into shared_file (id, wedding_id, name, content_type, size, audience, content)
                values (%s, %s, 'x', 'application/pdf', %s, 'COUPLE', %s)
                """,
                (file, wedding, len(content), content),
            )
        conn.execute(steps[9].read_bytes())
        for file, content in saved.items():
            pieces = conn.execute(
                "select content from file_piece where file_id = %s order by number", (file,)
            ).fetchall()
            assert b"".join(piece for (piece,) in pieces) == content
            assert all(len(piece) == 524_288 for (piece,) in pieces[:-1])
        conn.rollback()


def test_a_database_the_java_version_made_is_taken_over(world: World) -> None:
    """It has the tables and its own list of what ran, but not this version's list."""
    address = make_conninfo(world.settings.database, options="-c search_path=java")
    with psycopg.connect(address, autocommit=True) as conn:
        conn.execute("create schema java")
        database = Database(address)
        try:
            conn.execute("create table flyway_schema_history (version varchar(50), success boolean not null)")
            for version in range(1, 10):
                conn.execute(next(MIGRATIONS.glob(f"V{version}__*.sql")).read_bytes())
                conn.execute("insert into flyway_schema_history values (%s, true)", (str(version),))
            conn.execute(
                "insert into wedding (id, name, join_code, open_spots) values (%s, 'Sofia & James', 'ABCD2345', 2)",
                (uuid4(),),
            )
            database.open()

            conn.execute("update flyway_schema_history set success = false where version = '9'")
            with pytest.raises(RuntimeError, match="stopped halfway"):
                database.migrate()
            conn.execute("update flyway_schema_history set success = true")

            database.migrate()
            database.migrate()
            ran = conn.execute("select version from schema_change order by version").fetchall()
            assert ran == [(version,) for version in range(1, len(list(MIGRATIONS.glob("V*.sql"))) + 1)]
            assert conn.execute("select name from wedding").fetchall() == [("Sofia & James",)]
        finally:
            database.close()
            conn.execute("drop schema java cascade")


def test_a_crowd_at_the_same_moment_all_gets_in(world: World, wedding: UUID, sofia: Phone) -> None:
    """More people than there are workers and database connections put together."""

    async def crowd() -> list[int]:
        site = httpx.ASGITransport(app=world.app)
        cookies = {SIGN_IN: sofia.client.cookies[SIGN_IN]}
        async with httpx.AsyncClient(transport=site, base_url="https://testserver", cookies=cookies) as client:
            asked = (client.get(f"/api/weddings/{wedding}") for _ in range(150))
            return [answer.status_code for answer in await asyncio.gather(*asked)]

    assert asyncio.run(crowd()) == [200] * 150
