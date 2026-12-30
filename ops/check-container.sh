#!/usr/bin/env bash
# Starts the real server image next to an empty database, locked down like the live one and with less memory,
# and checks the things only a running server can show. Used by CI.
set -euo pipefail

docker run -d --name db -e POSTGRES_PASSWORD=ci -p 5432:5432 postgres:18 > /dev/null
for _ in $(seq 60); do docker exec db pg_isready -h 127.0.0.1 -U postgres > /dev/null && break; sleep 1; done
# The site's own database user isn't an admin.
docker exec -i db psql -U postgres -q -v ON_ERROR_STOP=1 <<'SQL'
create role portal login password 'ci';
create database portal owner portal;
SQL
docker run -d --name portal --memory 512m --memory-swap 512m --network host \
  --cap-drop ALL --security-opt no-new-privileges:true --pids-limit 400 \
  -e DATABASE_HOST=localhost -e DATABASE_NAME=portal -e DATABASE_USER=portal -e DATABASE_PASSWORD=ci \
  -e GOOGLE_CLIENT_ID=ci -e GOOGLE_CLIENT_SECRET=ci -e ADMIN_EMAIL=planner@example.com \
  --restart on-failure portal > /dev/null

fail() { echo "FAILED: $1" >&2; docker logs --tail 40 portal >&2; exit 1; }
status() { curl -s -m 60 -o /dev/null -w '%{http_code}' "$site$1"; }
up() { for _ in $(seq 90); do [ "$(curl -s "$site/health")" = ok ] && return; sleep 1; done; fail "$1"; }
site=http://localhost:8080

up "the site did not start"
curl -s -o /dev/null -D - "$site/planner" | grep -qi '^location: .*/login' || fail "the planner's page is open"
[ "$(status /dev-login)" = 302 ] || fail "the local sign-in is in the image"
[ "$(docker exec portal id -un)" = portal ] || fail "the site runs as root"
script=$(curl -s "$site/login" | grep -o '/assets/[^"]*\.js') || fail "the login page has no script"
[ "$(status "$script")" = 200 ] || fail "the pages' script is missing"
[ "$(status /css/portal.css)" = 200 ] || fail "the pages' styles are missing"

# Behind the host's https, Google must be told to come back to an https address.
curl -s -o /dev/null -D - -H 'X-Forwarded-Proto: https' "$site/oauth2/authorization/google" \
  | grep -i '^location:' | grep -Eq 'redirect_uri=https(:|%3A)' || fail "sign-in would return to http"

docker exec -i db psql -U portal -q -v ON_ERROR_STOP=1 <<'SQL'
insert into wedding (id, name, join_code) values (gen_random_uuid(), 'Sofia & James', 'TEST2345');
insert into shared_file (id, wedding_id, name, content_type, size, audience)
  select gen_random_uuid(), id, 'photo.png', 'image/png', 4, 'COUPLE' from wedding;
insert into file_piece (file_id, number, content) select id, 0, '\x89504e47' from shared_file;
SQL
docker restart portal > /dev/null
up "it did not start a second time, with something in the database"

DATABASE_URL=postgresql://portal:ci@localhost:5432/portal BACKUP_PASSPHRASE=ci bash "$(dirname "$0")/backup.sh"
if grep -aq 'Sofia' portal.dump.gpg; then fail "the backup is readable without the passphrase"; fi

echo "Memory in use: $(docker stats --no-stream --format '{{.MemUsage}}' portal)"
docker stop db > /dev/null
[ "$(status /health)" = 500 ] || fail "health says ok without a database"
echo "Container checks passed."
