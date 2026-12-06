#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

source "$REPO_ROOT/scripts/lib/env.sh"
resolve_docker_host

PROJECT="${COMPOSE_PROJECT_NAME:-meander-atlas-mvp}"
POSTGRES_CONTAINER="${PROJECT}-postgres-1"
DB_USER="${POSTGRES_USER:-meander}"
DB_NAME="${POSTGRES_DB:-meander_atlas}"
MIGRATIONS_DIR="$REPO_ROOT/backend/src/main/resources/db/migration"

if docker ps --format '{{.Names}}' | grep -Fxq "$POSTGRES_CONTAINER"; then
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

docker compose -p "$PROJECT" --profile app up -d --build --remove-orphans
