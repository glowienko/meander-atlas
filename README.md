<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/logo-lockup-dark.png" />
    <img src="frontend/public/logo-lockup.png" alt="MeanderAtlas" width="240" />
  </picture>
</p>

# MeanderAtlas

Personal-first, SaaS-ready spatial travel atlas built on **Java 25 LTS**, **Spring Boot 4.1**, **Spring Modulith**, **PostgreSQL 17 + PostGIS**, and **React 19 + MapLibre GL JS**.

MeanderAtlas turns exported Google Maps saved lists and Timeline history into a private 3D globe retrospective, a PostGIS-powered travel-statistics engine, and a typed foundation for future AI trip planning.

## What It Does Today

- **Import without loss:** parse Takeout CSVs/GeoJSON and Timeline history locally; user edits win over re-imports.
- **Materialize offline:** pure-Java Google **S2 Cell ID** and **DMS title** decoders resolve saved pins without a geocoding API, so large exports land fast and stay deterministic.
- **Explore spatially:** raw MapLibre 3D globe / 2D map, Atlas and Street basemaps, category pins, `Shift+drag` area selection, bulk visit/undo, custom lists, and editable personal notes.
- **Understand progress:** Region Dossier completion rings, country and Admin-1 counts, bundled country flags, and a PostGIS-derived **share of Earth's land visited**.
- **Keep it private:** accounts, imports, and notes stay in your own PostGIS instance; real exports live outside the repo via `APP_IMPORTS_DIR`.

The reference local dataset materialized **~7.2k places across 132 countries and ~1,060 Admin-1 regions**, including over 6,200 coordinate jobs resolved offline in about a minute.

## Architecture

A **modular monolith** with explicit seams instead of distributed services:

```text
shared  <-  atlas  <-  ingestion
                  ^
            memories / planning (scheduled: v0.2+)
```

- `atlas` owns places, visit state, memberships, region boundaries, dossiers, tiles, and statistics.
- `ingestion` owns import batches, records, and the enrichment queue; it depends on `atlas`, never the reverse.
- Facades expose only root-package DTOs plus `shared`/JDK types, so module internals stay replaceable.
- `domain` never imports Spring or `java.sql`; geometry stays in PostGIS SQL via `NamedParameterJdbcTemplate`.
- Spring Modulith **and ArchUnit** verify the boundaries on every build.

### PostGIS Spatial Core

`region_boundaries` stores Natural Earth countries and Admin-1 polygons as `GEOMETRY(MultiPolygon, 4326)`:

- Focus bounding boxes and a Mercator polar clamp keep tiles fast and avoid antimeridian/pole artifacts.
- Region summaries, MVT tiles, dossier completion, and Earth land coverage are SQL queries, not duplicated in Java.
- Earth coverage sums `ST_Area(geom::geography)` over visited country polygons and, separately, visited Admin-1 polygons against a single **148.94M km²** land-area constant excluding Antarctica. The two levels are reported independently so nested boundaries are never double-counted.
- Country flags are resolved from ISO-2 facets and rendered from a bundled SVG set, never remote URLs or OS-dependent emoji.

### Deterministic + AI-Ready

The request path is deterministic: typed use cases, explicit SQL, injected `Clock`, no hidden LLM calls, and no in-process retry loops. Failures become enrichment job outcomes that drain through the `resolution_jobs` queue.

That same shape is AI-ready: each use case is a narrow, typed capability that a future Spring AI `@Tool` can call without inventing coordinates or bypassing module boundaries. **No LLM is on the request path today.**

## Agent-First Factory

This repository is built to be changed by agents and reviewed by humans:

- **Spec-driven slices:** focused vertical slices with a written contract, OpenAPI-to-TypeScript sync, and proof artifacts.
- **Deterministic guardrails:** Checkstyle and TypeScript AST checks ban code comments, Error Prone + NullAway enforce null safety, ArchUnit bans Mockito and mutable collections in production, and Biome/knip/jscpd keep the frontend lean.
- **Coverage gate:** JaCoCo enforces **>= 90% line and instruction** coverage across the backend.
- **Contract drift gate:** `OpenApiExportTest` writes `contracts/openapi.json`; `gen:api` writes `frontend/src/api/schema.d.ts`; `verify.sh` fails if either drifts.
- **Proof over promises:** PostGIS Testcontainers E2E tests exercise real HTTP and real geography; Playwright drives the real app and captures screenshots in `artifacts/proof/`.
- **Privacy first:** `gitleaks`, `scripts/check-privacy.sh`, and a never-commit list run in the gate.

