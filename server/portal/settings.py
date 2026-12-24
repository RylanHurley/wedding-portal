"""Everything that differs between the live site, a local copy and the tests. Secrets come from the environment."""

from datetime import date, datetime
from zoneinfo import ZoneInfo

from psycopg.conninfo import make_conninfo
from pydantic import SecretStr
from pydantic_settings import BaseSettings

from portal.forms import Email


class Settings(BaseSettings):
    """The site refuses to start without a valid admin email."""

    database_host: str
    database_port: int = 5432
    database_name: str
    database_user: str
    database_password: SecretStr

    # The one person who runs the portal.
    admin_email: Email
    time_zone: ZoneInfo = ZoneInfo("America/Chicago")

    google_client_id: str
    google_client_secret: SecretStr
    google_sign_in_url: str = "https://accounts.google.com/o/oauth2/v2/auth"
    google_token_url: str = "https://oauth2.googleapis.com/token"  # noqa: S105
    google_keys_url: str = "https://www.googleapis.com/oauth2/v3/certs"

    # Sends sign-in codes through resend.com. Leave both empty and people can only sign in with Google.
    email_api_key: SecretStr = SecretStr("")
    email_from: str = ""
    email_api_url: str = "https://api.resend.com/emails"

    # Only a local copy without https turns this off.
    secure_cookies: bool = True

    @property
    def database(self) -> str:
        return make_conninfo(
            host=self.database_host,
            port=self.database_port,
            dbname=self.database_name,
            user=self.database_user,
            password=self.database_password.get_secret_value(),
        )

    @property
    def email_ready(self) -> bool:
        return bool(self.email_api_key.get_secret_value().strip() and self.email_from.strip())

    def today(self) -> date:
        """Today where the planner works, so nothing is marked late the evening before."""
        return datetime.now(self.time_zone).date()
