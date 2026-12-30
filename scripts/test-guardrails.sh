#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PRIVACY_SCRIPT="$REPO_ROOT/scripts/check-privacy.sh"
BASH_BIN="/bin/bash"
if [[ ! -x "$BASH_BIN" ]]; then
  BASH_BIN="$(command -v bash)"
fi

TMP_REPO="$(mktemp -d)"
trap 'rm -rf "$TMP_REPO"' EXIT

git -C "$TMP_REPO" init -q
git -C "$TMP_REPO" config user.name "test"
git -C "$TMP_REPO" config user.email "test@example.com"

run_privacy_staged() {
  (cd "$TMP_REPO" && "$BASH_BIN" "$PRIVACY_SCRIPT" --staged) >/dev/null 2>&1
}

assert_pass() {
  local label="$1"
  if ! run_privacy_staged; then
    printf 'FAIL: expected pass for %s\n' "$label" >&2
    exit 1
  fi
}

assert_fail() {
  local label="$1"
  if run_privacy_staged; then
    printf 'FAIL: expected failure for %s\n' "$label" >&2
    exit 1
  fi
}

assert_pass "empty staged set under system bash (Bash 3.2 set -u safety)"

mkdir -p "$TMP_REPO/fixtures" "$TMP_REPO/data"
printf 'APP_PORT=8080\n' > "$TMP_REPO/.env.example"
printf '{"ok":true}\n' > "$TMP_REPO/fixtures/synthetic-sample.json"
git -C "$TMP_REPO" add .env.example fixtures/synthetic-sample.json
assert_pass "allowed .env.example and small synthetic fixture"
git -C "$TMP_REPO" commit -q -m "base"

git -C "$TMP_REPO" rm -q .env.example
assert_pass "deletion-only staged commit"
git -C "$TMP_REPO" reset -q --hard HEAD

for blocked in ".env" ".env.local" "secret.pem" "Takeout.zip" "Timeline.json" "Zapisane miejsca.csv" "Opinie.json" "data/export.csv" "backend/src/test/resources/Timeline.json" "backend/src/main/resources/Takeout.csv"; do
  mkdir -p "$(dirname "$TMP_REPO/$blocked")"
  printf 'blocked\n' > "$TMP_REPO/$blocked"
  git -C "$TMP_REPO" add -f "$blocked"
  assert_fail "blocked path $blocked"
  git -C "$TMP_REPO" reset -q -- "$blocked"
  rm -f "$TMP_REPO/$blocked"
done

for allowed_src in "backend/src/main/java/com/meanderatlas/ingestion/domain/TakeoutCsvParser.java" "backend/src/main/java/com/meanderatlas/ingestion/domain/TimelineParser.java" "frontend/src/features/ingestion/TimelineView.tsx"; do
  mkdir -p "$(dirname "$TMP_REPO/$allowed_src")"
  printf 'package test;\n' > "$TMP_REPO/$allowed_src"
  git -C "$TMP_REPO" add -f "$allowed_src"
  assert_pass "allowed source path $allowed_src"
  git -C "$TMP_REPO" reset -q -- "$allowed_src"
  rm -f "$TMP_REPO/$allowed_src"
done

dd if=/dev/zero of="$TMP_REPO/fixtures/synthetic-too-big.json" bs=1024 count=60 status=none
git -C "$TMP_REPO" add -f fixtures/synthetic-too-big.json
assert_fail "synthetic fixture over 50 KB"
git -C "$TMP_REPO" reset -q -- fixtures/synthetic-too-big.json
rm -f "$TMP_REPO/fixtures/synthetic-too-big.json"

dd if=/dev/zero of="$TMP_REPO/blob.bin" bs=1024 count=520 status=none
git -C "$TMP_REPO" add -f blob.bin
printf 'tiny\n' > "$TMP_REPO/blob.bin"
assert_fail "staged blob over 500 KB even if working tree was shrunk"
git -C "$TMP_REPO" reset -q -- blob.bin
rm -f "$TMP_REPO/blob.bin"

dd if=/dev/zero of="$TMP_REPO/export blob.bin" bs=1024 count=520 status=none
git -C "$TMP_REPO" add -f "export blob.bin"
printf 'tiny\n' > "$TMP_REPO/export blob.bin"
assert_fail "staged blob with spaces in name over 500 KB even if working tree was shrunk"
git -C "$TMP_REPO" reset -q -- "export blob.bin"
rm -f "$TMP_REPO/export blob.bin"

