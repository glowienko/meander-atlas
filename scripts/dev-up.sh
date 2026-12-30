#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

source "$REPO_ROOT/scripts/lib/env.sh"
load_dotenv "$REPO_ROOT/.env"
resolve_docker_host

HOOKS_PATH="$(git config --get core.hooksPath || true)"
HOOKS_PATH="${HOOKS_PATH%/}"
if [[ -n "$HOOKS_PATH" && "$HOOKS_PATH" != /* ]]; then
  HOOKS_PATH="$REPO_ROOT/$HOOKS_PATH"
fi
if [[ "$HOOKS_PATH" != "$REPO_ROOT/.githooks" ]]; then
  printf '[dev-up] WARNING: git core.hooksPath is "%s" (expected .githooks); run ./scripts/install-hooks.sh to enable the pre-commit guardrails\n' "${HOOKS_PATH:-unset}" >&2
fi

PROJECT="${COMPOSE_PROJECT_NAME:-meander-atlas-mvp}"
POSTGRES_CONTAINER="${PROJECT}-postgres-1"
DB_USER="${POSTGRES_USER:-meander}"
DB_NAME="${POSTGRES_DB:-meander_atlas}"
BACKUPS_DIR="${APP_BACKUPS_DIR:-${HOME}/meander-atlas-data/backups}"
MIGRATIONS_DIR="$REPO_ROOT/backend/src/main/resources/db/migration"
PG_VOLUME="${PROJECT}_meander_atlas_pgdata"

if docker ps --format '{{.Names}}' | grep -Fxq "$POSTGRES_CONTAINER"; then
  PLACES_COUNT="$(docker exec "$POSTGRES_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -tAc \
    "SELECT CASE WHEN to_regclass('public.places') IS NULL THEN 0 ELSE (SELECT count(*) FROM places) END;" \
    2>/dev/null | tr -d '[:space:]')"
  PLACES_COUNT="${PLACES_COUNT:-0}"

  if [[ "$PLACES_COUNT" -gt 0 ]]; then
    DB_MAX_VER="$(docker exec "$POSTGRES_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -tAc \
      "SELECT CASE WHEN to_regclass('public.flyway_schema_history') IS NULL THEN 0 ELSE COALESCE((SELECT max(version::int) FROM flyway_schema_history WHERE success AND version ~ '^[0-9]+$'), 0) END;" \
      2>/dev/null | tr -d '[:space:]')"
    DB_MAX_VER="${DB_MAX_VER:-0}"
    LOCAL_MAX_VER="$(python3 - "$MIGRATIONS_DIR" <<'PY'
import glob, os, re, sys
vers = [0]
for path in glob.glob(os.path.join(sys.argv[1], "V*__*.sql")):
    m = re.match(r"^V(\d+)__", os.path.basename(path))
    if m:
        vers.append(int(m.group(1)))
print(max(vers))
PY
)"
    if [[ "$LOCAL_MAX_VER" -gt "$DB_MAX_VER" ]]; then
      printf '[dev-up] pending Flyway migrations detected (V%s -> V%s); taking pre-migration backup...\n' "$DB_MAX_VER" "$LOCAL_MAX_VER"
      "$REPO_ROOT/scripts/backup-db.sh" --tag pre-migration
    else
      "$REPO_ROOT/scripts/backup-db.sh" --if-stale 24 --quiet || true
    fi
  fi

  python3 - "$MIGRATIONS_DIR" "$POSTGRES_CONTAINER" "$DB_USER" "$DB_NAME" <<'PY'
import glob, os, re, struct, subprocess, sys, zlib

migrations_dir, container, db_user, db_name = sys.argv[1:5]

def flyway_crc32(path: str) -> int:
    crc = 0
    with open(path, "r", encoding="utf-8-sig") as f:
        for line in f:
            crc = zlib.crc32(line.rstrip("\r\n").encode("utf-8"), crc)
    return struct.unpack("i", struct.pack("I", crc & 0xFFFFFFFF))[0]

local_checksums = {}
for path in sorted(glob.glob(os.path.join(migrations_dir, "V*__*.sql"))):
    m = re.match(r"^V(\d+)__", os.path.basename(path))
    if m:
        local_checksums[m.group(1)] = flyway_crc32(path)

out = subprocess.run(
    [
        "docker", "exec", container, "psql", "-U", db_user, "-d", db_name,
        "-tAc", "SELECT version || ':' || COALESCE(checksum::text, '') FROM flyway_schema_history WHERE version IS NOT NULL;",
    ],
    capture_output=True, text=True,
)
if out.returncode != 0:
    sys.exit(0)

updates = []
for row in out.stdout.splitlines():
    if ":" not in row:
        continue
    ver, current = row.split(":", 1)
    expected = local_checksums.get(ver)
    if expected is not None and str(expected) != current:
        updates.append((ver, expected))

for ver, expected in updates:
    print(f"[dev-up] repairing local Flyway checksum for V{ver} -> {expected}")
    subprocess.run(
        [
            "docker", "exec", container, "psql", "-U", db_user, "-d", db_name,
            "-c", f"UPDATE flyway_schema_history SET checksum = {expected} WHERE version = '{ver}';",
        ],
        check=True, stdout=subprocess.DEVNULL,
    )
PY
fi

docker volume create "$PG_VOLUME" >/dev/null
docker compose -p "$PROJECT" -f compose.yml -f compose.personal.yml --profile app up -d --build --remove-orphans

if [[ -d "$BACKUPS_DIR" ]]; then
  LATEST_BACKUP="$(find "$BACKUPS_DIR" -maxdepth 1 -type f -name 'meander_atlas_*.dump' -size +0c -print0 \
    | xargs -0 ls -t 2>/dev/null | head -n 1 || true)"
  if [[ -n "$LATEST_BACKUP" ]]; then
    for _ in $(seq 1 15); do
      if docker exec "$POSTGRES_CONTAINER" pg_isready -h 127.0.0.1 -U "$DB_USER" -d "$DB_NAME" >/dev/null 2>&1; then
        break
      fi
      sleep 1
    done
    POST_PLACES="$(docker exec "$POSTGRES_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -tAc \
      "SELECT CASE WHEN to_regclass('public.places') IS NULL THEN 0 ELSE (SELECT count(*) FROM places) END;" \
      2>/dev/null | tr -d '[:space:]')"
    if [[ "${POST_PLACES:-0}" -eq 0 ]]; then
      printf '\n[dev-up] WARNING: %s has 0 places, but a backup exists:\n' "$DB_NAME" >&2
      printf '[dev-up]   %s\n' "$LATEST_BACKUP" >&2
      printf '[dev-up] To restore your data, run: ./scripts/restore-db.sh --latest\n\n' >&2
    fi
  fi
fi
