"""What every test works with: the whole site on a real database, and phones that use it like people do."""

import json
import shutil
import tempfile
from collections.abc import Callable
from datetime import date
from pathlib import Path
from typing import Any, Concatenate
from urllib.parse import parse_qs, urlsplit
from uuid import UUID, uuid4

from fastapi import FastAPI
from fastapi.testclient import TestClient
from httpx2 import Response
from psycopg import Connection
from starlette.types import Receive, Scope, Send

from localdev.internet import FakeInternet
from portal import people, weddings
from portal.app import create_app
from portal.context import Portal
from portal.database import Database
from portal.people import GOOGLE, GoogleAccount
from portal.settings import Settings

PLANNER_EMAIL = "planner@example.com"
PUBLIC = Path(__file__).parents[2] / "web" / "public"
SIGN_IN = "__Host-signin"
FORM = "__Host-form"


class World:
    def __init__(self, settings: Settings, internet: FakeInternet) -> None:
        self.settings = settings
        self.internet = internet
        # The web tests check the real pages. The server only has to hand out whatever was built.
        self._web = Path(tempfile.mkdtemp(prefix="portal-web-"))
        for name, text in (
            ("index.html", '<title>Wedding Portal</title><body><div id="root"></div>'),
            ("css/portal.css", "a{}"),
            ("assets/x.js", "1"),
        ):
            (self._web / name).parent.mkdir(exist_ok=True)
            (self._web / name).write_text(text)
        for name in ("img/seal.webp", "fonts/libre-caslon-text.woff2"):
            (self._web / name).parent.mkdir(exist_ok=True)
            shutil.copy(PUBLIC / name, self._web / name)
        self._start()
        self.run(lambda conn: conn.execute("create table checklist_start as select * from checklist_item"))

    def _start(self) -> None:
        self.app: FastAPI = create_app(self.settings, self._web)
        self._running = TestClient(self.app)
        self._running.__enter__()

    def restart(self) -> None:
        """What a new version of the site does: everything it only had in memory is gone."""
        self.stop()
        self._start()

    def stop(self) -> None:
        self._running.__exit__(None, None, None)

    def reset(self) -> None:
        self.run(
            lambda conn: conn.execute(
                """
                truncate person, wedding, email_code, attempt, checklist_item, extra_photo cascade;
                insert into checklist_item select * from checklist_start;
                update site set name = 'Wedding Portal', tagline = '', about = '', email = '', phone = '',
                    instagram = '', facebook = '', tiktok = '', photo = null, photo_version = '', photo_words = ''
                """
            )
        )
        self.internet.reset()

    @property
    def portal(self) -> Portal:
        portal: Portal = self.app.state.portal
        return portal

    @property
    def db(self) -> Database:
        return self.portal.db

    @property
    def today(self) -> date:
        return self.settings.today()

    def run[**P, T](self, work: Callable[Concatenate[Connection, P], T], *args: P.args, **kwargs: P.kwargs) -> T:
        """Does one thing the portal can do, without going through a page."""
        with self.db.transaction() as conn:
            return work(conn, *args, **kwargs)

    def sql(self, sql: str, *params: Any) -> Any:
        """The first value it finds, if any."""
        with self.db.transaction() as conn:
            cursor = conn.execute(sql.encode(), params)
            found = cursor.fetchone() if cursor.description else None
            return found[0] if found else None

    def count(self, table: str) -> int:
        count: int = self.sql(f"select count(*) from {table}")
        return count

    def phone(self, address: str = "192.0.2.1") -> Phone:
        return Phone(self, address)

    def sign_in(self, name: str) -> Phone:
        """Someone who used Google, through the real sign-in code. "Planner" is the planner."""
        email = f"{name.lower()}@example.com"
        phone = self.phone()
        user = self.run(
            people.with_google, GoogleAccount(GOOGLE, f"google-{name}", email, True, name), self.settings.admin_email
        )
        phone.person_id = user.person_id
        phone.cookies.set(SIGN_IN, self.run(people.start_sign_in, user.person_id, email, None), "localhost.local")
        return phone

    def wedding(self, name: str) -> UUID:
        """Without its checklist, so a test only sees the to-dos it adds."""
        made = self.run(weddings.create, name, None, self.today)
        self.sql("delete from task where wedding_id = %s", made)
        return made

    def code(self, wedding: UUID) -> str:
        return self.run(weddings.get, wedding).join_code

    def member(self, name: str, wedding: UUID) -> Phone:
        phone = self.sign_in(name)
        assert phone.join(self.code(wedding)).status_code == 200
        return phone

    def membership(self, phone: Phone, wedding: UUID) -> UUID:
        found: UUID = self.sql(
            "select id from membership where person_id = %s and wedding_id = %s", phone.person_id, wedding
        )
        return found


