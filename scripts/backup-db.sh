#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

source "$REPO_ROOT/scripts/lib/env.sh"
load_dotenv "$REPO_ROOT/.env"
resolve_docker_host

ALLOW_EMPTY=false
SKIP_IF_STOPPED=false
QUIET=false
IF_STALE_HOURS=""
TAG=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --allow-empty)
      ALLOW_EMPTY=true
      shift
      ;;
    --skip-if-stopped)
      SKIP_IF_STOPPED=true
      shift
      ;;
    --quiet)
      QUIET=true
      shift
      ;;
    --if-stale)
      if [[ $# -lt 2 || ! "$2" =~ ^[0-9]+$ ]]; then
        printf 'FAIL: --if-stale requires a non-negative integer number of hours\n' >&2
        exit 1
      fi
      IF_STALE_HOURS="$2"
      shift 2
      ;;
    --tag)
      if [[ $# -lt 2 || ! "$2" =~ ^[A-Za-z0-9_-]+$ ]]; then
        printf 'FAIL: --tag must match [A-Za-z0-9_-]+\n' >&2
        exit 1
      fi
      TAG="$2"
      shift 2
      ;;
    -h|--help)
      printf 'Usage: %s [--allow-empty] [--skip-if-stopped] [--if-stale HOURS] [--tag LABEL] [--quiet]\n' "$0"
      exit 0
      ;;
    *)
      printf 'FAIL: unknown argument: %s\n' "$1" >&2
      exit 1
      ;;
  esac
done

log() {
  if [[ "$QUIET" != "true" ]]; then
    printf '[backup-db] %s\n' "$*"
  fi
}

PROJECT="${COMPOSE_PROJECT_NAME:-meander-atlas-mvp}"
POSTGRES_CONTAINER="${PROJECT}-postgres-1"
DB_USER="${POSTGRES_USER:-meander}"
DB_NAME="${POSTGRES_DB:-meander_atlas}"
BACKUPS_DIR="${APP_BACKUPS_DIR:-${HOME}/meander-atlas-data/backups}"

if ! command -v docker >/dev/null 2>&1; then
  if [[ "$SKIP_IF_STOPPED" == "true" ]]; then
    log "docker CLI not found; skipping scheduled backup"
    exit 0
  fi
  printf 'FAIL: docker CLI not found on PATH\n' >&2
  exit 1
fi

if ! docker info >/dev/null 2>&1 || ! docker ps --format '{{.Names}}' | grep -Fxq "$POSTGRES_CONTAINER"; then
  if [[ "$SKIP_IF_STOPPED" == "true" ]]; then
    log "Postgres container ${POSTGRES_CONTAINER} is not running; skipping scheduled backup"
    exit 0
  fi
  printf 'FAIL: Postgres container %s is not running\n' "$POSTGRES_CONTAINER" >&2
  exit 1
fi

mkdir -p "$BACKUPS_DIR"

if [[ -n "$IF_STALE_HOURS" ]]; then
  if python3 - "$BACKUPS_DIR" "$IF_STALE_HOURS" <<'PY'
import glob, os, sys, time

backups_dir, hours = sys.argv[1], int(sys.argv[2])
dumps = [
    p for p in glob.glob(os.path.join(backups_dir, "meander_atlas_*.dump"))
    if os.path.isfile(p) and os.path.getsize(p) > 0
]
if not dumps:
    sys.exit(1)
newest = max(dumps, key=os.path.getmtime)
age_hours = (time.time() - os.path.getmtime(newest)) / 3600.0
sys.exit(0 if age_hours < hours else 1)
PY
  then
    log "latest backup in ${BACKUPS_DIR} is fresher than ${IF_STALE_HOURS}h; skipping"
    exit 0
  fi
fi

PLACES_COUNT="$(docker exec "$POSTGRES_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -tAc \
  "SELECT CASE WHEN to_regclass('public.places') IS NULL THEN 0 ELSE (SELECT count(*) FROM places) END;" \
  2>/dev/null | tr -d '[:space:]')"
PLACES_COUNT="${PLACES_COUNT:-0}"

FLYWAY_VERSION="$(docker exec "$POSTGRES_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -tAc \
  "SELECT CASE WHEN to_regclass('public.flyway_schema_history') IS NULL THEN 'none' ELSE COALESCE((SELECT max(version::int)::text FROM flyway_schema_history WHERE success AND version ~ '^[0-9]+$'), 'none') END;" \
  2>/dev/null | tr -d '[:space:]')"
FLYWAY_VERSION="${FLYWAY_VERSION:-none}"

