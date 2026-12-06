#!/usr/bin/env bash
set -euo pipefail

TARGETS=()
for candidate in compose.yml .env.example backend/src/main/resources/application*.yml; do
  if [[ -f "$candidate" ]]; then
    TARGETS+=("$candidate")
  fi
done

if [[ "${#TARGETS[@]}" -eq 0 ]]; then
  exit 0
fi

VIOLATIONS=""
for file in "${TARGETS[@]}"; do
  matches="$(grep -nE '(^|[[:space:]:"'\''=-])~/' "$file" || true)"
  if [[ -n "$matches" ]]; then
    VIOLATIONS+="${file}:"$'\n'"${matches}"$'\n'
  fi
done

if [[ -n "$VIOLATIONS" ]]; then
  printf 'FAIL: unexpanded ~/ paths are forbidden (use ${HOME} or ${user.home}):\n%s' "$VIOLATIONS" >&2
  exit 1
fi
