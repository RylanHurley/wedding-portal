import pytest
from pydantic import ValidationError

from portal.settings import Settings


def test_the_app_refuses_to_start_without_a_real_admin_email(monkeypatch: pytest.MonkeyPatch) -> None:
    for name in ("DATABASE_HOST", "DATABASE_NAME", "DATABASE_USER", "DATABASE_PASSWORD", "GOOGLE_CLIENT_ID"):
        monkeypatch.setenv(name, "x")
    monkeypatch.setenv("GOOGLE_CLIENT_SECRET", "x")
    monkeypatch.delenv("ADMIN_EMAIL", raising=False)
    with pytest.raises(ValidationError):
        Settings()  # type: ignore[call-arg]
    for wrong in ("", "not-an-email"):
        monkeypatch.setenv("ADMIN_EMAIL", wrong)
        with pytest.raises(ValidationError):
            Settings()  # type: ignore[call-arg]
    monkeypatch.setenv("ADMIN_EMAIL", "planner@example.com")
    assert Settings().admin_email == "planner@example.com"  # type: ignore[call-arg]
