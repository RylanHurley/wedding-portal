# The Python and React version

The same portal as the Java one in [`src`](../src), rebuilt: Python and FastAPI here, React and TypeScript in [`web`](../web), and the same PostgreSQL tables. The Java version stays until this one takes over.

## How it fits together

- **One server, one address.** It answers `/api/...` with JSON and hands out the built React pages. The public website is plain HTML with no script, so search engines and link previews can read it.
- **One gate in front of everything.** [`gate.py`](portal/gate.py) lists who may open each address. An address that isn't listed is refused before anything sent to it is read, and a test fails if a new one is missing from the list.
- **Every query about a wedding names the wedding**, so an id from someone else's finds nothing.
- **Plain SQL.** The first nine files in [`migrations`](migrations) are the Java version's own, byte for byte. The tenth keeps files in small pieces, so a big one never has to fit in memory.
- **The shapes React uses come from Python.** `python -m localdev.types` writes [`types.ts`](../web/src/types.ts), and a test fails if it is out of date.

## Tests

- [`tests`](tests) has every test from the Java version under the same name, plus some for what is new here. They run against a real PostgreSQL that downloads itself.
- [`web/src`](../web/src) tests what the pages say and do.
- [`web/e2e`](../web/e2e) uses the whole thing in Chrome's and Safari's engines, as a planner and as a couple.

## Run it

You need [uv](https://docs.astral.sh/uv/) and Node 24. Docker isn't needed.

```
cd web
npm ci
npm run build
cd ../server
uv run python -m localdev      # then open http://localhost:8080/dev-login
```

```
cd server && uv run pytest -n 4
cd web && npm run check && npm test && npm run e2e
```

The local version uses made-up people and skips Google. Emailed codes show up at http://localhost:8080/dev-login/mail. None of that is in the server image.

## Moving the live site over

It reads the same settings, uses the same Google return address and answers the same `/health`, so only the image changes: build it with `docker build -f server/Dockerfile .` from the top folder.

1. **Back up with [`ops/backup.sh`](../ops/backup.sh) first.** The first start moves every file into pieces, and the Java version can't read them after that. Going back means restoring this backup.
2. **Stop the Java version**, so nothing is saved after the backup.
3. **Start this one on the same database.** It sees what the Java version already ran and only adds what is new. People stay signed in.
4. **Check** that `/health` says `ok`, then open a wedding, a document and a file.

CI does this on every change with both real images: [`check-container.sh`](check-container.sh).
