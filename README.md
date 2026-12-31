# Wedding Portal

[![CI](https://github.com/RylanHurley/wedding-portal/actions/workflows/ci.yml/badge.svg)](https://github.com/RylanHurley/wedding-portal/actions/workflows/ci.yml)

A client portal for a wedding planner. She runs every wedding from one place, and each couple gets a private space that opens like their invitation.

**Status:** live since December 29, 2026, for one planner's business. Everything in the pictures is made up.

![The planner's page for one wedding: to-dos, documents, files, payments and notes](docs/img/planner.jpg)

![What a couple sees on a phone: a sealed envelope, their invitation with a countdown, and what to do next](docs/img/couple.jpg)

| The planner's calendar, across all weddings | The public website, which she edits herself |
|---|---|
| ![A month with to-dos from two weddings](docs/img/calendar.jpg) | ![An invitation card with the business name and a wax seal](docs/img/website.jpg) |

## What it does

- **For the planner:** every wedding, to-do and deadline in one place, documents with drafts and versions, files, links, payments, questions for the couple, private notes, and one search across all of it.
- **For the couple:** a countdown, what they need to do next, their documents, and their mood board. They join with a code and never make up a password.
- **For everyone else:** a public website with a contact form. She changes the words and photos without a developer.

## Problems worth a look

| Problem | What was done | Where |
|---|---|---|
| A new page could go out without anyone deciding who may open it. | One gate lists who may open each address. Anything not on it is refused, and a test fails if a new address is missing. | [`gate.py`](server/portal/gate.py) |
| A couple forwards their join code. | It lets two people in, then switches off. Joining locks the wedding's row, so a rush of people can't share the last spot. | [`weddings.py`](server/portal/weddings.py), [test](server/tests/test_break_in.py) |
| Several big uploads at once run a small server out of memory. | Files are stored in pieces, one upload at a time. A test sends four together and checks that only one is read at a time, in small pieces. | [`files.py`](server/portal/files.py), [test](server/tests/test_files.py) |
| Someone agrees to a contract, and the text changes later. | An agreement belongs to the exact version they read. If a new one comes out while they are reading, they are shown that one first. | [`documents.py`](server/portal/documents.py) |
| Two people answer the same question at once. | Each answer says which one it replaces. The second person is told, and gets their words back. | [`questions.py`](server/portal/questions.py) |
| A backup that was never restored might not work. | Every week, both kinds of backup are restored into an empty database and compared with the live one, row by row. | [`ops/copies`](ops/copies) |
| The server's answers and the pages' types drift apart. | The TypeScript types are written from the Python ones, and a test fails if they differ. | [`types.ts`](web/src/types.ts) |

**Attacking it before trusting it.** Before real weddings went in, a copy of the site was attacked for real: every address as the wrong person, forged forms, fake uploads, old cookies, 15 phones racing for one code. One attack got through. Wedding codes could be guessed without a limit by writing them into a cookie. [The report](https://github.com/RylanHurley/wedding-portal/issues/69) and [the fix](https://github.com/RylanHurley/wedding-portal/pull/70), with tests that fail on the old version.

## Who can see what

- **The planner** is one Google account, set in the server's settings. Her side can't be opened with an emailed code.
- **The couple** signs in with Google or a 6-digit code by email. A code works once, for ten minutes, with five tries.
- **Every wedding page checks membership in the database.** Changing the id in a link gives the same "not available" page as a wedding that doesn't exist.
- **Documents and files** are the planner's only, until she publishes or shares them. She can open any wedding exactly as its couple sees it.
- **Uploads** are judged by what is in the file, not by its name. Only pictures and PDFs open in the browser, so an uploaded web page can't run. Photos on the public website lose the place they were taken.
- **Private notes** never appear on any page a couple can open.
- **One button** signs out a lost phone.

[`test_break_in.py`](server/tests/test_break_in.py), [`test_sign_in.py`](server/tests/test_sign_in.py), [`test_planner_work.py`](server/tests/test_planner_work.py) and [`test_files.py`](server/tests/test_files.py) try to get around each of these.

## Built with

Python, FastAPI and PostgreSQL with plain SQL in [`server`](server). React and TypeScript in [`web`](web). Docker, Caddy and GitHub Actions around it. [How the code fits together](server/README.md) and [how it runs](docs/DEPLOY.md).

```mermaid
flowchart LR
    visitor([Browser]) -- https --> caddy[Caddy]
    subgraph server [One small Linux server]
        caddy --> gate
        subgraph web [FastAPI]
            gate[Gate: who may open this?] --> api[JSON for the React pages]
            gate --> site[Public website, no scripts]
        end
        api --> db[(PostgreSQL)]
        site --> db
    end
    db -- encrypted, every minute --> copies[(Off-site copies)]
    copies -- restored and compared weekly --> server
```

Every pull request has to pass:

- the server's tests, against a real PostgreSQL
- tests of what the pages say and do
- 12 full journeys as a planner and a couple, each on a laptop, an Android phone, an iPhone and an iPad both ways, in Chrome's and Safari's engines
- the real server image, started and locked down like the live one, with its backups sent away, brought back and compared
- a security scan of the code

The first version was Java and Spring Boot, and it is [still in the history](https://github.com/RylanHurley/wedding-portal/tree/e10a3fde379e6680001f3e0ee7925f2d91c8d055/src). Each of its tests was carried over by name, and this version had to pass them all before it took over.

## Run it

You need [uv](https://docs.astral.sh/uv/) and Node 24. The database starts by itself.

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
