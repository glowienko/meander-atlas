---
name: meander-correct
description: >-
  Encode a review finding, recurring bug, or missed guardrail as a permanent check. Use when review or a bug exposes a gap existing checks missed.
---

# MeanderAtlas Correct Loop

Turn every review finding or recurring bug into a permanent deterministic guard.

## Steps

1. **Red:** Pick the target from the table below and add the failing guard or regression test. Done when the check goes red on the buggy behavior.
2. **Green:** Fix the root cause. Done when the new guard passes.
3. **Encode:** Add a one-line rule to `AGENTS.md` only when code or lints cannot express it.
4. **Verify:** Run `.agents/skills/meander-pr-preflight/scripts/preflight.sh`. Done when it prints `PASS:`.

## Guard Targets

| Failure Class | Where to Encode |
| --- | --- |
| Backend boundary, forbidden stack/API, blocking/clock, Mockito, Facade leak | `backend/src/test/java/com/meanderatlas/ModuleBoundariesArchitectureTest.java`, `backend/src/test/java/com/meanderatlas/RuntimeSafetyArchitectureTest.java`, `backend/src/test/java/com/meanderatlas/DeadCodeArchitectureTest.java` (+ synthetic negative test) |
| Java complexity, size, catch, illegal import, path/JSON regex | `backend/config/checkstyle/` (only shrink `suppressions.xml`) |
| Shell, privacy, Flyway immutability, unexpanded path | `scripts/` + regression case in `scripts/test-guardrails.sh` (`/bin/bash`) |
| TS/JSX comment checker edge case | `frontend/scripts/check-no-comments.test.mjs` |
| Frontend React/MapLibre lint, complexity, duplication | `frontend/eslint.config.js`, `frontend/biome.json` (only shrink overrides), or lower `jscpd` threshold in `frontend/package.json` |
| Container build, healthcheck, Caddy proxy | `scripts/verify-docker.sh` |
| Runtime browser/WebGL/worker/map-state bug | Rendered-state assertion in `frontend/e2e/` Playwright spec |
