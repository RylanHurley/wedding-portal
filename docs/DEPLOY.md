# Going live

The site runs on [Render](https://render.com): one small server and one PostgreSQL database, both described in [`render.yaml`](../render.yaml). At the December 2026 prices that is $7 + $6 + $1.50 for 5 GB of storage, so about $14.50 a month.

## First time

1. **Google sign-in.** In the Google Cloud console, create a project, fill in the consent screen (External, then Publish), and create an OAuth client of type "Web application". Its redirect address is `https://YOUR-ADDRESS/login/oauth2/code/google`.
2. **Hosting.** In Render, choose New, then Blueprint, and pick this repository. It asks for five values:
   - `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` from step 1
   - `ADMIN_EMAIL`, the planner's Google address
   - `EMAIL_API_KEY` and `EMAIL_FROM` from step 3. Leave both empty for now and people can only sign in with Google.
3. **Sign-in by email.** This needs a web address of your own. In [Resend](https://resend.com), add that address, copy the records it shows into the place you bought the address, and wait for "Verified". Make an API key that can only send. In Render, set `EMAIL_API_KEY` to the key and `EMAIL_FROM` to something like `Your Business <hello@YOUR-ADDRESS>`.
4. **Check it.** `https://YOUR-ADDRESS/health` says `ok`. Sign in as the planner, create a test wedding, and join it from a phone with a different email.
5. **Write the website.** As the planner, open "Your website" and add the business name, words, links and a photo.
6. **Check the guessing limits see real addresses.** From two different networks, type wrong wedding codes. In the `attempt` table, the two must show different addresses. If they show the same one, everybody shares one limit.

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
