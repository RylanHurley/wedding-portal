"""Runs the live site: python -m portal"""

import os

import uvicorn

# The host handles https and passes the original address along. Only trusted from a private network.
PRIVATE = "127.0.0.0/8,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,100.64.0.0/10,::1/128,fc00::/7"

if __name__ == "__main__":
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
