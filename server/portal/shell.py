"""The one HTML file behind every React page. It holds no data: the pages ask for that, and the gate decides.

The business name is the exception, so the tab and the first moment on screen are hers and not blank.
"""

from collections.abc import Callable
from html import escape
from pathlib import Path

import psycopg
from fastapi.responses import HTMLResponse

# The public website runs no scripts at all. These pages may run ours, and only talk to this site.
OUR_SCRIPTS = (
    "default-src 'none'; script-src 'self'; connect-src 'self'; style-src 'self'; img-src 'self'; font-src 'self'; "
    "form-action 'self'; base-uri 'none'; frame-ancestors 'none'"
)
TITLE = "<title>Wedding Portal</title>"
ROOT = '<div id="root"></div>'
# The names are written in this, so ask for it before the styles do. On a slow phone that is a second or two.
LETTERING = '<link rel="preload" href="/fonts/pinyon-script.woff2" as="font" type="font/woff2" crossorigin>'
NOT_BUILT = '<!doctype html><title>Wedding Portal</title><div id="root">Run "npm run build" in web/ first.</div>'


class Shell:
    def __init__(self, web: Path, name: Callable[[], str]) -> None:
        self.web = web
        self._name = name
        built = web / "index.html"
        self._html = built.read_text(encoding="utf-8") if built.exists() else NOT_BUILT

    def page(self, path: str, status: int = 200) -> HTMLResponse:
        """What is in the root stays until the real page has everything it needs, and looks like the top of it."""
        try:
            name = escape(self._name())
        except psycopg.Error:
            name = "Wedding Portal"
        top = f'<a href="/">{name}</a>'
        first = (
            f'<main class="sign opening"><p class="business">{top}</p></main>'
            if status == 200 and path.startswith(("/login", "/join"))
            else f'<header class="bar">{top}</header>'
        )
        html = self._html.replace(TITLE, f"<title>{name}</title>").replace(ROOT, f'<div id="root">{first}</div>')
        if status != 200 or path.startswith("/weddings") or "/preview" in path:
            html = html.replace("<body>", '<body class="paper">').replace("</title>", f"</title>{LETTERING}", 1)
        return HTMLResponse(html, status, {"Content-Security-Policy": OUR_SCRIPTS})