EXISTING_COUNT="$(find "$BACKUPS_DIR" -maxdepth 1 -type f -name 'meander_atlas_*.dump' -size +0c | wc -l | tr -d '[:space:]')"

if [[ "$PLACES_COUNT" -eq 0 && "$EXISTING_COUNT" -gt 0 && "$ALLOW_EMPTY" != "true" ]]; then
  LATEST_EXISTING="$(find "$BACKUPS_DIR" -maxdepth 1 -type f -name 'meander_atlas_*.dump' -size +0c -print0 | xargs -0 ls -t 2>/dev/null | head -n 1 || true)"
  printf 'FAIL: refusing to back up an empty database (0 places) while %s non-empty backup(s) exist in %s\n' "$EXISTING_COUNT" "$BACKUPS_DIR" >&2
  if [[ -n "$LATEST_EXISTING" ]]; then
    printf '      To restore your latest backup, run: ./scripts/restore-db.sh "%s"\n' "$LATEST_EXISTING" >&2
  fi
  printf '      Pass --allow-empty only if you intentionally want a snapshot of an empty database.\n' >&2
  exit 2
fi

TIMESTAMP="$(date '+%Y%m%d_%H%M%S')"
SUFFIX=""
if [[ -n "$TAG" ]]; then
  SUFFIX="_${TAG}"
fi
FINAL_FILE="${BACKUPS_DIR}/meander_atlas_${TIMESTAMP}${SUFFIX}.dump"
PART_FILE="${BACKUPS_DIR}/.meander_atlas_${TIMESTAMP}${SUFFIX}.dump.part"

cleanup() {
  rm -f "$PART_FILE"
}
trap cleanup EXIT INT TERM

log "dumping ${DB_NAME} from ${POSTGRES_CONTAINER} (places=${PLACES_COUNT}, flyway=V${FLYWAY_VERSION})..."
docker exec "$POSTGRES_CONTAINER" pg_dump -Fc -Z 6 -U "$DB_USER" -d "$DB_NAME" > "$PART_FILE"

if [[ ! -s "$PART_FILE" ]]; then
  printf 'FAIL: pg_dump produced an empty archive\n' >&2
  exit 1
fi

TOC_OUTPUT="$(docker exec -i "$POSTGRES_CONTAINER" pg_restore --list < "$PART_FILE")"
if ! printf '%s\n' "$TOC_OUTPUT" | grep -q 'TABLE DATA public places'; then
  printf 'FAIL: pg_restore --list verification failed (missing public.places table data)\n' >&2
  exit 1
fi

chmod 600 "$PART_FILE"
mv "$PART_FILE" "$FINAL_FILE"

PRUNED_SUMMARY="$(python3 - "$BACKUPS_DIR" "$FINAL_FILE" <<'PY'
import datetime, os, re, sys

backups_dir, protected_file = sys.argv[1], os.path.abspath(sys.argv[2])
pattern = re.compile(r"^meander_atlas_(\d{8})_(\d{6})(?:_[A-Za-z0-9_-]+)?\.dump$")

entries = []
for name in os.listdir(backups_dir):
    m = pattern.match(name)
    if not m:
        continue
    full = os.path.abspath(os.path.join(backups_dir, name))
    if not os.path.isfile(full) or os.path.getsize(full) == 0:
        continue
    dt = datetime.datetime.strptime(m.group(1) + m.group(2), "%Y%m%d%H%M%S")
    entries.append((dt, full))

entries.sort(key=lambda item: (item[0], item[1]), reverse=True)

keep = {protected_file}
daily_keys, weekly_keys, monthly_keys = set(), set(), set()

for dt, full in entries:
    d_key = dt.strftime("%Y-%m-%d")
    w_key = dt.strftime("%G-W%V")
    m_key = dt.strftime("%Y-%m")
    if d_key not in daily_keys and len(daily_keys) < 14:
        daily_keys.add(d_key)
        keep.add(full)
    if w_key not in weekly_keys and len(weekly_keys) < 8:
        weekly_keys.add(w_key)
        keep.add(full)
    if m_key not in monthly_keys and len(monthly_keys) < 6:
        monthly_keys.add(m_key)
        keep.add(full)

removed = 0
for _, full in entries:
    if full not in keep:
        os.remove(full)
        removed += 1

print(f"kept={len(keep)} pruned={removed}")
PY
)"

SIZE_MB="$(python3 -c 'import os,sys; print(f"{os.path.getsize(sys.argv[1]) / (1024*1024):.1f}")' "$FINAL_FILE")"
log "PASS: ${FINAL_FILE} (${SIZE_MB} MiB, places=${PLACES_COUNT}, flyway=V${FLYWAY_VERSION}, ${PRUNED_SUMMARY})"
