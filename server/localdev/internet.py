"""Stands in for Google and for the email service, so the portal's real sign-in code runs without the internet."""

import json
import re
import time
from collections.abc import Callable
from dataclasses import dataclass
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from typing import Any

import jwt
from cryptography.hazmat.primitives.asymmetric import rsa

from portal.people import GOOGLE


@dataclass(frozen=True)
class Mail:
    to: str
    subject: str
    text: str
    reply_to: str | None = None

    @property
    def code(self) -> str:
        digits = re.search(r"\b\d{6}\b", self.text)
        assert digits is not None
        return digits[0]


class FakeInternet:
    def __init__(self) -> None:
        self.mails: list[Mail] = []
        self.email_status = 200
        self.refused = 0
        self.last_key: str | None = None
        self.google_answer: dict[str, Any] = {}
        self.signing_key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        key = json.loads(jwt.algorithms.RSAAlgorithm.to_jwk(self.signing_key.public_key()))
        self._keys = {"keys": [key | {"kid": "test", "use": "sig", "alg": "RS256"}]}
        self._server = ThreadingHTTPServer(("127.0.0.1", 0), self._handler())
        Thread(target=self._server.serve_forever, daemon=True).start()

    def address(self, path: str) -> str:
        return f"http://127.0.0.1:{self._server.server_port}{path}"

    def reset(self) -> None:
        self.mails.clear()
        self.email_status = 200
        self.refused = 0

    def close(self) -> None:
        self._server.shutdown()
        self._server.server_close()

    def wait_for_mail(self, number: int) -> Mail:
        """Emails are sent in the background, so give one a moment to arrive."""
        wait_until(lambda: len(self.mails) >= number)
        return self.mails[number - 1]

    def google_will_say(self, subject: str, email: str, verified: bool | None, name: str, nonce: str) -> None:
        """What Google will say about the next person who signs in."""
        now = int(time.time())
        self.google_answer = {
            "iss": GOOGLE,
            "aud": "test",
            "sub": subject,
            "email": email,
            "email_verified": verified,
            "name": name,
            "nonce": nonce,
            "iat": now,
            "exp": now + 600,
        }

    def _answer(self, path: str, body: bytes, key: str | None) -> tuple[int, Any]:
        if path == "/keys":
            return 200, self._keys
        if path == "/token":
            token = jwt.encode(self.google_answer, self.signing_key, algorithm="RS256", headers={"kid": "test"})
            return 200, {"access_token": "a", "token_type": "Bearer", "expires_in": 3600, "id_token": token}
        self.last_key = key
        if self.email_status == 200:
            mail = json.loads(body)
            self.mails.append(Mail(mail["to"][0], mail["subject"], mail["text"], mail.get("reply_to")))
        else:
            self.refused += 1
        return self.email_status, {"id": "1"}

    def _handler(self) -> type[BaseHTTPRequestHandler]:
        internet = self

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                self.do_POST()

            def do_POST(self) -> None:
                body = self.rfile.read(int(self.headers.get("Content-Length", 0)))
                status, answer = internet._answer(self.path, body, self.headers.get("Authorization"))
                self.send_response(status)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(json.dumps(answer).encode())

            def log_message(self, format: str, *args: Any) -> None:
                pass

        return Handler


def wait_until(ready: Callable[[], bool]) -> None:
    for _ in range(400):
        if ready():
            return
        time.sleep(0.025)
    raise AssertionError("waited too long")
