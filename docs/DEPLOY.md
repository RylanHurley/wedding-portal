# Going live

The site runs on [Render](https://render.com): one small server and one PostgreSQL database, both described in [`render.yaml`](../render.yaml). At the December 2026 prices that is $7 + $6 + $1.50 for 5 GB of storage, so about $14.50 a month.

## First time

Do it once with your own Google account as the planner, and hand it over at the end.

1. **Buy the web address.** Sign-in by email needs one, and people trust it more. Any registrar works.
2. **Google sign-in.** In the Google Cloud console, create a project, fill in the consent screen (External, then Publish), and create an OAuth client of type "Web application". Add two redirect addresses, so both keep working:
   - `https://YOUR-ADDRESS/login/oauth2/code/google`
   - `https://YOUR-SERVICE.onrender.com/login/oauth2/code/google`
3. **Hosting.** In Render, choose New, then Blueprint, and pick this repository. It asks for five values:
   - `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` from step 2
   - `ADMIN_EMAIL`: your own Google address for now
   - `EMAIL_API_KEY` and `EMAIL_FROM`: leave both empty until step 5. Until then people can only sign in with Google.
4. **Connect the address.** In the service's settings, add it under Custom Domains and copy the records Render shows into the place you bought it.
5. **Sign-in by email.** In [Resend](https://resend.com), add the same address, copy its records over too, and wait for "Verified". Make an API key that can only send. In Render, set `EMAIL_API_KEY` to the key and `EMAIL_FROM` to something like `Your Business <hello@YOUR-ADDRESS>`.
6. **Try it.** `https://YOUR-ADDRESS/health` says `ok`. Sign in as the planner, create a practice wedding, and join it from a phone with an email that isn't Google's. Upload a photo and a PDF. A wedding can't be deleted, so call it "Practice".
7. **Check the guessing limits see real addresses.** From two different networks, type wrong wedding codes. In the `attempt` table, the two must show different addresses. If they show the same one, everybody shares one limit.
8. **Turn on the watching and the second backup** before any real client is in it.
9. **Hand it over.** Change `ADMIN_EMAIL` to the planner's Google address. The planner's side opens for that account and closes for yours at once. Then the planner fills in "Your website" and reads through "Your checklist".

Turn on 2-step verification for Google, GitHub, Render, Resend and the place you bought the address. Anyone who gets into one of those gets into the site.

## After that

- **New versions** go live by themselves when a change is merged and every check has passed.
- **If a new version is bad**, open the service in Render and choose Rollback on the last good one.
- **Backups.** Render can restore the database to any moment in the past 3 days. [`ops/copies`](../ops/copies) also keeps encrypted copies at another company, for a server you run yourself:
  - The database sends its change log at least every 60 seconds, and a full copy every night. Copies are kept for 30 days.
  - Every night there is a second copy, made with a different tool. The storage's own lock keeps anyone from deleting it for 30 days, even someone who broke into the server.
  - Every week both are restored into an empty container, and every row is compared with the live database.
  - `/health/copies` says `ok` only while all of that is up to date. Point an uptime check at it.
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
