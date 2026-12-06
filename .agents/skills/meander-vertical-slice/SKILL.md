---
name: meander-vertical-slice
description: >-
  Implement a MeanderAtlas vertical slice using TDD, Spring Boot 4.1 Modulith boundaries, PostGIS SQL, OpenAPI-to-TypeScript sync, and raw MapLibre.
  Use when building any new feature, endpoint, migration, parser, or UI slice in MeanderAtlas.
---

# MeanderAtlas Vertical Slice Procedure

Target one focused vertical slice (<400 lines changed per PR) following the module boundaries and invariants in `AGENTS.md`.

## 1. Backend TDD Loop

1. Write pure JUnit tests first for domain records, parsers, and use cases using in-memory Fakes.
2. Write a real HTTP + PostGIS Testcontainers `@SpringBootTest(RANDOM_PORT)` E2E test for every endpoint and repository query.
3. Iterate with `./scripts/verify.sh --fast`, then run `./backend/gradlew -p backend spotlessApply test` to regenerate `contracts/openapi.json` and `docs/modules/`.

## 2. Frontend Contract & MapLibre Loop

1. Run `pnpm --dir frontend run gen:api` to sync `frontend/src/api/schema.d.ts`.
2. Place module UI under `frontend/src/features/<module>/` using the Warm-Paper (`--atlas-*`) tokens in `frontend/src/index.css`.
3. MapLibre invariants:
   - Keep raw `maplibre-gl` with Vite `?url` `setWorkerUrl` and track readiness via `styleLoadedRef` on `map.on("style.load", ...)`.
   - Use `map.setStyle()` only for the basemap toggle (`docs/adr/0005-v01-slice7-s2-enrichment-and-map-ux.md`), re-adding sources, layers, and pin images on `style.load`.
   - Reset `dataset.*` attributes and refs in `useEffect` cleanup for React `StrictMode`.
4. Preserve `window.location.hash` and unknown query parameters when updating URL state.
5. Add Vitest unit tests and extend `frontend/e2e/` Playwright assertions to verify rendered UI state (not URL changes alone) with zero console/page/network errors.

## 3. Final Verification

Run `.agents/skills/meander-pr-preflight/scripts/preflight.sh` once (never right after `verify.sh`) and visually inspect the updated PNG in `artifacts/proof/`.
