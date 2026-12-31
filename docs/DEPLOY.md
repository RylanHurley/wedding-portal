# How it runs

One small rented Linux server runs everything in Docker: the site, its database, and [Caddy](https://caddyserver.com) in front for https.

## A new version

1. Every check on the pull request has to pass, and then it is merged.
2. The server builds that exact commit and starts it.
3. It waits for `/health` to say `ok`. If that doesn't happen, the last good version goes back by itself.

## What is locked down

- **The database can't be reached from the internet**, and it can't reach the internet either. Its only way out leads to the storage for the copies.
- **The site isn't the database's admin.** Its account only owns its own data.
- **The containers** can't get more rights than they start with. The site's has none of Linux's special ones, doesn't run as root, and has a limit on memory and processes.
- **The server** only answers for https, http (which sends people to https) and ssh with a key. Security updates install themselves.
- **Secrets** are only on the server, in files that only root can read.

## Settings

| Name | What it is |
|---|---|
| `DATABASE_HOST`, `DATABASE_NAME`, `DATABASE_USER`, `DATABASE_PASSWORD` | A PostgreSQL 18 database. `DATABASE_PORT` if it isn't 5432. |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | An OAuth client of type "Web application", with `https://YOUR-ADDRESS/login/oauth2/code/google` as a redirect address. |
| `ADMIN_EMAIL` | The planner's Google address. Change it and the planner's side opens for the new one and closes for the old one at once. |
| `EMAIL_API_KEY`, `EMAIL_FROM` | [Resend](https://resend.com), for the sign-in codes. Leave both empty and people can only sign in with Google. |

The site refuses to start if one it needs is missing. The database's tables are made and updated when it starts.

After moving to a new host, type wrong wedding codes from two different networks and look in the `attempt` table. The two must show different addresses. If they show the same one, everybody shares one limit.

## Backups

[`ops/copies`](../ops/copies) keeps encrypted copies at another company:

- The database sends its change log at least every 60 seconds, and a full copy every night. Copies are kept for 30 days.
- Every night there is a second copy, made with a different tool. The storage's own lock keeps anyone from deleting it for 30 days, even someone who broke into the server.
- Every week both are restored into an empty container, and every row is compared with the live database.
- `/health/copies` says `ok` only while all of that is up to date. An uptime check can watch it.
- CI does the whole round trip on every change, against a stand-in for the storage.

## Bring it back from the copies

You need the passphrase and a key for the storage, in the `PGBACKREST_REPO1_...` settings listed in [`ops/check-container.sh`](../ops/check-container.sh). In a container of the `ops/copies` image with an empty data folder:

```
pgbackrest --stanza=portal restore
```

Then start PostgreSQL on that folder. It plays back the change log and stops at the last change that got out. To go back to a moment before a mistake, add `--type=time --target="2027-01-15 14:30:00-06" --target-action=promote`.

If those copies are damaged or deleted, use the newest file in the storage's `locked` folder on an empty PostgreSQL 18 database:

```
gpg --decrypt portal-DATE.dump.gpg > portal.dump
pg_restore --no-owner --exit-on-error -d "NEW_DATABASE_URL" portal.dump
```

Delete `portal.dump` afterwards, because it isn't encrypted.
