#!/usr/bin/env bash
set -euo pipefail

FAST=false
BACKEND_ONLY=false
FRONTEND_ONLY=false
SKIP_E2E=false
DOCKER_SMOKE=false
for arg in "$@"; do
  case "$arg" in
    --fast) FAST=true ;;
    --backend-only) BACKEND_ONLY=true ;;
    --frontend-only) FRONTEND_ONLY=true ;;
    --skip-e2e) SKIP_E2E=true ;;
    --docker) DOCKER_SMOKE=true ;;
    *)
      printf 'Usage: %s [--fast] [--backend-only] [--frontend-only] [--skip-e2e] [--docker]\n' "$0" >&2
      exit 2
      ;;
  esac
done

if [[ "$FAST" == true && ( "$BACKEND_ONLY" == true || "$FRONTEND_ONLY" == true || "$DOCKER_SMOKE" == true ) ]]; then
  printf 'FAIL: --fast cannot be combined with --backend-only, --frontend-only or --docker\n' >&2
  exit 2
fi
if [[ "$FRONTEND_ONLY" == true && ( "$BACKEND_ONLY" == true || "$DOCKER_SMOKE" == true ) ]]; then
  printf 'FAIL: --frontend-only cannot be combined with --backend-only or --docker\n' >&2
  exit 2
fi

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

source "$REPO_ROOT/scripts/lib/env.sh"
if [[ "$FRONTEND_ONLY" != true ]]; then
  resolve_docker_host
fi
if [[ -f frontend/package.json && "$BACKEND_ONLY" != true ]]; then
  resolve_node26
fi

GIT_DIR_RAW="$(git rev-parse --git-dir 2>/dev/null || printf '%s/.git' "$REPO_ROOT")"
GIT_DIR_ABS="$(cd "$GIT_DIR_RAW" && pwd)"
LOCK_DIR="$GIT_DIR_ABS/meander-verify.lock"
LOCK_ACQUIRED=false
CHILD_PIDS=()
TMP_DIR="$(mktemp -d)"

