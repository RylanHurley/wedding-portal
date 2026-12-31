# Wedding Portal

[![CI](https://github.com/RylanHurley/wedding-portal/actions/workflows/ci.yml/badge.svg)](https://github.com/RylanHurley/wedding-portal/actions/workflows/ci.yml)

A client portal for a wedding planner. The planner runs every wedding from one place, and each couple gets a private space of their own.

**Status:** built and tested, not live yet.

## Who can see what

- **The planner** is one Google account, set in the server's settings. She creates weddings and sees all of them. Her side can't be opened with an emailed code.
- **The couple** types the code from their planner and makes an account right there, with Google or any email. The code lets two people in, then switches off, so a forwarded one is useless.
- **The public website** is a paper invitation with a wax seal, in words and photos the planner changes herself: her name, about, four spots for photos, contact and social links. Photos are shrunk, turned upright and stripped of the place they were taken.
- **Every wedding starts with the same checklist**, dated from the wedding day. If the day moves, the open steps move too. To-dos show as a list or a calendar.
- **The planner can see any wedding as its couple does.** It is their real page, with every button off.
- **There are no passwords.** Email accounts get a 6-digit code that works once, for ten minutes, with five tries. Whichever way someone signs in, the same confirmed email is the same account.
- **People stay signed in**, even when the server restarts. The database keeps a fingerprint of each device's cookie, so one button signs out a lost phone.
- **Every wedding page checks membership in the database.** Changing the id in a link gives the same "not available" page as a wedding that doesn't exist.
- **New pages are locked by default** until someone decides who may open them.
- **Join codes** are random, change when someone is removed, and stop working for an hour after ten tries.
- **Documents** stay private until published. While the planner edits a draft, clients keep seeing the last published version. An agreement belongs to the exact version someone read.
- **Files** start as the planner's only. The type is read from the file's contents, and only pictures and PDFs open in the browser. Anything else can only be downloaded, so an uploaded web page can't run.
- **Big uploads take turns** and go to the database in pieces, so several at once can't run the small server out of memory.
- **Private notes** never appear on any client page.

[`test_break_in.py`](server/tests/test_break_in.py), [`test_sign_in.py`](server/tests/test_sign_in.py), [`test_planner_work.py`](server/tests/test_planner_work.py) and [`test_files.py`](server/tests/test_files.py) try to get around each of these rules.

## What it does

- **For the planner:** every wedding, to-do and deadline in one place, documents with drafts and versions, files, links, payments, private notes, and one search across all of it.
- **For the couple:** a page that opens like their invitation, with a countdown, what they need to do next, their documents and their mood board.
- **For keeps:** the planner can download everything as ordinary files at any time.

## Built with

Python, FastAPI and PostgreSQL in [`server`](server), React and TypeScript in [`web`](web). [How it fits together](server/README.md).

Every pull request runs the server's tests against a real PostgreSQL, tests what the pages say, and uses the whole site as a planner and a couple in Chrome's and Safari's engines. It also builds the real server image, starts it locked down, sends encrypted copies of its database to a stand-in for off-site storage, brings them back and compares every row. See [Going live](docs/DEPLOY.md).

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
