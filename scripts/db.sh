#!/usr/bin/env bash
# Runs Postgres with pgvector in rootless Podman, reachable from this machine only.
# Usage: scripts/db.sh up | down | status
set -euo pipefail

NAME=presales-copilot-db
IMAGE=docker.io/pgvector/pgvector:pg17
VOLUME=presales-copilot-pgdata
PORT=5433

up() {
  if [ "$(podman ps --filter "name=^${NAME}$" --format '{{.Names}}')" != "$NAME" ]; then
    if podman container exists "$NAME"; then
      podman start "$NAME" >/dev/null
    else
      podman run -d --name "$NAME" \
        -e POSTGRES_USER=copilot -e POSTGRES_PASSWORD=copilot -e POSTGRES_DB=copilot \
        -p "127.0.0.1:${PORT}:5432" \
        -v "${VOLUME}:/var/lib/postgresql/data" \
        "$IMAGE" >/dev/null
    fi
  fi

  for _ in $(seq 1 60); do
    # Over TCP on purpose: during first init the server only listens on its local socket.
    if podman exec "$NAME" pg_isready -q -h 127.0.0.1 -U copilot -d copilot; then
      # Tests get their own database, so they never touch the real corpus.
      if [ "$(podman exec "$NAME" psql -U copilot -d copilot -tAc \
          "SELECT 1 FROM pg_database WHERE datname = 'copilot_test'")" != "1" ]; then
        podman exec "$NAME" psql -q -U copilot -d copilot -c "CREATE DATABASE copilot_test"
      fi
      echo "Database ready on 127.0.0.1:${PORT}"
      return 0
    fi
    sleep 1
  done
  echo "Database did not become ready in time. Logs: podman logs $NAME" >&2
  return 1
}

case "${1:-}" in
  up) up ;;
  down) podman stop "$NAME" >/dev/null && echo "Database stopped (data kept in volume $VOLUME)" ;;
  status) podman ps -a --filter "name=^${NAME}$" --format '{{.Names}}: {{.Status}}' ;;
  *) echo "Usage: $0 up|down|status" >&2; exit 2 ;;
esac
