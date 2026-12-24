"""The four cookies this site uses. None of them can be read by a script."""

import base64
from uuid import UUID

from fastapi import Request, Response
from pydantic import BaseModel, ValidationError

from portal.google import Trip
from portal.people import LIFE

SIGN_IN = "signin"
FORM = "form"
STEPS = "steps"
GOOGLE = "google"


class Steps(BaseModel):
    """Where someone is in making an account. It never says who they are, and everything in it is checked again."""

    wedding_code: str | None = None
    code_id: UUID | None = None
    email: str = ""
    name: str | None = None


class Cookies:
    def __init__(self, secure: bool) -> None:
        self._secure = secure

    def name(self, name: str) -> str:
        """Browsers only accept a __Host- cookie over https and from this exact site."""
        return f"__Host-{name}" if self._secure else name

    def read(self, request: Request, name: str) -> str | None:
        return request.cookies.get(self.name(name))

    def write(self, response: Response, name: str, value: str, seconds: int) -> None:
        response.set_cookie(
            self.name(name), value, max_age=seconds, path="/", secure=self._secure, httponly=True, samesite="lax"
        )

    def remove(self, response: Response, name: str) -> None:
        self.write(response, name, "", 0)

    def keep_sign_in(self, response: Response, token: str) -> None:
        self.write(response, SIGN_IN, token, int(LIFE.total_seconds()))

    def keep_form_token(self, response: Response, token: str) -> None:
        """Lives as long as a sign-in, so a page left open still saves after a restart."""
        self.write(response, FORM, token, int(LIFE.total_seconds()))

    def steps(self, request: Request) -> Steps:
        return self._load(request, STEPS, Steps) or Steps()

    def keep_steps(self, response: Response, steps: Steps) -> None:
        self._save(response, STEPS, steps, 3600)

    def trip(self, request: Request) -> Trip | None:
        return self._load(request, GOOGLE, Trip)

    def keep_trip(self, response: Response, trip: Trip) -> None:
        self._save(response, GOOGLE, trip, 600)

    def _load[T: BaseModel](self, request: Request, name: str, kind: type[T]) -> T | None:
        try:
            return kind.model_validate_json(base64.urlsafe_b64decode(self.read(request, name) or ""))
        except ValidationError, ValueError:
            return None

    def _save(self, response: Response, name: str, value: BaseModel, seconds: int) -> None:
        self.write(response, name, base64.urlsafe_b64encode(value.model_dump_json().encode()).decode(), seconds)
