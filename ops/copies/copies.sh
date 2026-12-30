#!/usr/bin/env bash
# The portal's copies at another company. Everything is encrypted before it leaves the server.
#   copies start    once, when the storage is new
#   copies minute   every minute: leaves a mark in the database, so there is always a change to send
#   copies nightly  a full copy, plus a second one made another way, which the storage won't let anyone delete for 30 days
#   copies check    every week, in an empty container: puts both back and compares every row with the live database
# PostgreSQL sends its change log by itself, at least every 60 seconds (see the Dockerfile).
set -euo pipefail
umask 077

export PGDATABASE=portal PGUSER=postgres
passphrase=${PGBACKREST_REPO1_CIPHER_PASS:?}
work=$(mktemp -d)
clean_up() {
  [ ! -f "$PGDATA/postmaster.pid" ] || [ -z "${restored:-}" ] || pg_ctl -D "$PGDATA" -m immediate stop > /dev/null || true
  rm -rf "$work"
}
trap clean_up EXIT

fail() { echo "FAILED: $1" >&2; exit 1; }
sql() { psql -XqAt -v ON_ERROR_STOP=1 "$@"; }
mark() { sql -c "insert into copy_check values ('$1', now()) on conflict (what) do update set at = now()"; }

# The key goes in through a pipe, so it never shows in the list of running programs.
storage() {
  curl --config - -fsS --retry 3 --max-time 600 --aws-sigv4 "aws:amz:${PGBACKREST_REPO1_S3_REGION:?}:s3" "${@:2}" \
    "https://${PGBACKREST_REPO1_S3_ENDPOINT:?}/${PGBACKREST_REPO1_S3_BUCKET:?}/locked/$1" \
    <<< "user = \"${PGBACKREST_REPO1_S3_KEY:?}:${PGBACKREST_REPO1_S3_KEY_SECRET:?}\""
}
lock_up() { gpg --homedir "$work" --batch --quiet --pinentry-mode loopback --passphrase-fd 3 "$@" 3<<< "$passphrase"; }

send_dump() {
  pg_dump --format=custom --no-owner --no-acl | lock_up --symmetric --cipher-algo AES256 --output "$work/sent"
  storage "$1" --upload-file "$work/sent"
}

# One line per table: its name, how many rows, and a fingerprint of everything in them.
fingerprints() {
  sql "$@" <<'SQL'
set timezone = 'UTC';
select format('select %L, count(*), md5(string_agg(md5(t::text), '''' order by md5(t::text))) from public.%I t', table_name, table_name)
  from information_schema.tables
  where table_schema = 'public' and table_type = 'BASE TABLE' and table_name <> 'copy_check'
  order by table_name \gexec
SQL
}

minute() {
  # Stops adding marks while the storage is unreachable, so they don't pile up on the disk.
  sql -c "insert into copy_check values ('minute', now()) on conflict (what) do update set at = now()
    where (select last_failed_time is null or last_failed_time < last_archived_time from pg_stat_archiver)"
}

nightly() {
  pgbackrest --stanza=portal --type=full backup
  send_dump "portal-$(date -u +%Y-%m-%d-%H%M%S).dump.gpg"
  mark nightly
}

check() {
  local began=$SECONDS before after="" point file dump
  for _ in 1 2 3; do
    before=$(fingerprints)
    point="check-$(date +%s)"
    file=$(sql -c "select pg_walfile_name(pg_create_restore_point('$point'))")
    sql -c "select pg_switch_wal()" > /dev/null
    dump="check-$(date -u +%Y-%m-%d-%H%M%S).dump.gpg"
    send_dump "$dump"
    after=$(fingerprints)
    [ "$before" != "$after" ] || break
    echo "Someone changed something meanwhile. Trying again."
  done
  [ -n "$before" ] || fail "the live database has no tables"
  [ "$before" = "$after" ] || fail "the live database kept changing, so there was nothing to compare with"

  for _ in $(seq 120); do
    [ "$(sql -c "select last_archived_wal collate \"C\" >= '$file' from pg_stat_archiver")" != t ] || break
    sleep 1
  done
  mkdir -p -m 700 "$PGDATA"
  [ -z "$(ls -A "$PGDATA")" ] || fail "this isn't an empty container"
  restored=yes
  pgbackrest --stanza=portal --type=name --target="$point" --target-action=promote restore
  # The restored one must never send its own changes to the storage.
  pg_ctl -D "$PGDATA" -w -t 300 -l "$work/log" \
    -o "-c archive_mode=off -c listen_addresses='' -c unix_socket_directories='$work'" start > /dev/null \
    || { tail -20 "$work/log" >&2; fail "the restored database didn't start"; }
  for _ in $(seq 300); do
    [ "$(sql -h "$work" -c "select pg_is_in_recovery()")" != f ] || break
    sleep 1
  done
  diff <(echo "$before") <(fingerprints -h "$work") >&2 || fail "the restored copy doesn't match the live database"

  storage "$dump" --output "$work/back"
  createdb -h "$work" from_dump
  lock_up --decrypt "$work/back" | pg_restore -h "$work" -d from_dump --no-owner --no-acl --exit-on-error
  diff <(echo "$before") <(fingerprints -h "$work" -d from_dump) >&2 || fail "the second copy doesn't match the live database"

  mark restored
  echo "Both copies came back the same as the live database: $(wc -l <<< "$before") tables, $((SECONDS - began)) seconds."
}

case "${1:-}" in
  start) pgbackrest --stanza=portal stanza-create; minute; nightly ;;
  minute | nightly | check) "$1" ;;
  *) sed -n '2,6s/^# *//p' "$0" >&2; exit 1 ;;
esac
