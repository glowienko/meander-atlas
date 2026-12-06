---
name: meander-pr-preflight
description: >-
  Run MeanderAtlas pre-PR verification. Use before committing, pushing, or opening/updating a PR, or after changing container, script, CI, or UI files.
---

# MeanderAtlas PR Preflight

## Steps

1. **Run preflight once:** Execute `.agents/skills/meander-pr-preflight/scripts/preflight.sh [base-ref]` alone — it runs `./scripts/verify.sh` and triggers Docker smoke automatically when build/container files change. Done when output ends with `PASS: meander-pr-preflight`.
2. **Inspect visual proof (when `frontend/` changed):** Open `artifacts/proof/phase0-globe.png` (and any slice proof PNG) and verify rendered UI state before pushing. Done when visual state is confirmed.
3. **Check git & PR target:**
   - Run `gh pr list` before choosing a stacked `--base`; target `master` once parent PRs are `MERGED`.
   - Work on feature branches and wait for human merge (never commit to `master` or self-merge).
   - Once review starts, push incremental fix commits and merge updated parent branches cleanly — never force-push.
   Done when the branch targets the right base with linear, non-force-pushed history.