cleanup() {
  if [[ "${#CHILD_PIDS[@]}" -gt 0 ]]; then
    local cpid
    for cpid in "${CHILD_PIDS[@]}"; do
      if [[ -n "$cpid" ]] && kill -0 "$cpid" 2>/dev/null; then
        kill "$cpid" 2>/dev/null || true
        wait "$cpid" 2>/dev/null || true
      fi
    done
  fi
  rm -rf "$TMP_DIR"
  if [[ "$LOCK_ACQUIRED" == true ]]; then
    rm -rf "$LOCK_DIR"
  fi
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

acquire_lock() {
  if mkdir "$LOCK_DIR" 2>/dev/null; then
    printf '%s\n' "$$" > "$LOCK_DIR/pid"
    LOCK_ACQUIRED=true
    return
  fi
  local holder=""
  if [[ ! -f "$LOCK_DIR/pid" ]]; then
    sleep 0.1
  fi
  if [[ -f "$LOCK_DIR/pid" ]]; then
    holder="$(cat "$LOCK_DIR/pid" 2>/dev/null || true)"
  fi
  if [[ -z "$holder" ]] || ! kill -0 "$holder" 2>/dev/null; then
    rm -rf "$LOCK_DIR"
    if mkdir "$LOCK_DIR" 2>/dev/null; then
      printf '%s\n' "$$" > "$LOCK_DIR/pid"
      LOCK_ACQUIRED=true
      return
    fi
  fi
  printf 'FAIL: another verify.sh run is already active (lock=%s, pid=%s); wait for it to finish instead of running concurrent builds\n' "$LOCK_DIR" "${holder:-unknown}" >&2
  exit 1
}

acquire_lock

START_TS="$(date +%s)"
CHECKS=()

run_step() {
  local name="$1"
  shift
  local step_start
  step_start="$(date +%s)"
  local log_file="$TMP_DIR/${name}.log"
  printf '[verify] %s ...\n' "$name"
  if "$@" >"$log_file" 2>&1; then
    CHECKS+=("$name")
    printf '[verify] %s ok (%ss)\n' "$name" "$(( $(date +%s) - step_start ))"
  else
    local code=$?
    printf 'FAIL: %s (exit %d)\n' "$name" "$code" >&2
    tail -n 120 "$log_file" >&2
    exit "$code"
  fi
}

run_parallel_two() {
  local name1="$1"
  local fn1="$2"
  local name2="$3"
  local fn2="$4"
  local step_start
  step_start="$(date +%s)"
  local log1="$TMP_DIR/${name1}.log"
  local log2="$TMP_DIR/${name2}.log"
  printf '[verify] %s + %s (parallel) ...\n' "$name1" "$name2"
  ( "$fn1" ) >"$log1" 2>&1 &
  local pid1=$!
  ( "$fn2" ) >"$log2" 2>&1 &
  local pid2=$!
  CHILD_PIDS=("$pid1" "$pid2")

  local rc1=0
  local rc2=0
  wait "$pid1" || rc1=$?
  wait "$pid2" || rc2=$?
  CHILD_PIDS=()

  if [[ "$rc1" -ne 0 ]]; then
    printf 'FAIL: %s (exit %d)\n' "$name1" "$rc1" >&2
    tail -n 120 "$log1" >&2
  fi
  if [[ "$rc2" -ne 0 ]]; then
    printf 'FAIL: %s (exit %d)\n' "$name2" "$rc2" >&2
    tail -n 120 "$log2" >&2
  fi
  if [[ "$rc1" -ne 0 ]]; then
    exit "$rc1"
  fi
  if [[ "$rc2" -ne 0 ]]; then
    exit "$rc2"
  fi
  CHECKS+=("$name1" "$name2")
  printf '[verify] %s + %s ok (%ss)\n' "$name1" "$name2" "$(( $(date +%s) - step_start ))"
}

sha256_cmd() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$@"
  else
    shasum -a 256 "$@"
  fi
}

hash_paths() {
  local out=""
  for target in "$@"; do
    if [[ -d "$target" ]]; then
      while IFS= read -r file; do
        out+="$(sha256_cmd "$file")"$'\n'
      done < <(find "$target" -type f | LC_ALL=C sort)
    elif [[ -f "$target" ]]; then
      out+="$(sha256_cmd "$target")"$'\n'
    fi
  done
  printf '%s' "$out" | sha256_cmd | awk '{print $1}'
}

format_checks() {
  if [[ "${#CHECKS[@]}" -eq 0 ]]; then
    printf 'none'
    return
  fi
  local IFS=', '
  printf '%s' "${CHECKS[*]}"
}

check_no_ignored_sources() {
  local ignored
  ignored="$(git ls-files --others --ignored --exclude-standard -- 'backend/src/**/*.java' 'frontend/src/**/*.ts' 'frontend/src/**/*.tsx')"
  if [[ -n "$ignored" ]]; then
    printf 'Source files are silently ignored by .gitignore:\n%s\n' "$ignored" >&2
    return 1
  fi
}

run_shellcheck() {
  if ! command -v shellcheck >/dev/null 2>&1; then
    printf 'FAIL: shellcheck is required in PATH (install it with: brew install shellcheck)\n' >&2
    return 1
  fi
  local shell_files=()
  while IFS= read -r shell_file; do
    shell_files+=("$shell_file")
  done < <(find scripts .githooks .agents/skills -type f \( -name '*.sh' -o -name 'pre-*' \) | LC_ALL=C sort)
  shellcheck -S warning "${shell_files[@]}"
}

run_step "shellcheck" run_shellcheck
run_step "privacy" ./scripts/check-privacy.sh
run_step "paths" ./scripts/check-paths.sh
run_step "no-ignored-sources" check_no_ignored_sources
run_step "flyway-immutability" ./scripts/check-flyway-immutability.sh
run_step "docs-budget" ./scripts/check-docs-budget.sh
run_step "docs-links" ./scripts/check-docs-links.sh
run_step "guardrail-tests" ./scripts/test-guardrails.sh

