---
name: meander-vertical-slice
description: >-
  Build a MeanderAtlas vertical slice. Use when adding a feature, endpoint, migration, parser, or UI change.
---

# MeanderAtlas Vertical Slice

Keep each PR to one focused vertical slice (<400 lines changed) following `AGENTS.md`.

## 1. Backend TDD Loop

1. Write failing pure JUnit tests first for domain logic, parsers, and use cases using in-memory Fakes.
2. Add a real HTTP + PostGIS Testcontainers `@SpringBootTest(RANDOM_PORT)` E2E test for every endpoint and query.
3. Iterate with `./scripts/verify.sh --fast` (or `--backend-only` / `--frontend-only` for a full single-side gate), then run `./backend/gradlew -p backend spotlessApply test` to regenerate `contracts/openapi.json`, `contracts/endpoints.md`, `contracts/schema.sql`, and `docs/modules/`.

Done when unit and E2E tests are green, `--fast` passes, and generated OpenAPI/module docs are synced.

## 2. Frontend Contract & MapLibre Loop

1. Sync types with `pnpm --dir frontend run gen:api`.
2. Place module UI under `frontend/src/features/<module>/` using the `--atlas-*` tokens in `frontend/src/index.css`.
3. Follow MapLibre invariants:
   - Keep raw `maplibre-gl` with Vite `?url` `setWorkerUrl` and track readiness via `styleLoadedRef` set in `map.on("style.load", ...)`.
   - Use `map.setStyle()` only for the basemap toggle (`docs/adr/0005-v01-slice7-s2-enrichment-and-map-ux.md`), re-adding sources, layers, and pin images on `style.load`.
   - Reset `dataset.*` attributes and refs in `useEffect` cleanup for React `StrictMode`.
4. Preserve `window.location.hash` and unknown query parameters when updating URL state.
5. Add Vitest unit tests and Playwright assertions in `frontend/e2e/` verifying rendered UI state (beyond URL params) with zero console, page, or network errors.

Done when `schema.d.ts` is synced, Vitest passes, and Playwright proves the rendered state cleanly.

## 3. Final Verification

Run `.agents/skills/meander-pr-preflight/scripts/preflight.sh` alone and visually inspect every updated PNG in `artifacts/proof/`. Done when preflight prints `PASS:` and the proof screenshot matches the intended UI.
