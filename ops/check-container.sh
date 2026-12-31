#!/usr/bin/env bash
# Starts the real server image next to an empty database, locked down like the live one and with less memory,
# and checks the things only a running server can show. Used by CI.
set -euo pipefail

here=$(dirname "$0")
docker build -q -t portal-db "$here/copies" > /dev/null

# A stand-in for the storage company, with an https certificate made here.
keys=$(mktemp -d)
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=storage.test -addext subjectAltName=DNS:storage.test \
  -keyout "$keys/private.key" -out "$keys/public.crt" 2> /dev/null
chmod -R a+rX "$keys"
cat > "$keys/copies.env" <<'ENV'
PGBACKREST_REPO1_S3_ENDPOINT=storage.test
PGBACKREST_REPO1_S3_BUCKET=copies
PGBACKREST_REPO1_S3_REGION=us-east-1
PGBACKREST_REPO1_S3_KEY=ci-key
PGBACKREST_REPO1_S3_KEY_SECRET=ci-secret-key
PGBACKREST_REPO1_CIPHER_PASS=ci-passphrase
PGBACKREST_REPO1_STORAGE_CA_FILE=/keys/public.crt
CURL_CA_BUNDLE=/keys/public.crt
ENV
docker network create copies > /dev/null
docker run -d --name storage --network copies --network-alias storage.test -v "$keys:/keys:ro" -v /data \
  --entrypoint sh versity/versitygw:v1.12.0 -c 'mkdir -p /data/copies && exec versitygw --port :443 --region us-east-1 \
    --access ci-key --secret ci-secret-key --cert /keys/public.crt --key /keys/private.key posix /data' > /dev/null

docker run -d --name db --network copies -p 5432:5432 --shm-size 128m -v "$keys:/keys:ro" --env-file "$keys/copies.env" \
  -e POSTGRES_PASSWORD=ci portal-db > /dev/null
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
grep -qi '^location: .*/login' <<< "$(curl -s -o /dev/null -D - "$site/planner")" || fail "the planner's page is open"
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

# The copies: made, sent, brought back in an empty container and compared, like every week on the server.
in_db() { docker exec -u postgres db "$@"; }
test_copies() {
  docker run --rm --network copies --user postgres --memory 1g -v "$keys:/keys:ro" --env-file "$keys/copies.env" \
    -e PGHOST=db -e PGPASSWORD=ci "$@" portal-db copies check
}
[ "$(curl -s "$site/health/copies")" = "late: change log, nightly copy, restore test" ] || fail "copies look fine without any"
in_db copies start || { docker logs --tail 20 db; docker logs --tail 20 storage; fail "the first copy failed"; }
in_db copies minute
docker exec -i db psql -U portal -q -c "insert into wedding (id, name, join_code) values (gen_random_uuid(), 'After the full copy', 'TEST6789')"
test_copies || { docker logs --tail 20 db; fail "the copies didn't come back the same"; }
[ "$(curl -s "$site/health/copies")" = ok ] || fail "fresh copies are called late: $(curl -s "$site/health/copies")"
# Not "ls | grep -q": grep stops at the first match, ls then can't finish writing, and that counts as a failure.
grep -q 'dump.gpg' <<< "$(docker exec storage ls -R /data/copies/portal /data/copies/locked)" || fail "the second copy isn't in the storage"
if docker exec storage grep -raqE 'Sofia|After the full copy' /data/copies; then fail "the copies are readable without the passphrase"; fi
if test_copies -e PGBACKREST_REPO1_CIPHER_PASS=wrong > /dev/null 2>&1; then fail "the wrong passphrase opens the copies"; fi

echo "Memory in use: $(docker stats --no-stream --format '{{.MemUsage}}' portal)"
docker stop db > /dev/null
[ "$(status /health)" = 500 ] || fail "health says ok without a database"
echo "Container checks passed."
