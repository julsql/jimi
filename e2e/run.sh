#!/usr/bin/env bash
# Runs the end-to-end tests with a throwaway MariaDB, removed afterwards.
# Usage: e2e/run.sh [playwright arguments]
set -euo pipefail
cd "$(dirname "$0")"

db="jimi-e2e-db-$$"
trap 'docker rm -f "$db" >/dev/null 2>&1 || true' EXIT

# Data lives in memory, the port is picked by Docker and only open to this machine.
docker run -d --name "$db" --tmpfs /var/lib/mysql -p 127.0.0.1::3306 \
  -e MARIADB_DATABASE=jimi_e2e -e MARIADB_USER=jimi -e MARIADB_PASSWORD=jimi \
  -e MARIADB_RANDOM_ROOT_PASSWORD=1 mariadb:12.3 >/dev/null

for _ in $(seq 60); do
  docker exec "$db" healthcheck.sh --connect --innodb_initialized >/dev/null 2>&1 && break
  sleep 2
done
docker exec "$db" healthcheck.sh --connect --innodb_initialized >/dev/null

E2E_DB_PORT="$(docker port "$db" 3306/tcp | head -1 | sed 's/.*://')"
export E2E_DB_PORT
npx playwright test "$@"