run_backend_dup() {
  if [[ -x frontend/node_modules/.bin/jscpd ]]; then
    if ! command -v node >/dev/null 2>&1 && [[ -x /opt/homebrew/bin/node ]]; then
      export PATH="/opt/homebrew/bin:$PATH"
    fi
    if command -v node >/dev/null 2>&1; then
      ./frontend/node_modules/.bin/jscpd --silent --min-tokens 50 --threshold 2.75 backend/src/main/java
    fi
  fi
}

run_backend_fast() {
  ./backend/gradlew -p backend --console=plain checkstyleMain checkstyleTest unitTest
  run_backend_dup
}

run_frontend_fast() {
  pnpm --dir frontend run check:fast
}

run_gitleaks_git() {
  gitleaks detect --source . --config .gitleaks.toml --redact --no-banner
}

scan_working_tree_secrets() {
  local stage_dir="$TMP_DIR/gitleaks-tree"
  mkdir -p "$stage_dir"
  while IFS= read -r -d '' f; do
    if [[ -f "$f" && ! -L "$f" ]]; then
      mkdir -p "$stage_dir/$(dirname "$f")"
      cp "$f" "$stage_dir/$f"
    fi
  done < <(git ls-files -z --cached --others --exclude-standard)
  (
    cd "$stage_dir"
    gitleaks detect --source . --no-git --config "$REPO_ROOT/.gitleaks.toml" --redact --no-banner
  )
}

run_gitleaks_checks() {
  if ! command -v gitleaks >/dev/null 2>&1; then
    printf 'FAIL: gitleaks is required in PATH\n' >&2
    exit 1
  fi
  run_parallel_two "gitleaks-git" run_gitleaks_git "gitleaks-tree" scan_working_tree_secrets
}

run_frontend_full_gate() {
  local fe_before_hash fe_after_hash fe_drift
  fe_before_hash="$(hash_paths frontend/src/api/schema.d.ts)"
  run_step "frontend-check" pnpm --dir frontend run check:all
  fe_after_hash="$(hash_paths frontend/src/api/schema.d.ts)"
  if [[ "$fe_before_hash" != "$fe_after_hash" ]]; then
    printf 'FAIL: frontend/src/api/schema.d.ts drifted after gen:api; review and re-run ./scripts/verify.sh\n' >&2
    exit 1
  fi
  if [[ "${CI:-}" == "true" ]]; then
    fe_drift="$(git status --porcelain -- frontend/src/api/schema.d.ts)"
    if [[ -n "$fe_drift" ]]; then
      printf 'FAIL: frontend/src/api/schema.d.ts has uncommitted changes:\n%s\n' "$fe_drift" >&2
      exit 1
    fi
  fi
  CHECKS+=("frontend-api-sync")
}

allocate_free_port() {
  node -e '
    const net = require("node:net");
    const server = net.createServer();
    server.listen(0, "127.0.0.1", () => {
      console.log(server.address().port);
      server.close();
    });
  '
}

run_demo_gate() {
  local base demo_port
  rm -f artifacts/proof/wave0-static-demo.png
  for base in "/" "/meander-atlas/"; do
    demo_port="$(allocate_free_port)"
    VITE_BASE_PATH="$base" pnpm --dir frontend run build:demo
    DEMO_PREVIEW_PORT="$demo_port" VITE_BASE_PATH="$base" pnpm --dir frontend run test:e2e:demo
  done
  if [[ ! -s artifacts/proof/wave0-static-demo.png ]]; then
    printf 'FAIL: visual proof screenshot artifacts/proof/wave0-static-demo.png missing\n' >&2
    return 1
  fi
}

if [[ "$FAST" == true ]]; then
  if [[ -f frontend/package.json ]]; then
    run_parallel_two "backend-fast" run_backend_fast "frontend-fast" run_frontend_fast
  else
    run_step "backend-fast" run_backend_fast
  fi
  ELAPSED="$(( $(date +%s) - START_TS ))"
  printf 'PASS: verify --fast (%s) [%ss]\n' "$(format_checks)" "$ELAPSED"
  exit 0