class Phone:
    """Keeps its own cookies, and sends the page's own token with every change like the web app does."""

    def __init__(self, world: World, address: str) -> None:
        self._world = world

        async def site(scope: Scope, receive: Receive, send: Send) -> None:
            await world.app(scope, receive, send)

        self.client = TestClient(site, base_url="https://localhost", follow_redirects=False, client=(address, 50000))
        self.cookies = self.client.cookies
        self.person_id = uuid4()

    def get(self, path: str, **headers: str) -> Response:
        return self.client.get(path, headers=headers)

    def json(self, path: str) -> Any:
        response = self.get(path)
        assert response.status_code == 200, f"{path}: {response.status_code} {response.text}"
        return response.json()

    def follow(self, path: str) -> tuple[str, Response]:
        """Goes where the site sends them. Returns the last address, which can be Google's."""
        response = self.get(path)
        while response.is_redirect:
            path = response.headers["location"]
            if path.startswith("https://accounts.google.com/"):
                break
            response = self.get(path)
        return path, response

    def form_token(self) -> str:
        if not self.cookies.get(FORM):
            assert self.json("/api/me")["formToken"] == self.cookies.get(FORM)
        return self.cookies.get(FORM) or ""

    def send(self, method: str, path: str, body: Any = None, token: str | None = None) -> Response:
        """Letters go as codes, like \\u00e9, so tests can also send ones that aren't real letters."""
        headers = {"X-Form-Token": self.form_token() if token is None else token, "Content-Type": "application/json"}
        content = None if body is None else json.dumps(body)
        return self.client.request(method, path, content=content, headers=headers)

    def post(self, path: str, body: Any = None) -> Response:
        return self.send("POST", path, body)

    def put(self, path: str, body: Any = None) -> Response:
        return self.send("PUT", path, body)

    def delete(self, path: str) -> Response:
        return self.send("DELETE", path)

    def upload(self, method: str, path: str, name: str, content: bytes) -> Response:
        """Claims to be a web page, because what the browser says about a file must not matter."""
        files = {"file": (name, content, "text/html")}
        return self.client.request(method, path, files=files, headers={"X-Form-Token": self.form_token()})

    # What people do

    def join(self, code: str) -> Response:
        return self.post("/api/join", {"code": code})

    def ask_for_code(self, email: str, name: str | None = None, joining: bool = False) -> Response:
        body: dict[str, Any] = {"email": email}
        if name is not None:
            body["name"] = name
        if joining:
            body["joining"] = True
        return self.post("/api/login/email", body)

    def type_code(self, code: str) -> Response:
        return self.post("/api/login/code", {"code": code})

    def google(self, subject: str, email: str, verified: bool | None, name: str) -> tuple[str, Response]:
        """Goes to Google and comes back as this person."""
        address, _ = self.follow("/oauth2/authorization/google")
        return self.back_from_google(address, subject, email, verified, name)

    def back_from_google(
        self, address: str, subject: str, email: str, verified: bool | None, name: str
    ) -> tuple[str, Response]:
        asked = parse_qs(urlsplit(address).query)
        self._world.internet.google_will_say(subject, email, verified, name, asked["nonce"][0])
        return self.follow(f"/login/oauth2/code/google?code=x&state={asked['state'][0]}")

    @property
    def signed_in(self) -> bool:
        return self.json("/api/me")["role"] is not None

    def weddings(self) -> list[str]:
        return [wedding["id"] for wedding in self.json("/api/weddings")]
