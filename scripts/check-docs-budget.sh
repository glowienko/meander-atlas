#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

VIOLATIONS=()

check_file_budget() {
  local file="$1"
  local max_lines="$2"
  if [[ -f "$file" ]]; then
    local lines
    lines="$(wc -l < "$file" | tr -d '[:space:]')"
    if [[ "$lines" -gt "$max_lines" ]]; then
      VIOLATIONS+=("$file exceeds $max_lines lines ($lines lines)")
    fi
  fi
}

check_file_budget AGENTS.md 120
check_file_budget CONTEXT.md 90
check_file_budget docs/guardrails-index.md 70

if [[ -d docs/adr ]]; then
  while IFS= read -r adr; do
    [[ -z "$adr" ]] && continue
    adr_lines="$(wc -l < "$adr" | tr -d '[:space:]')"
    if [[ "$adr_lines" -gt 15 ]]; then
      VIOLATIONS+=("$adr exceeds 15 lines ($adr_lines lines)")
    fi
  done < <(find docs/adr -maxdepth 1 -type f -name '*.md' | LC_ALL=C sort)
fi

if [[ "${#VIOLATIONS[@]}" -gt 0 ]]; then
  printf 'Doc budget violations detected:\n' >&2
  for v in "${VIOLATIONS[@]}"; do
    printf '  - %s\n' "$v" >&2
  done
  exit 1
fi
