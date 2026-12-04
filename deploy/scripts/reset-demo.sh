#!/usr/bin/env bash
set -euo pipefail

if [ "${1:-}" != "--confirm-demo-reset" ]; then
  echo "Usage: $0 --confirm-demo-reset" >&2
  exit 1
fi

COMPOSE_FILE="${COMPOSE_FILE:-/opt/examforge/docker-compose.prod.yml}"
DB_USER="${POSTGRES_USER:-examforge}"
DB_NAME="${POSTGRES_DB:-examforge}"
BACKUP_FILE="/tmp/examforge-pre-reset-$(date +%Y%m%d%H%M%S).sql"

echo "==> Backing up database to ${BACKUP_FILE}"
docker compose -f "${COMPOSE_FILE}" exec -T postgres pg_dump -U "${DB_USER}" "${DB_NAME}" > "${BACKUP_FILE}"

echo "==> Resetting demo data and restarting app to re-run repeatable seeds"
docker compose -f "${COMPOSE_FILE}" exec -T postgres psql -U "${DB_USER}" -d "${DB_NAME}" -c \
  "TRUNCATE TABLE audit_logs, notifications, attempt_events, attempt_answers, exam_attempts RESTART IDENTITY CASCADE;"
docker compose -f "${COMPOSE_FILE}" restart app

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
bash "${SCRIPT_DIR}/smoke.sh" "${APP_BASE_URL:-http://127.0.0.1:8080}"
