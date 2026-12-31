"""Runs the live site: python -m portal"""

import logging
import os

import uvicorn

# The host handles https and passes the original address along. Only trusted from a private network.
PRIVATE = "127.0.0.0/8,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,100.64.0.0/10,::1/128,fc00::/7"


class OnlyThePage(logging.Filter):
    """The log says which page was opened. Not what was searched for, and not Google's one-time code."""

    def filter(self, record: logging.LogRecord) -> bool:
        if isinstance(record.args, tuple) and len(record.args) == 5:
            who, method, address, *rest = record.args
            record.args = (who, method, str(address).partition("?")[0], *rest)
        return True


if __name__ == "__main__":
    logging.getLogger("uvicorn.access").addFilter(OnlyThePage())
    # One process on purpose: big uploads wait for each other inside it.
    uvicorn.run(
        "portal.app:create_app",
        factory=True,
        host="0.0.0.0",  # noqa: S104
        port=int(os.environ.get("PORT", "8080")),
        proxy_headers=True,
        forwarded_allow_ips=PRIVATE,
        server_header=False,
        ws="none",
        timeout_graceful_shutdown=20,
    )