dd if=/dev/zero of="$TMP_REPO/.env.example copy.bin" bs=1024 count=520 status=none
git -C "$TMP_REPO" add -f ".env.example copy.bin"
assert_fail "staged blob over 500 KB whose space-delimited prefix matches a tracked file"
git -C "$TMP_REPO" reset -q -- ".env.example copy.bin"
rm -f "$TMP_REPO/.env.example copy.bin"

cp "$REPO_ROOT/.gitignore" "$TMP_REPO/.gitignore"
git -C "$TMP_REPO" config core.ignorecase true
for unignored_src in \
  "backend/src/main/java/com/meanderatlas/ingestion/domain/takeout/CsvRecordReader.java" \
  "backend/src/main/java/com/meanderatlas/ingestion/domain/takeout/package-info.java" \
  "backend/src/main/java/com/meanderatlas/ingestion/domain/timeline/package-info.java" \
  "frontend/src/features/timeline/TimelinePanel.tsx"; do
  if git -C "$TMP_REPO" check-ignore -q "$unignored_src"; then
    printf 'FAIL: .gitignore must not ignore source file %s\n' "$unignored_src" >&2
    exit 1
  fi
done
for ignored_data in \
  "backend/src/test/resources/Timeline.json" \
  "backend/src/main/resources/Takeout.csv" \
  "Takeout.zip" \
  "Timeline.json"; do
  if ! git -C "$TMP_REPO" check-ignore -q "$ignored_data"; then
    printf 'FAIL: .gitignore must ignore export/data file %s\n' "$ignored_data" >&2
    exit 1
  fi
done

BOUNDARY_SCRIPT="$REPO_ROOT/scripts/download-boundaries.sh"
"$BASH_BIN" -n "$BOUNDARY_SCRIPT"
if grep -Fq '/master/' "$BOUNDARY_SCRIPT"; then
  printf 'FAIL: download-boundaries.sh must pin a Natural Earth release tag/SHA instead of /master/\n' >&2
  exit 1
fi
if ! grep -Fq 'chmod 0644 "$CURRENT_TMP_FILE"' "$BOUNDARY_SCRIPT"; then
  printf 'FAIL: download-boundaries.sh must chmod 0644 downloaded files before mv\n' >&2
  exit 1
fi
if ! grep -Fq -- '-s "$CURRENT_TMP_FILE"' "$BOUNDARY_SCRIPT"; then
  printf 'FAIL: download-boundaries.sh must verify non-empty downloaded temp file (-s) before mv\n' >&2
  exit 1
fi

FLYWAY_SCRIPT="$REPO_ROOT/scripts/check-flyway-immutability.sh"
DEV_UP_SCRIPT="$REPO_ROOT/scripts/dev-up.sh"
"$BASH_BIN" -n "$FLYWAY_SCRIPT"
"$BASH_BIN" -n "$DEV_UP_SCRIPT"

FLYWAY_REPO="$(mktemp -d)"
trap 'rm -rf "$TMP_REPO" "$FLYWAY_REPO"' EXIT
git -C "$FLYWAY_REPO" init -q -b master
git -C "$FLYWAY_REPO" config user.name "test"
git -C "$FLYWAY_REPO" config user.email "test@example.com"
mkdir -p "$FLYWAY_REPO/backend/src/main/resources/db/migration"
printf 'SELECT 1;\n' > "$FLYWAY_REPO/backend/src/main/resources/db/migration/V1__init.sql"
git -C "$FLYWAY_REPO" add .
git -C "$FLYWAY_REPO" commit -q -m "base"
git -C "$FLYWAY_REPO" checkout -q -b feat

run_flyway_check() {
  (cd "$FLYWAY_REPO" && FLYWAY_BASE_REF=master "$BASH_BIN" "$FLYWAY_SCRIPT") >/dev/null 2>&1
}

printf 'SELECT 2;\n' > "$FLYWAY_REPO/backend/src/main/resources/db/migration/V2__new.sql"
git -C "$FLYWAY_REPO" add .
git -C "$FLYWAY_REPO" commit -q -m "add V2"
if ! run_flyway_check; then
  printf 'FAIL: adding a new V2 migration should pass\n' >&2
  exit 1
fi

printf 'SELECT 22;\n' > "$FLYWAY_REPO/backend/src/main/resources/db/migration/V2__new.sql"
if ! run_flyway_check; then
  printf 'FAIL: editing an unmerged branch migration should pass\n' >&2
  exit 1
fi

printf 'SELECT 99;\n' > "$FLYWAY_REPO/backend/src/main/resources/db/migration/V1__init.sql"
if run_flyway_check; then
  printf 'FAIL: modifying a merged migration on master must fail\n' >&2
  exit 1
