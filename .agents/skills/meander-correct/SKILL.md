---
name: meander-correct
description: >-
  Encode review findings, recurring bugs, or broken assumptions into permanent deterministic checks (ArchUnit, guardrail tests, AST checks, Playwright assertions, Docker smoke tests) and concise AGENTS.md updates.
  Use whenever a PR review or bug report uncovers a mistake that existing checks failed to catch.
---

# MeanderAtlas Correct Loop

Convert every review finding or recurring bug into a permanent deterministic guard instead of a one-off edit.

## 1. Pick the Guard Target

| Failure Class | Where to Encode |
| --- | --- |
| Backend boundary, forbidden stack/API, blocking/clock, Mockito, Facade leak | `backend/src/test/java/com/meanderatlas/ArchitectureTest.java` (+ synthetic negative test) |
| Java complexity, size, catch, illegal import, path/JSON regex | `backend/config/checkstyle/` (only shrink `suppressions.xml`) |
| Shell, privacy, Flyway immutability, unexpanded path | `scripts/` + regression case in `scripts/test-guardrails.sh` (`/bin/bash`) |
| TS/JSX comment checker edge case | `frontend/scripts/check-no-comments.test.mjs` |
| Frontend React/MapLibre lint, complexity, duplication | `frontend/eslint.config.js`, `frontend/biome.json` (only shrink overrides), or lower `jscpd` threshold in `frontend/package.json` |
| Container build, healthcheck, Caddy proxy | `scripts/verify-docker.sh` |
| Runtime browser/WebGL/worker/map-state bug | Rendered-state assertion in `frontend/e2e/` Playwright spec |

## 2. Red → Green → Encode

1. **Red:** Add the failing guard or regression test first and verify it catches the bug.
2. **Green:** Fix the root cause cleanly.
3. **Docs:** Update `AGENTS.md` only if the rule cannot be encoded in code or lints.
4. **Verify:** Run `.agents/skills/meander-pr-preflight/scripts/preflight.sh`.
