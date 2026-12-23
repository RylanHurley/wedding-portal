# Going live

The site runs on [Render](https://render.com): one small server and one PostgreSQL database, both described in [`render.yaml`](../render.yaml). At the December 2026 prices that is $7 + $6 + $1.50 for 5 GB of storage, so about $14.50 a month.

## First time

1. **Google sign-in.** In the Google Cloud console, create a project, fill in the consent screen (External, then Publish), and create an OAuth client of type "Web application". Its redirect address is `https://YOUR-ADDRESS/login/oauth2/code/google`.
2. **Hosting.** In Render, choose New, then Blueprint, and pick this repository. It asks for three values:
   - `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` from step 1
   - `ADMIN_EMAIL`, the planner's Google address
3. **Check it.** `https://YOUR-ADDRESS/health` says `ok`. Sign in as the planner, create a test wedding, and join it from a second Google account.

## After that

- **New versions** go live by themselves when a change is merged and every check has passed.
- **If a new version is bad**, open the service in Render and choose Rollback on the last good one.
- **Backups.** Render can restore the database to any moment in the past 3 days. [`ops/backup.sh`](../ops/backup.sh) makes a second, encrypted copy to keep somewhere else. It restores each copy into an empty database and compares every table before calling it good. CI runs it on every change.

## Restore from the second copy

Create an empty PostgreSQL 18 database, then:

```
gpg --decrypt portal.dump.gpg > portal.dump
pg_restore --no-owner --exit-on-error -d "NEW_DATABASE_URL" portal.dump
```

Point the `DATABASE_*` settings at the new database and restart the site. Delete `portal.dump` afterwards, because it isn't encrypted.