fi
git -C "$FLYWAY_REPO" checkout -q -- backend/src/main/resources/db/migration/V1__init.sql

rm -f "$FLYWAY_REPO/backend/src/main/resources/db/migration/V1__init.sql"
if run_flyway_check; then
  printf 'FAIL: deleting a merged migration on master must fail\n' >&2
  exit 1
fi
git -C "$FLYWAY_REPO" checkout -q -- backend/src/main/resources/db/migration/V1__init.sql

printf 'SELECT 3;\n' > "$FLYWAY_REPO/backend/src/main/resources/db/migration/V2__duplicate.sql"
if run_flyway_check; then
  printf 'FAIL: duplicate Flyway version prefix must fail\n' >&2
  exit 1
fi
rm -f "$FLYWAY_REPO/backend/src/main/resources/db/migration/V2__duplicate.sql"

PATHS_SCRIPT="$REPO_ROOT/scripts/check-paths.sh"
"$BASH_BIN" -n "$PATHS_SCRIPT"
PATHS_REPO="$(mktemp -d)"
trap 'rm -rf "$TMP_REPO" "$FLYWAY_REPO" "$PATHS_REPO"' EXIT

run_paths_check() {
  (cd "$PATHS_REPO" && "$BASH_BIN" "$PATHS_SCRIPT") >/dev/null 2>&1
}

mkdir -p "$PATHS_REPO/backend/src/main/resources"
printf 'volumes:\n  - "${HOME}/data:/data:ro"\n' > "$PATHS_REPO/compose.yml"
printf 'app:\n  dir: ${user.home}/data\n' > "$PATHS_REPO/backend/src/main/resources/application.yml"
if ! run_paths_check; then
  printf 'FAIL: ${HOME} and ${user.home} paths should pass check-paths.sh\n' >&2
  exit 1
fi

printf 'volumes:\n  - "~/data:/data:ro"\n' > "$PATHS_REPO/compose.yml"
if run_paths_check; then
  printf 'FAIL: unexpanded ~/ in compose.yml must fail check-paths.sh\n' >&2
  exit 1
fi
printf 'volumes:\n  - "${HOME}/data:/data:ro"\n' > "$PATHS_REPO/compose.yml"

printf 'app:\n  dir: ~/data\n' > "$PATHS_REPO/backend/src/main/resources/application.yml"
if run_paths_check; then
  printf 'FAIL: unexpanded ~/ in application.yml must fail check-paths.sh\n' >&2
  exit 1
fi

DOCS_REPO="$(mktemp -d)"
trap 'rm -rf "$TMP_REPO" "$FLYWAY_REPO" "$PATHS_REPO" "$DOCS_REPO"' EXIT
mkdir -p "$DOCS_REPO/scripts" "$DOCS_REPO/docs"
cp "$REPO_ROOT/scripts/check-docs-budget.sh" "$DOCS_REPO/scripts/check-docs-budget.sh"

run_docs_check() {
  (cd "$DOCS_REPO" && "$BASH_BIN" "$DOCS_REPO/scripts/check-docs-budget.sh") >/dev/null 2>&1
}

write_doc_lines() {
  local path="$1"
  local count="$2"
  for ((line = 1; line <= count; line++)); do
    printf 'line %d\n' "$line"
  done > "$path"
}

write_doc_lines "$DOCS_REPO/AGENTS.md" 1
write_doc_lines "$DOCS_REPO/CONTEXT.md" 90
write_doc_lines "$DOCS_REPO/docs/guardrails-index.md" 70
if ! run_docs_check; then
  printf 'FAIL: document budgets must allow 90-line CONTEXT.md and 70-line guardrails index\n' >&2
  exit 1
fi

write_doc_lines "$DOCS_REPO/CONTEXT.md" 91
if run_docs_check; then
  printf 'FAIL: document budgets must reject 91-line CONTEXT.md\n' >&2
  exit 1
fi
write_doc_lines "$DOCS_REPO/CONTEXT.md" 90

write_doc_lines "$DOCS_REPO/docs/guardrails-index.md" 71
if run_docs_check; then
  printf 'FAIL: document budgets must reject 71-line guardrails index\n' >&2
  exit 1
fi
write_doc_lines "$DOCS_REPO/docs/guardrails-index.md" 70

mkdir -p "$DOCS_REPO/docs/adr"
write_doc_lines "$DOCS_REPO/docs/adr/0001-test.md" 45
if ! run_docs_check; then
  printf 'FAIL: document budgets must allow 45-line ADR\n' >&2
  exit 1
fi

