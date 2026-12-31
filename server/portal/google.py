"""Sign in with Google: send someone there, and check what comes back really is from Google and about them."""

import base64
import hashlib
import hmac
import secrets
from urllib.parse import urlencode

import httpx2 as httpx
import jwt
from pydantic import BaseModel, ValidationError

from portal.people import GOOGLE, GoogleAccount
from portal.settings import Settings


class GoogleError(Exception):
    pass


class Trip(BaseModel):
    """Kept in a cookie while someone is at Google, so an answer meant for another browser is refused."""

    state: str
    nonce: str
    verifier: str


class Google:
    def __init__(self, settings: Settings) -> None:
        self._settings = settings
        self._keys = jwt.PyJWKClient(settings.google_keys_url, timeout=10)

    def leave(self, come_back_to: str) -> tuple[str, Trip]:
        trip = Trip(
            state=secrets.token_urlsafe(32), nonce=secrets.token_urlsafe(32), verifier=secrets.token_urlsafe(48)
        )
        challenge = base64.urlsafe_b64encode(hashlib.sha256(trip.verifier.encode()).digest()).rstrip(b"=").decode()
        address = f"{self._settings.google_sign_in_url}?" + urlencode(
            {
                "response_type": "code",
                "client_id": self._settings.google_client_id,
                "scope": "openid profile email",
                "redirect_uri": come_back_to,
                "state": trip.state,
                "nonce": trip.nonce,
                # Always ask which account, so a shared computer never picks one by itself.
                "prompt": "select_account",
                "code_challenge": challenge,
                "code_challenge_method": "S256",
            }
        )
        return address, trip

    def come_back(self, trip: Trip | None, state: str, code: str, come_back_to: str) -> GoogleAccount:
        if trip is None or not hmac.compare_digest(trip.state.encode(), state.encode()):
            raise GoogleError("not the browser that left")
        try:
            answer = httpx.post(
                self._settings.google_token_url,
                data={
                    "grant_type": "authorization_code",
                    "code": code,
                    "redirect_uri": come_back_to,
                    "client_id": self._settings.google_client_id,
                    "client_secret": self._settings.google_client_secret.get_secret_value(),
                    "code_verifier": trip.verifier,
                },
                timeout=10,
            )
            answer.raise_for_status()
            token = answer.json()["id_token"]
            claims = jwt.decode(
                token,
                self._keys.get_signing_key_from_jwt(token).key,
                algorithms=["RS256"],
                audience=self._settings.google_client_id,
                issuer=GOOGLE,
                leeway=60,
                options={"require": ["exp", "iat", "iss", "aud", "sub", "nonce"]},
            )
            if not hmac.compare_digest(str(claims["nonce"]).encode(), trip.nonce.encode()):
                raise GoogleError("an answer to a different question")
            return GoogleAccount(
                issuer=claims["iss"],
                subject=claims["sub"],
                email=claims.get("email"),
                email_verified=claims.get("email_verified"),
                name=claims.get("name"),
            )
        except (httpx.HTTPError, jwt.PyJWTError, ValueError, KeyError, TypeError, ValidationError) as e:
            raise GoogleError(type(e).__name__) from e