## Stack

- **Backend:** pure Java 25 LTS (no Lombok), Spring Boot 4.1.3 (Spring MVC + virtual threads), Spring Modulith 2.1.1, `NamedParameterJdbcTemplate`, Flyway, PostgreSQL 17 + PostGIS 3.5, springdoc-openapi 3.x, Gradle 9.9.2 Kotlin DSL.
- **Frontend:** Node 26, pnpm 12, React 19, Vite 8, strict TypeScript, Tailwind CSS v4 (Warm-Paper palette), TanStack Query, `openapi-fetch` + `openapi-typescript`, raw MapLibre GL JS, Vitest, Playwright.
- **Quality:** Spotless (`google-java-format`), Checkstyle, Error Prone + NullAway, ArchUnit + Spring Modulith, PostGIS Testcontainers, JaCoCo, Biome, ESLint React rules, knip, jscpd, `gitleaks`, Docker Compose smoke tests.

## Quickstart

1. Copy the environment template. Real exports stay outside the repo:
   ```bash
   cp .env.example .env
   ```
2. Install local pre-commit privacy and secret-scanning hooks:
   ```bash
   ./scripts/install-hooks.sh
   ```
3. Download the optional reference datasets that seed region shapes and the omnibox city search (both live outside the repo in `APP_BOUNDARIES_DIR` and are picked up automatically on the next backend start):
   ```bash
   ./scripts/download-boundaries.sh
   ./scripts/download-geonames-cities.sh
   ```
4. Start PostGIS only for local development, or the full containerized stack at `http://localhost:8088`:
   ```bash
   docker compose up -d
   docker compose --profile app up --build
   ```
5. Run the fast loop, the full gate, or the full gate plus container smoke:
   ```bash
   ./scripts/verify.sh --fast
   ./scripts/verify.sh
   ./scripts/verify.sh --docker
   ```

The full gate includes gitleaks, Spotless, PostGIS Testcontainers, the JaCoCo 90% coverage check, OpenAPI/documentation drift checks, the frontend build, and the Playwright visual proof.

## Repository Layout

```text
.agents/skills/ Project-local deterministic agent skills and preflight scripts
backend/        Spring Boot 4.1 modular monolith (com.meanderatlas) + Dockerfile
frontend/       React 19 + Vite 8 + MapLibre GL JS app + Caddy Dockerfile
contracts/      Generated OpenAPI contract (contracts/openapi.json)
docs/adr/       Concise Architecture Decision Records (<= 15 lines each)
docs/modules/   Generated Spring Modulith module canvases
fixtures/       Tiny synthetic public-landmark PL+EN fixtures (zero PII)
scripts/        Verification, E2E visual proof, Docker smoke, privacy, and git hook scripts
compose.yml     Local PostGIS service + optional full-stack `app` profile
```

## Proof & CI

| Gate | What it proves |
| --- | --- |
| `./scripts/verify.sh --fast` | Privacy, doc budgets, guardrail tests, unit/architecture tests, compile, NullAway, Checkstyle, frontend lint/typecheck/unit |
| `./scripts/verify.sh` | Adds gitleaks, Spotless, PostGIS Testcontainers E2E, JaCoCo 90%, contract drift, frontend build, Playwright proof |
| `./scripts/verify.sh --docker` | Builds both images and asserts container health plus the Caddy-proxied API |
| `artifacts/proof/*.png` | Generated by the Playwright proof run as reviewable visual evidence for globe, dossier, notes, and stats journeys |

## Documentation

- Contributor and agent rules: [`AGENTS.md`](AGENTS.md)
- Architecture decisions: [`docs/adr/`](docs/adr/)
- Generated module boundaries: [`docs/modules/`](docs/modules/)

## Attribution

Country flag SVGs are provided by [`flag-icons`](https://github.com/lipis/flag-icons) (MIT, Copyright (c) 2013 Panayiotis Lipiridis); the license text ships at [`frontend/public/flag-icons-LICENSE.txt`](frontend/public/flag-icons-LICENSE.txt). Region boundaries use Natural Earth public-domain data. Omnibox city search uses the GeoNames [`cities15000`](https://download.geonames.org/export/dump/) dump, © GeoNames, licensed under [Creative Commons BY 4.0](https://creativecommons.org/licenses/by/4.0/).
