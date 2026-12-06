---
name: meander-pr-preflight
description: >-
  Run deterministic pre-PR verification for MeanderAtlas before committing, pushing, or updating any pull request.
  Use whenever preparing a PR, updating an existing PR branch, or changing Dockerfiles, compose.yml, scripts, CI, or UI components.
---

# MeanderAtlas PR Preflight

Run the preflight gate once before pushing or opening/updating a PR (it runs `./scripts/verify.sh` and triggers Docker smoke automatically when build/container files change — never run `verify.sh` right before it):

```bash
.agents/skills/meander-pr-preflight/scripts/preflight.sh [base-ref]
```

## Required Manual & Git Rules

- When `frontend/` changed, visually inspect `artifacts/proof/phase0-globe.png` (or the slice's proof PNG) before pushing.
- Check parent PR state (`gh pr list`) before using a stacked base; if parent PRs are `MERGED`, target `master`.
- Never force-push an open PR branch after review begins; add incremental fix commits and merge updated parent branches cleanly.
- Never self-merge PRs or commit directly to `master`.
