#!/usr/bin/env bash
# Moves a database from the real Java image to the real new image, the way the live site will,
# and checks the things only a running server can show. Used by CI.
# Needs both images: portal (Java) and portal-python.
set -euo pipefail

site=http://localhost:8080
fail() { echo "FAILED: $1" >&2; docker logs --tail 40 portal >&2; exit 1; }
sql() { docker exec -i db psql -U postgres -qXAt -v ON_ERROR_STOP=1; }

# With as much memory as the live site has.
start() {
  docker run -d --name portal --memory 512m --network host \
    -e DATABASE_HOST=localhost -e DATABASE_NAME=postgres -e DATABASE_USER=postgres -e DATABASE_PASSWORD=ci \
    -e GOOGLE_CLIENT_ID=ci -e GOOGLE_CLIENT_SECRET=ci -e ADMIN_EMAIL=planner@example.com \
    --restart on-failure "$1" > /dev/null
  for _ in $(seq 90); do curl -fs "$site/health" > /dev/null && break; sleep 1; done
  [ "$(curl -s "$site/health")" = ok ] || fail "$1 did not start"
}

docker run -d --name db -e POSTGRES_PASSWORD=ci -p 5432:5432 postgres:18 > /dev/null
start portal
sql <<'SQL'
insert into wedding (id, name, join_code) values (gen_random_uuid(), 'Sofia & James', 'TEST2345');
insert into shared_file (id, wedding_id, name, content_type, size, content, audience)
  select gen_random_uuid(), id, 'plan.pdf', 'application/pdf', 1200000, convert_to(repeat('0123456789ab', 100000), 'UTF8'), 'COUPLE'
  from wedding;
SQL
saved=$(sql <<< "select name, md5(content) from shared_file")
docker rm -f portal > /dev/null

start portal-python
moved=$(sql <<< "select name, md5(string_agg(p.content, ''::bytea order by p.number))
  from shared_file f join file_piece p on p.file_id = f.id group by f.id")
[ -n "$saved" ] && [ "$moved" = "$saved" ] || fail "the file changed on the way over"
[ "$(sql <<< "select name from wedding")" = 'Sofia & James' ] || fail "the wedding did not come along"
docker restart portal > /dev/null
for _ in $(seq 60); do curl -fs "$site/health" > /dev/null && break; sleep 1; done
[ "$(curl -s "$site/health")" = ok ] || fail "it did not start a second time"

curl -s -o /dev/null -D - "$site/planner" | grep -qi '^location: .*/login' || fail "the planner's page is open"
[ "$(curl -s -o /dev/null -w '%{http_code}' "$site/dev-login")" = 302 ] || fail "the local sign-in is in the image"
[ "$(docker exec portal id -un)" = portal ] || fail "the site runs as root"
script=$(curl -s "$site/login" | grep -o '/assets/[^"]*\.js') || fail "the login page has no script"
[ "$(curl -s -o /dev/null -w '%{http_code}' "$site$script")" = 200 ] || fail "the pages' script is missing"
[ "$(curl -s -o /dev/null -w '%{http_code}' "$site/css/portal.css")" = 200 ] || fail "the pages' styles are missing"

# Behind the host's https, Google must be told to come back to an https address.
curl -s -o /dev/null -D - -H 'X-Forwarded-Proto: https' "$site/oauth2/authorization/google" \
  | grep -i '^location:' | grep -Eq 'redirect_uri=https(:|%3A)' || fail "sign-in would return to http"

DATABASE_URL=postgresql://postgres:ci@localhost:5432/postgres BACKUP_PASSPHRASE=ci \
  bash "$(dirname "$0")/../ops/backup.sh"
if grep -aq 'Sofia' portal.dump.gpg; then fail "the backup is readable without the passphrase"; fi

docker stop db > /dev/null
[ "$(curl -s -m 60 -o /dev/null -w '%{http_code}' "$site/health")" = 500 ] || fail "health says ok without a database"
echo "Container checks passed. Memory in use: $(docker stats --no-stream --format '{{.MemUsage}}' portal)"
