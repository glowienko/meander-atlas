#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

source "$REPO_ROOT/scripts/lib/env.sh"
load_dotenv "$REPO_ROOT/.env"
resolve_docker_host

PROJECT="${COMPOSE_PROJECT_NAME:-meander-atlas-mvp}"
POSTGRES_CONTAINER="${PROJECT}-postgres-1"
BACKEND_CONTAINER="${PROJECT}-backend-1"
DB_USER="${POSTGRES_USER:-meander}"
DB_NAME="${POSTGRES_DB:-meander_atlas}"
APP_PORT_VAL="${APP_PORT:-8080}"
BACKUPS_DIR="${APP_BACKUPS_DIR:-${HOME}/meander-atlas-data/backups}"

SKIP_PRE_BACKUP=false
DUMP_ARG=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --latest)
      DUMP_ARG="--latest"
      shift
      ;;
    --skip-pre-backup)
      SKIP_PRE_BACKUP=true
      shift
      ;;
    -h|--help)
      printf 'Usage: %s <backup.dump | --latest> [--skip-pre-backup]\n' "$0"
      exit 0
      ;;
    -*)
      printf 'FAIL: unknown flag: %s\n' "$1" >&2
      exit 1
      ;;
    *)
      DUMP_ARG="$1"
      shift
      ;;
  esac
done

if [[ -z "$DUMP_ARG" ]]; then
  printf 'Usage: %s <backup.dump | --latest> [--skip-pre-backup]\n\n' "$0" >&2
  if [[ -d "$BACKUPS_DIR" ]]; then
    printf 'Available backups in %s:\n' "$BACKUPS_DIR" >&2
    find "$BACKUPS_DIR" -maxdepth 1 -type f -name 'meander_atlas_*.dump' -size +0c -print0 \
      | xargs -0 ls -lh -t 2>/dev/null >&2 || printf '  (none)\n' >&2
  fi
  exit 1
fi

if [[ "$DUMP_ARG" == "--latest" ]]; then
  if [[ ! -d "$BACKUPS_DIR" ]]; then
    printf 'FAIL: backups directory does not exist: %s\n' "$BACKUPS_DIR" >&2
    exit 1
  fi
  DUMP_FILE="$(find "$BACKUPS_DIR" -maxdepth 1 -type f -name 'meander_atlas_*.dump' -size +0c -print0 \
    | xargs -0 ls -t 2>/dev/null | head -n 1 || true)"
  if [[ -z "$DUMP_FILE" ]]; then
    printf 'FAIL: no backup dumps found in %s\n' "$BACKUPS_DIR" >&2
    exit 1
  fi
else
  DUMP_FILE="$DUMP_ARG"
fi

if [[ ! -f "$DUMP_FILE" || ! -s "$DUMP_FILE" ]]; then
  printf 'FAIL: backup file not found or empty: %s\n' "$DUMP_FILE" >&2
  exit 1
fi

if ! docker ps --format '{{.Names}}' | grep -Fxq "$POSTGRES_CONTAINER"; then
  printf 'FAIL: Postgres container %s is not running (run ./scripts/dev-up.sh or start postgres first)\n' "$POSTGRES_CONTAINER" >&2
  exit 1
fi

printf '[restore-db] validating dump archive: %s\n' "$DUMP_FILE"
TOC_OUTPUT="$(docker exec -i "$POSTGRES_CONTAINER" pg_restore --list < "$DUMP_FILE")"
if ! printf '%s\n' "$TOC_OUTPUT" | grep -q 'TABLE DATA public places'; then
  printf 'FAIL: archive does not contain public.places table data: %s\n' "$DUMP_FILE" >&2
  exit 1
fi

CURRENT_PLACES="$(docker exec "$POSTGRES_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -tAc \
  "SELECT CASE WHEN to_regclass('public.places') IS NULL THEN 0 ELSE (SELECT count(*) FROM places) END;" \
  2>/dev/null | tr -d '[:space:]')"
CURRENT_PLACES="${CURRENT_PLACES:-0}"

if [[ "$CURRENT_PLACES" -gt 0 && "$SKIP_PRE_BACKUP" != "true" ]]; then
  printf '[restore-db] current DB has %s places; taking pre-restore safety snapshot first...\n' "$CURRENT_PLACES"
  "$REPO_ROOT/scripts/backup-db.sh" --tag pre-restore
fi

BACKEND_WAS_RUNNING=false
if docker ps --format '{{.Names}}' | grep -Fxq "$BACKEND_CONTAINER"; then
  BACKEND_WAS_RUNNING=true
  printf '[restore-db] stopping %s...\n' "$BACKEND_CONTAINER"
  docker stop "$BACKEND_CONTAINER" >/dev/null
fi

printf '[restore-db] recreating clean database %s...\n' "$DB_NAME"
docker exec "$POSTGRES_CONTAINER" psql -U "$DB_USER" -d postgres -v ON_ERROR_STOP=1 \
  -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '${DB_NAME}' AND pid <> pg_backend_pid();" \
  -c "DROP DATABASE IF EXISTS \"${DB_NAME}\";" \
  -c "CREATE DATABASE \"${DB_NAME}\" OWNER \"${DB_USER}\" TEMPLATE template0 ENCODING 'UTF8' LC_COLLATE 'en_US.utf8' LC_CTYPE 'en_US.utf8';" \
  >/dev/null

printf '[restore-db] restoring archive via pg_restore...\n'
docker exec -i "$POSTGRES_CONTAINER" pg_restore -U "$DB_USER" -d "$DB_NAME" --no-owner --role="$DB_USER" < "$DUMP_FILE"

if [[ "$BACKEND_WAS_RUNNING" == "true" ]]; then
  printf '[restore-db] starting %s (Flyway migrations + city seeding will run if needed)...\n' "$BACKEND_CONTAINER"
  docker start "$BACKEND_CONTAINER" >/dev/null
  for _ in $(seq 1 60); do
    if curl -fsS "http://127.0.0.1:${APP_PORT_VAL}/api/v1/atlas/health" >/dev/null 2>&1; then
      break
    fi
    sleep 2
  done
fi

printf '[restore-db] verification counts:\n'
docker exec "$POSTGRES_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -c \
  "SELECT 'places' AS table_name, count(*) FROM places
   UNION ALL SELECT 'place_memberships', count(*) FROM place_memberships
   UNION ALL SELECT 'region_boundaries', count(*) FROM region_boundaries
   UNION ALL SELECT 'cities', CASE WHEN to_regclass('public.cities') IS NULL THEN 0 ELSE (SELECT count(*) FROM cities) END
   UNION ALL SELECT 'resolution_jobs', count(*) FROM resolution_jobs;"

printf '[restore-db] PASS: restored from %s\n' "$DUMP_FILE"