write_doc_lines "$DOCS_REPO/docs/adr/0001-test.md" 46
if run_docs_check; then
  printf 'FAIL: document budgets must reject 46-line ADR\n' >&2
  exit 1
fi

DOCS_LINKS_SCRIPT="$REPO_ROOT/scripts/check-docs-links.sh"
"$BASH_BIN" -n "$DOCS_LINKS_SCRIPT"
DOCS_LINKS_REPO="$(mktemp -d)"
trap 'rm -rf "$TMP_REPO" "$FLYWAY_REPO" "$PATHS_REPO" "$DOCS_REPO" "$DOCS_LINKS_REPO"' EXIT
mkdir -p "$DOCS_LINKS_REPO/scripts" "$DOCS_LINKS_REPO/docs" "$DOCS_LINKS_REPO/frontend"
cp "$DOCS_LINKS_SCRIPT" "$DOCS_LINKS_REPO/scripts/check-docs-links.sh"
printf '{"scripts":{"lint":"biome check ."}}\n' > "$DOCS_LINKS_REPO/frontend/package.json"
printf 'existing\n' > "$DOCS_LINKS_REPO/docs/existing.md"

run_docs_links_check() {
  (cd "$DOCS_LINKS_REPO" && "$BASH_BIN" "$DOCS_LINKS_REPO/scripts/check-docs-links.sh") >/dev/null 2>&1
}

printf 'See `docs/existing.md` and `pnpm --dir frontend run lint`\n' > "$DOCS_LINKS_REPO/AGENTS.md"
printf 'See `docs/existing.md`\n' > "$DOCS_LINKS_REPO/CONTEXT.md"
printf 'See `docs/existing.md`\n' > "$DOCS_LINKS_REPO/docs/guardrails-index.md"
if ! run_docs_links_check; then
  printf 'FAIL: check-docs-links.sh must pass when all referenced paths and pnpm scripts exist\n' >&2
  exit 1
fi

printf 'See `docs/missing.md` and `pnpm --dir frontend run lint`\n' > "$DOCS_LINKS_REPO/AGENTS.md"
if run_docs_links_check; then
  printf 'FAIL: check-docs-links.sh must fail on missing referenced path\n' >&2
  exit 1
fi
printf 'See `docs/existing.md` and `pnpm --dir frontend run lint`\n' > "$DOCS_LINKS_REPO/AGENTS.md"

printf 'See `pnpm --dir frontend run missing:script`\n' > "$DOCS_LINKS_REPO/docs/guardrails-index.md"
if run_docs_links_check; then
  printf 'FAIL: check-docs-links.sh must fail on missing frontend package.json script\n' >&2
  exit 1
fi
printf 'See `docs/existing.md`\n' > "$DOCS_LINKS_REPO/docs/guardrails-index.md"

mkdir -p "$DOCS_LINKS_REPO/.agents/skills/example"
printf 'See `docs/existing.md` and `pnpm --dir frontend run lint`\n' > "$DOCS_LINKS_REPO/.agents/skills/example/SKILL.md"
if ! run_docs_links_check; then
  printf 'FAIL: check-docs-links.sh must scan .agents/skills/*/SKILL.md and accept valid references\n' >&2
  exit 1
fi

printf 'See `docs/missing.md`\n' > "$DOCS_LINKS_REPO/.agents/skills/example/SKILL.md"
if run_docs_links_check; then
  printf 'FAIL: check-docs-links.sh must fail on missing path referenced by a skill\n' >&2
  exit 1
fi

printf 'See `pnpm --dir frontend run missing:script`\n' > "$DOCS_LINKS_REPO/.agents/skills/example/SKILL.md"
if run_docs_links_check; then
  printf 'FAIL: check-docs-links.sh must fail on missing frontend package.json script referenced by a skill\n' >&2
  exit 1
fi

HOOK_ROOT="$(mktemp -d)"
HOOK_REPO="$HOOK_ROOT/repo"
trap 'git -C "$REPO_ROOT" worktree remove --force "$HOOK_REPO" >/dev/null 2>&1 || true; rm -rf "$TMP_REPO" "$FLYWAY_REPO" "$PATHS_REPO" "$DOCS_REPO" "$DOCS_LINKS_REPO" "$HOOK_ROOT"' EXIT
git -C "$REPO_ROOT" worktree add --detach -q "$HOOK_REPO" HEAD
cp -R "$REPO_ROOT/scripts/." "$HOOK_REPO/scripts/"
cp -R "$REPO_ROOT/.githooks/." "$HOOK_REPO/.githooks/"
cp -R "$REPO_ROOT/frontend/scripts/." "$HOOK_REPO/frontend/scripts/"
if [[ ! -e "$HOOK_REPO/frontend/node_modules" && -d "$REPO_ROOT/frontend/node_modules" ]]; then
  ln -s "$REPO_ROOT/frontend/node_modules" "$HOOK_REPO/frontend/node_modules"