fi

if [[ "$FRONTEND_ONLY" == true ]]; then
  if [[ ! -f frontend/package.json ]]; then
    printf 'FAIL: --frontend-only requires frontend/package.json\n' >&2
    exit 1
  fi
  run_gitleaks_checks
  run_frontend_full_gate
  if [[ "$SKIP_E2E" != true && -f frontend/playwright.demo.config.ts ]]; then
    run_step "demo-showcase" run_demo_gate
  fi
  ELAPSED="$(( $(date +%s) - START_TS ))"
  printf 'PASS: verify --frontend-only (%s) [%ss]\n' "$(format_checks)" "$ELAPSED"
  exit 0
fi

run_gitleaks_checks

rm -rf backend/build/test-results/unitTest
GENERATED_CONTRACT_FILES=(contracts/openapi.json contracts/endpoints.md contracts/schema.sql)
GENERATED_CONTRACT_PATHS=("${GENERATED_CONTRACT_FILES[@]}" docs/modules)
BEFORE_HASH="$(hash_paths "${GENERATED_CONTRACT_PATHS[@]}")"
if [[ "${CI:-}" == "true" ]]; then
  run_step "backend-full" ./backend/gradlew -p backend --console=plain spotlessCheck checkstyleMain checkstyleTest test jacocoTestReport jacocoTestCoverageVerification --rerun
else
  run_step "backend-full" ./backend/gradlew -p backend --console=plain spotlessCheck checkstyleMain checkstyleTest test jacocoTestReport jacocoTestCoverageVerification
fi
AFTER_HASH="$(hash_paths "${GENERATED_CONTRACT_PATHS[@]}")"

for generated_file in "${GENERATED_CONTRACT_FILES[@]}"; do
  if [[ ! -f "$generated_file" ]]; then
    printf 'FAIL: %s was not generated\n' "$generated_file" >&2
    exit 1
  fi
done

if [[ "$BEFORE_HASH" != "$AFTER_HASH" ]]; then
  printf 'FAIL: generated contracts or docs/modules/ drifted during build; review and re-run ./scripts/verify.sh\n' >&2
  git status --short -- "${GENERATED_CONTRACT_PATHS[@]}" >&2
  exit 1
fi

if [[ "${CI:-}" == "true" ]]; then
  DRIFT="$(git status --porcelain -- "${GENERATED_CONTRACT_PATHS[@]}")"
  if [[ -n "$DRIFT" ]]; then
    printf 'FAIL: generated contracts or docs/modules/ have uncommitted changes:\n%s\n' "$DRIFT" >&2
    exit 1
  fi
fi
CHECKS+=("contracts-and-docs-sync")
run_step "backend-dup" run_backend_dup

if [[ "$BACKEND_ONLY" == true ]]; then
  ELAPSED="$(( $(date +%s) - START_TS ))"
  printf 'PASS: verify --backend-only (%s) [%ss]\n' "$(format_checks)" "$ELAPSED"
  exit 0
fi

if [[ -f frontend/package.json ]]; then
  run_frontend_full_gate
  if [[ "$SKIP_E2E" != true && -f scripts/run-e2e-proof.sh ]]; then
    run_step "playwright-proof" env SKIP_FRONTEND_BUILD=true ./scripts/run-e2e-proof.sh
  fi
  if [[ "$SKIP_E2E" != true && -f frontend/playwright.demo.config.ts ]]; then
    run_step "demo-showcase" run_demo_gate
  fi
fi

if [[ "$DOCKER_SMOKE" == true && -f scripts/verify-docker.sh ]]; then
  run_step "docker-smoke" ./scripts/verify-docker.sh
fi

ELAPSED="$(( $(date +%s) - START_TS ))"
printf 'PASS: verify (%s) [%ss]\n' "$(format_checks)" "$ELAPSED"
