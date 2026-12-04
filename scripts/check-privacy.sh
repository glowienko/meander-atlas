#!/usr/bin/env bash
set -euo pipefail

MODE="all"
if [[ "${1:-}" == "--staged" ]]; then
  MODE="staged"
fi

REPO_ROOT="$(git rev-parse --show-toplevel)"
cd "$REPO_ROOT"

python3 - "$MODE" <<'PY'
import os
import subprocess
import sys

mode = sys.argv[1]
if mode == "staged":
    cmd = ["git", "diff", "--cached", "--name-only", "-z", "--diff-filter=ACMR"]
else:
    cmd = ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard"]

raw = subprocess.check_output(cmd)
files = [entry.decode("utf-8", "surrogateescape") for entry in raw.split(b"\0") if entry]

max_default = 512000
max_synthetic = 51200
blocked_exts = (".pem", ".key", ".sql.gz", ".dump", ".kml", ".kmz", ".gpx")
blocked_substrings = ("takeout", "timeline", "zapisane", "opinie")

violations = []
size_candidates = []

for f in files:
    base = os.path.basename(f)
    lower = f.lower()
    lower_base = base.lower()

    if base == ".env" or (base.startswith(".env.") and base != ".env.example"):
        violations.append(f"blocked env file: {f}")
        continue

    if (
        lower_base == "token.json"
        or (lower_base.startswith("credentials") and lower_base.endswith(".json"))
        or lower_base.endswith(blocked_exts)
    ):
        violations.append(f"blocked sensitive/export file: {f}")
        continue

    if f.startswith(("data/", "pgdata/", "artifacts/")):
        violations.append(f"blocked runtime directory file: {f}")
        continue

    is_synthetic = f.startswith("fixtures/synthetic-")
    is_source = (f.startswith("backend/src/") and f.endswith(".java")) or (
        f.startswith("frontend/src/") and f.endswith((".ts", ".tsx"))
    )

    if not is_synthetic and not is_source:
        if lower_base.endswith(".zip") or any(tok in lower for tok in blocked_substrings):
            violations.append(f"blocked archive or personal export path: {f}")
            continue

    if mode == "staged" or os.path.isfile(f):
        size_candidates.append((f, is_synthetic))

if size_candidates:
    sizes = {}
    if mode == "staged":
        stage_raw = subprocess.check_output(["git", "ls-files", "--stage", "-z"])
        staged_oids = {}
        for entry in stage_raw.split(b"\0"):
            if not entry or b"\t" not in entry:
                continue
            meta, path_bytes = entry.split(b"\t", 1)
            parts = meta.decode("utf-8", "replace").split()
            if len(parts) >= 2:
                staged_oids[path_bytes.decode("utf-8", "surrogateescape")] = parts[1]

        oid_lookup = []
        for f, _ in size_candidates:
            oid = staged_oids.get(f)
            if oid:
                oid_lookup.append((f, oid))
            elif os.path.isfile(f):
                sizes[f] = os.path.getsize(f)
            else:
                sizes[f] = 0

        if oid_lookup:
            batch_input = "".join(f"{oid}\n" for _, oid in oid_lookup).encode("ascii")
            out = subprocess.check_output(
                ["git", "cat-file", "--batch-check=%(objectsize)"],
                input=batch_input,
            ).decode("utf-8", "replace").splitlines()
            for (f, _), line in zip(oid_lookup, out):
                if line.isdigit():
                    sizes[f] = int(line)
                elif os.path.isfile(f):
                    sizes[f] = os.path.getsize(f)
                else:
                    sizes[f] = 0
    else:
        for f, _ in size_candidates:
            try:
                sizes[f] = os.path.getsize(f)
            except OSError:
                sizes[f] = 0

    for f, is_synthetic in size_candidates:
        size_bytes = sizes.get(f, 0)
        if is_synthetic and size_bytes > max_synthetic:
            violations.append(f"synthetic fixture exceeds 50 KB ({size_bytes} bytes): {f}")
        elif not f.startswith(("fixtures/", "frontend/public/")) and size_bytes > max_default:
            violations.append(
                f"file exceeds 500 KB outside fixtures/ and frontend/public/ ({size_bytes} bytes): {f}"
            )

if violations:
    sys.stderr.write("Privacy guardrail violations detected:\n")
    for v in violations:
        sys.stderr.write(f"  - {v}\n")
    sys.exit(1)
PY