fi
NODE_MODULES_LINK_BEFORE="$(readlink "$REPO_ROOT/frontend/node_modules/jscpd" 2>/dev/null || true)"

run_pre_commit_hook() {
  (cd "$HOOK_REPO" && "$BASH_BIN" .githooks/pre-commit) >/dev/null 2>&1
}

if ! command -v shellcheck >/dev/null 2>&1; then
  printf 'FAIL: shellcheck is required in PATH to test the pre-commit hook\n' >&2
  exit 1
fi

printf '#!/usr/bin/env bash\nset -euo pipefail\nprintf "%%s\\n" $(pwd)\n' > "$HOOK_REPO/scripts/hook-unquoted.sh"
if shellcheck -S warning "$HOOK_REPO/scripts/hook-unquoted.sh" >/dev/null 2>&1; then
  printf 'FAIL: shellcheck must reject an unquoted expansion (SC2046)\n' >&2
  exit 1
fi
git -C "$HOOK_REPO" add scripts/hook-unquoted.sh
if run_pre_commit_hook; then
  printf 'FAIL: pre-commit hook must fail on a staged shell script with an unquoted expansion\n' >&2
  exit 1
fi
git -C "$HOOK_REPO" reset -q -- scripts/hook-unquoted.sh
rm -f "$HOOK_REPO/scripts/hook-unquoted.sh"

printf 'export const stagedOnly = 1;\n' > "$HOOK_REPO/frontend/src/hook-drift.ts"
git -C "$HOOK_REPO" add frontend/src/hook-drift.ts
printf 'export const stagedOnly = 1;\nexport const unstagedEdit = 2;\n' > "$HOOK_REPO/frontend/src/hook-drift.ts"
if run_pre_commit_hook; then
  printf 'FAIL: pre-commit hook must refuse staged files that have unstaged edits\n' >&2
  exit 1
fi
git -C "$HOOK_REPO" reset -q -- frontend/src/hook-drift.ts
rm -f "$HOOK_REPO/frontend/src/hook-drift.ts"

printf 'export const stagedThenDeleted = 1;\n' > "$HOOK_REPO/frontend/src/hook-deleted.ts"
git -C "$HOOK_REPO" add frontend/src/hook-deleted.ts
rm -f "$HOOK_REPO/frontend/src/hook-deleted.ts"
if run_pre_commit_hook; then
  printf 'FAIL: pre-commit hook must refuse a staged file that is missing from the working tree\n' >&2
  exit 1
fi
git -C "$HOOK_REPO" reset -q -- frontend/src/hook-deleted.ts

if [[ ! -x "$REPO_ROOT/frontend/node_modules/.bin/biome" ]]; then
  printf 'SKIP: frontend dependencies missing; staged .ts hook cases need pnpm --dir frontend install\n' >&2
else
  printf 'export const cleanStaged = 1;\n' > "$HOOK_REPO/frontend/src/hook-clean.ts"
  git -C "$HOOK_REPO" add frontend/src/hook-clean.ts
  if ! run_pre_commit_hook; then
    printf 'FAIL: pre-commit hook must pass for a staged comment-free .ts file\n' >&2
    exit 1
  fi
  git -C "$HOOK_REPO" reset -q -- frontend/src/hook-clean.ts
  rm -f "$HOOK_REPO/frontend/src/hook-clean.ts"

  printf '// forbidden comment\nexport const commentedStaged = 1;\n' > "$HOOK_REPO/frontend/src/hook-commented.ts"
  git -C "$HOOK_REPO" add frontend/src/hook-commented.ts
  if run_pre_commit_hook; then
    printf 'FAIL: pre-commit hook must fail when a staged .ts file contains a // comment\n' >&2
    exit 1
  fi
  git -C "$HOOK_REPO" reset -q -- frontend/src/hook-commented.ts
  rm -f "$HOOK_REPO/frontend/src/hook-commented.ts"
fi

NODE_MODULES_LINK_AFTER="$(readlink "$REPO_ROOT/frontend/node_modules/jscpd" 2>/dev/null || true)"
if [[ "$NODE_MODULES_LINK_BEFORE" != "$NODE_MODULES_LINK_AFTER" ]]; then
  printf 'FAIL: the pre-commit hook must not rewrite frontend/node_modules links\n' >&2
  exit 1
fi
