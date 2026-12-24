from localdev import types


def test_the_pages_know_what_the_server_sends() -> None:
    assert types.FILE.read_text(encoding="utf-8") == types.write(), "run: python -m localdev.types"
