"""PostgreSQL: a few open connections to share, and the changes that build the tables."""

import hashlib
import re
from collections.abc import Mapping
from contextlib import AbstractContextManager
from pathlib import Path
from typing import Any, LiteralString

from psycopg import Connection
from psycopg.rows import class_row
from psycopg_pool import ConnectionPool

from portal.errors import NotFoundError

MIGRATIONS = Path(__file__).parent.parent / "migrations"


class Database:
    def __init__(self, address: str) -> None:
        self._pool = ConnectionPool(
            address, min_size=1, max_size=10, timeout=10, check=ConnectionPool.check_connection, open=False
        )

    def open(self) -> None:
        self._pool.open(wait=True, timeout=60)

    def close(self) -> None:
        self._pool.close()

    def transaction(self) -> AbstractContextManager[Connection]:
        """Saves everything at the end, or nothing at all if something goes wrong."""
        return self._pool.connection()

    def migrate(self) -> None:
        """Runs each new file once, in order. Two servers starting together wait for each other."""
        files = {int(re.match(r"V(\d+)__", f.name)[1]): f for f in MIGRATIONS.glob("V*.sql")}  # type: ignore[index]
        with self.transaction() as conn:
            conn.execute("select pg_advisory_xact_lock(1)")
            conn.execute(
                "create table if not exists schema_change (version int primary key, fingerprint text not null)"
            )
            done: dict[int, str] = dict(conn.execute("select version, fingerprint from schema_change").fetchall())
            from_java = set() if done else ran_by_java(conn)
            for version, file in sorted(files.items()):
                sql = file.read_text(encoding="utf-8")
                fingerprint = hashlib.sha256(sql.encode()).hexdigest()
                if version not in done:
                    if version not in from_java:
                        conn.execute(sql.encode())
                    conn.execute("insert into schema_change values (%s, %s)", (version, fingerprint))
                elif done[version] != fingerprint:
                    raise RuntimeError(f"{file.name} was edited after it ran. Add a new file instead.")


def ran_by_java(conn: Connection) -> set[int]:
    """The Java version ran these same files and kept its own list, so its database can move over as it is."""
    if value(conn, "select to_regclass('flyway_schema_history')") is None:
        return set()
    ran = conn.execute("select version::int, success from flyway_schema_history where version is not null").fetchall()
    if not all(success for _, success in ran):
        raise RuntimeError("The Java version stopped halfway through a change to this database. Fix that first.")
    return {version for version, _ in ran}


def rows[T](conn: Connection, kind: type[T], sql: LiteralString, **params: Any) -> list[T]:
    with conn.cursor(row_factory=class_row(kind)) as cursor:
        return cursor.execute(sql, params).fetchall()


def row[T](conn: Connection, kind: type[T], sql: LiteralString, **params: Any) -> T | None:
    with conn.cursor(row_factory=class_row(kind)) as cursor:
        return cursor.execute(sql, params).fetchone()


def value(conn: Connection, sql: LiteralString, **params: Any) -> Any:
    """The first column of the first row, or None."""
    found = conn.execute(sql, params).fetchone()
    return found[0] if found else None


def change_one(conn: Connection, sql: LiteralString, params: Mapping[str, Any]) -> None:
    """Every change names the wedding too, so an id from another wedding finds nothing."""
    if conn.execute(sql, params).rowcount != 1:
        raise NotFoundError
