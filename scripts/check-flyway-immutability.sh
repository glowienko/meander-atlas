#!/usr/bin/env bash
set -euo pipefail

MIGRATIONS_DIR="backend/src/main/resources/db/migration"
if [[ ! -d "$MIGRATIONS_DIR" ]]; then
  exit 0
fi

dupes="$(
  find "$MIGRATIONS_DIR" -maxdepth 1 -type f -name 'V*__*.sql' -exec basename {} \; \
    | sed -E 's/^V([0-9]+)__.*/\1/' \
    | LC_ALL=C sort \
    | uniq -d
)"
if [[ -n "$dupes" ]]; then
  printf 'FAIL: duplicate Flyway migration version(s) in %s:\n%s\n' "$MIGRATIONS_DIR" "$dupes" >&2
  exit 1
fi

BASE_REF="${FLYWAY_BASE_REF:-}"
if [[ -z "$BASE_REF" ]]; then
  if git rev-parse --verify --quiet origin/master >/dev/null 2>&1; then
    BASE_REF="origin/master"
  elif git rev-parse --verify --quiet master >/dev/null 2>&1; then
    BASE_REF="master"
  else
    exit 0
  fi
fi

MERGE_BASE="$(git merge-base "$BASE_REF" HEAD 2>/dev/null || true)"
if [[ -z "$MERGE_BASE" ]]; then
  exit 0
fi

violations="$(
  git diff --name-status --diff-filter=MDR "$MERGE_BASE" -- "$MIGRATIONS_DIR"
)"
if [[ -n "$violations" ]]; then
  printf 'FAIL: merged Flyway migrations are immutable (compare vs %s); add a new V<next>__*.sql instead:\n%s\n' "$BASE_REF" "$violations" >&2
  exit 1
fi
