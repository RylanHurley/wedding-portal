# How it fits together

- **One server, one address.** It answers `/api/...` with JSON and hands out the built React pages. The public website is plain HTML with no script, so search engines and link previews can read it.
- **One gate in front of everything.** [`gate.py`](portal/gate.py) lists who may open each address. An address that isn't listed is refused before anything sent to it is read, and a test fails if a new one is missing from the list.
- **Every query about a wedding names the wedding**, so an id from someone else's finds nothing.
- **Plain SQL.** The first nine files in [`migrations`](migrations) are the Java version's own, byte for byte. The tenth keeps files in small pieces, so a big one never has to fit in memory.
- **The shapes React uses come from Python.** `python -m localdev.types` writes [`types.ts`](../web/src/types.ts), and a test fails if it is out of date.

## Tests

- [`tests`](tests) has every test from the Java version under the same name, plus some for what is new here. They run against a real PostgreSQL that downloads itself.
- [`web/src`](../web/src) tests what the pages say and do.
- [`web/e2e`](../web/e2e) uses the whole thing in Chrome's and Safari's engines, as a planner and as a couple.

## If a database from the Java version ever moves over

It has the same first nine files and keeps its own list of what ran, so this version starts on it as it is and only adds what is new. That is one way: files are kept in pieces afterwards, which the Java version can't read. Back up with [`ops/backup.sh`](../ops/backup.sh) first.
