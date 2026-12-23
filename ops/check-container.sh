#!/usr/bin/env bash
# Starts the real server image with as much memory as the live site has, next to an empty database,
# and checks the things only a running server can show. Used by CI.
set -euo pipefail

docker run -d --name db -e POSTGRES_PASSWORD=ci -p 5432:5432 postgres:18 > /dev/null
docker run -d --name portal --memory 512m --network host \
  -e DATABASE_HOST=localhost -e DATABASE_NAME=postgres -e DATABASE_USER=postgres -e DATABASE_PASSWORD=ci \
  -e GOOGLE_CLIENT_ID=ci -e GOOGLE_CLIENT_SECRET=ci -e ADMIN_EMAIL=planner@example.com \
  --restart on-failure portal > /dev/null

fail() { echo "FAILED: $1" >&2; docker logs --tail 40 portal >&2; exit 1; }
site=http://localhost:8080

for _ in $(seq 90); do curl -fs "$site/health" > /dev/null && break; sleep 1; done
[ "$(curl -s "$site/health")" = ok ] || fail "the site did not start"

curl -s -o /dev/null -D - "$site/planner" | grep -qi '^location: .*/login' || fail "the planner's page is open"
[ "$(curl -s -o /dev/null -w '%{http_code}' "$site/dev-login")" = 302 ] || fail "the local sign-in is in the image"
[ "$(docker exec portal id -un)" = portal ] || fail "the site runs as root"

# Behind the host's https, Google must be told to come back to an https address.
curl -s -o /dev/null -D - -H 'X-Forwarded-Proto: https' "$site/oauth2/authorization/google" \
  | grep -i '^location:' | grep -q 'redirect_uri=https://' || fail "sign-in would return to http"

docker exec -i db psql -U postgres -q <<'SQL'
insert into wedding (id, name, join_code) values (gen_random_uuid(), 'Sofia & James', 'TEST2345');
insert into shared_file (id, wedding_id, name, content_type, size, content, audience)
  select gen_random_uuid(), id, 'photo.png', 'image/png', 4, '\x89504e47', 'COUPLE' from wedding;
SQL
DATABASE_URL=postgresql://postgres:ci@localhost:5432/postgres BACKUP_PASSPHRASE=ci bash "$(dirname "$0")/backup.sh"
if grep -aq 'Sofia' portal.dump.gpg; then fail "the backup is readable without the passphrase"; fi

docker stop db > /dev/null
[ "$(curl -s -m 60 -o /dev/null -w '%{http_code}' "$site/health")" = 500 ] || fail "health says ok without a database"
echo "Container checks passed."
