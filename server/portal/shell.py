"""The one HTML file behind every React page. It holds no data: the pages ask for that, and the gate decides."""

from pathlib import Path

from fastapi.responses import HTMLResponse

# The public website runs no scripts at all. These pages may run ours, and only talk to this site.
OUR_SCRIPTS = (
    "default-src 'none'; script-src 'self'; connect-src 'self'; style-src 'self'; img-src 'self'; font-src 'self'; "
    "form-action 'self'; base-uri 'none'; frame-ancestors 'none'"
)
NOT_BUILT = '<!doctype html><title>Wedding Portal</title><div id="root">Run "npm run build" in web/ first.</div>'


class Shell:
    def __init__(self, web: Path) -> None:
        built = web / "index.html"
        self._html = built.read_text(encoding="utf-8") if built.exists() else NOT_BUILT

    def page(self, status: int = 200) -> HTMLResponse:
        return HTMLResponse(self._html, status, {"Content-Security-Policy": OUR_SCRIPTS})
