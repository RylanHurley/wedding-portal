#!/usr/bin/env bash
# Makes one encrypted backup, then proves it works: decrypts it, restores it into an empty
# throwaway database and compares the number of rows in every table with the original.
# Needs Docker, DATABASE_URL and BACKUP_PASSPHRASE. Writes portal.dump.gpg.
set -euo pipefail
export DATABASE_URL BACKUP_PASSPHRASE

image=postgres:18
copy="restore-check-$$"
trap 'docker rm -f "$copy" > /dev/null 2>&1 || true' EXIT

live() { docker run --rm -i --network host -e DATABASE_URL "$image" sh -c "$1"; }
restored() { docker exec -i "$copy" "$@"; }
count_rows="select format('select %L, count(*) from %I', table_name, table_name)
  from information_schema.tables where table_schema = 'public' order by table_name \\gexec"

before=$(echo "$count_rows" | live 'psql -XqAt -v ON_ERROR_STOP=1 "$DATABASE_URL"')

live 'pg_dump --format=custom --no-owner --no-acl "$DATABASE_URL"' \
  | gpg --batch --yes --quiet --symmetric --cipher-algo AES256 --pinentry-mode loopback \
      --passphrase-fd 3 --output portal.dump.gpg 3<<< "$BACKUP_PASSPHRASE"

docker run -d --name "$copy" -e POSTGRES_HOST_AUTH_METHOD=trust "$image" > /dev/null
for _ in $(seq 60); do
  restored psql -h 127.0.0.1 -U postgres -qc 'select 1' > /dev/null 2>&1 && break
  sleep 1
done

gpg --batch --quiet --decrypt --pinentry-mode loopback --passphrase-fd 3 portal.dump.gpg 3<<< "$BACKUP_PASSPHRASE" \
  | restored pg_restore -h 127.0.0.1 -U postgres -d postgres --no-owner --exit-on-error
after=$(echo "$count_rows" | restored psql -h 127.0.0.1 -U postgres -XqAt -v ON_ERROR_STOP=1)

if [ -z "$before" ] || [ "$before" != "$after" ]; then
  echo "The restored copy does not match the original." >&2
  diff <(echo "$before") <(echo "$after") >&2 || true
  exit 1
fi
echo "Backup restored and checked: $(echo "$after" | wc -l) tables, $(du -h portal.dump.gpg | cut -f1)."
