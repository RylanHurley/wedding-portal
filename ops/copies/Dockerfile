# PostgreSQL plus what the off-site copies need. The same image runs the database, makes the copies and tests them.
FROM postgres:18
RUN apt-get update \
  && apt-get install -y --no-install-recommends ca-certificates curl gnupg pgbackrest \
  && rm -rf /var/lib/apt/lists/*
COPY pgbackrest.conf /etc/pgbackrest/pgbackrest.conf
COPY --chmod=755 copies.sh /usr/local/bin/copies
CMD ["postgres", "-c", "archive_mode=on", "-c", "archive_timeout=60", \
  "-c", "archive_command=pgbackrest --stanza=portal archive-push %p"]
