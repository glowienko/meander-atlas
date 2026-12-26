# ADR-0007: Zero-Backend Static Demo Showcase

## Context
Sharing MeanderAtlas publicly requires an interactive preview that runs on static hosting without PostgreSQL, PostGIS, or a running Spring Boot backend. Demo assets, datasets, and code must never leak into normal self-hosted production builds, and subpath hosting (such as GitHub Pages) must work cleanly.

## Decision
Gate the showcase behind `VITE_DEMO_MODE=true`, loaded via `loadEnv` in `frontend/vite.config.ts` so build-time and runtime flags stay aligned. Keep `frontend/src/api/demoClient.ts` dynamically imported behind `VITE_DEMO_MODE === "true"` in `frontend/src/api/client.ts` (clearing the cached promise on chunk-load failure) so Vite tree-shakes demo code and seed data from normal builds.

Serve simplified Natural Earth country and ADMIN1 boundaries from `demo/regions-demo.geojson` through GeoJSON sources without `source-layer` or MVT URLs, while normal builds strip `dist/demo` on `closeBundle`. Parameterize asset and routing paths with `VITE_BASE_PATH` and verify both root and subpath builds in Playwright with zero `/api/` requests. Package demo archives and SHA-256 checksums via SHA-pinned GitHub Actions in `.github/workflows/publish-demo.yml`, verifying existing tag SHAs strictly before updating releases.

## Consequences
Visitors can explore filtering, region drilldown, basemap switching, stats, and reversible local edits entirely in browser memory with zero backend infrastructure. Normal `frontend/dist` builds carry no demo bundle or static GeoJSON assets. Demo behavior mirrors core backend invariants (`REVIEW` preservation, `VISITED -> NEEDS_TRIAGE` guard, separate Earth land stats, and city population ranking) in unit tests without duplicating backend persistence.
