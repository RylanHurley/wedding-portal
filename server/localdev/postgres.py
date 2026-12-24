"""A real PostgreSQL for the tests and the local copy, without installing one.

Uses the packages the zonky project publishes on Maven Central, checked against a fixed fingerprint.
"""

import hashlib
import io
import platform
import shutil
import socket
import subprocess
import tarfile
import tempfile
import time
import zipfile
from pathlib import Path

import httpx2 as httpx
import psycopg

VERSION = "18.7.0"
PACKAGES = {
    "Windows": ("windows-amd64", "789d0261833f6c1fc9ea9e0a882ba5ef5d49366144516a44ed6fd7461d08c3f8"),
    "Linux": ("linux-amd64", "10a1954a80519c634b59a9c452c3a4c5ea24c409fa0a65ba28b76f36157edecc"),
    "Darwin": ("darwin-arm64v8", "42b3812af4fd991ba3b06378590069b082a5912c77ee35b54b25800fcfc52af1"),
}


def _programs() -> Path:
    """Downloaded and unpacked once per computer."""
    kind, fingerprint = PACKAGES[platform.system()]
    folder = Path(tempfile.gettempdir()) / f"portal-postgres-{VERSION}-{fingerprint[:12]}"
    if folder.exists():
        return folder / "bin"
    name = f"embedded-postgres-binaries-{kind}"
    address = f"https://repo1.maven.org/maven2/io/zonky/test/postgres/{name}/{VERSION}/{name}-{VERSION}.jar"
    package = httpx.get(address, timeout=120).raise_for_status().content
    if hashlib.sha256(package).hexdigest() != fingerprint:
        raise RuntimeError(f"{address} is not the file it should be")
    unpacked = Path(tempfile.mkdtemp(prefix="portal-postgres-"))
    with zipfile.ZipFile(io.BytesIO(package)) as jar:
        inside = next(entry for entry in jar.namelist() if entry.endswith(".txz"))
        with tarfile.open(fileobj=io.BytesIO(jar.read(inside)), mode="r:xz") as archive:
            archive.extractall(unpacked, filter="tar")
    try:
        unpacked.rename(folder)
    except OSError:  # Another run got there first.
        shutil.rmtree(unpacked, ignore_errors=True)
    return folder / "bin"


def address(port: int, database: str) -> str:
    return f"host=127.0.0.1 port={port} user={Postgres.user} password={Postgres.password} dbname={database}"


def create(port: int, database: str) -> None:
    with psycopg.connect(address(port, "postgres"), autocommit=True) as conn:
        conn.execute(f'create database "{database}"'.encode())


class Postgres:
    """Starts empty, on a free port, and leaves nothing behind."""

    user = "postgres"
    password = "postgres"

    def __init__(self) -> None:
        programs = _programs()
        self._pg_ctl = programs / "pg_ctl"
        self._folder = Path(tempfile.mkdtemp(prefix="portal-data-"))
        subprocess.run(
            [programs / "initdb", "-D", self._folder, "-U", self.user, "-A", "trust", "-E", "UTF8", "--no-sync",
             "--locale-provider=builtin", "--builtin-locale=C.UTF-8", "--locale=C"],
            check=True, stdout=subprocess.DEVNULL,
        )  # fmt: skip
        with socket.socket() as free:
            free.bind(("127.0.0.1", 0))
            self.port: int = free.getsockname()[1]
        options = {
            "port": self.port,
            "listen_addresses": "127.0.0.1",
            "max_connections": 200,
            "fsync": "off",
            "synchronous_commit": "off",
            "full_page_writes": "off",
        }
        if platform.system() != "Windows":
            options["unix_socket_directories"] = str(self._folder)
        settings = [part for name, value in options.items() for part in ("-c", f"{name}={value}")]
        with (self._folder / "server.log").open("w") as log:
            self._server = subprocess.Popen(
                [programs / "postgres", "-D", self._folder, *settings], stdout=log, stderr=subprocess.STDOUT
            )
        self._wait()

    def _wait(self) -> None:
        for _ in range(300):
            try:
                psycopg.connect(address(self.port, "postgres"), connect_timeout=2).close()
                return
            except psycopg.OperationalError:
                if self._server.poll() is not None:
                    break
                time.sleep(0.1)
        raise RuntimeError((self._folder / "server.log").read_text())

    def stop(self) -> None:
        subprocess.run(
            [self._pg_ctl, "stop", "-D", self._folder, "-m", "immediate", "-w"], check=False, stdout=subprocess.DEVNULL
        )
        self._server.wait(30)
        shutil.rmtree(self._folder, ignore_errors=True)
