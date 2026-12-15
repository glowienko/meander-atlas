# MeanderAtlas — Agent & Engineering Guide

## Commands
- Fast loop: `./scripts/verify.sh --fast`
- Frontend-only full gate (zero Gradle/Docker): `./scripts/verify.sh --frontend-only`
- Backend-only full gate (Java-only review fixes): `./scripts/verify.sh --backend-only`
- Final pre-PR gate: run `.agents/skills/meander-pr-preflight/scripts/preflight.sh` alone (it runs `./scripts/verify.sh` + auto Docker smoke); run Gradle/`verify.sh` builds one at a time
- Containerized stack smoke: `./scripts/verify-docker.sh` (or `./scripts/verify.sh --docker` with full suite)
- Format BE / FE: `./backend/gradlew -p backend spotlessApply` / `pnpm --dir frontend run format`
- Sync contracts (OpenAPI, endpoints, schema), module docs, and TS schema: `./backend/gradlew -p backend spotlessApply test` then `pnpm --dir frontend run gen:api`
- Local dev stack / PostGIS / hooks: `./scripts/dev-up.sh` / `docker compose up -d` / `./scripts/install-hooks.sh`
- DB backup / restore / daily schedule: `./scripts/backup-db.sh` / `./scripts/restore-db.sh --latest` / `./scripts/install-backup-schedule.sh`

## Context Pointers
- Read `CONTEXT.md` when changing domain rules, precedence ladders, or entity lifecycles.
- Read `contracts/schema.sql` instead of `db/migration/V*.sql` when inspecting live tables, columns, or constraints.
- Read `contracts/endpoints.md` instead of `openapi.json`/`schema.d.ts` when locating REST routes or DTOs.
- Read `docs/guardrails-index.md` when Checkstyle, ArchUnit, Biome, or `verify.sh` fails.

## Architecture & Module Map (`com.meanderatlas`)
- Active modules: `shared` (open primitives/enums), `atlas`, `ingestion`. Scheduled: `memories` (v0.2), `planning` (v0.3–v0.4). Direction: `ingestion`/`memories`/`planning` → `atlas` → `shared`.
- Add a module only with its first real use case (no empty placeholder facades).
- Layout: `com.meanderatlas.<module>/{*Facade, cross-module DTOs, domain/, application/, adapter/{web, persistence, http, fs}}` (HTTP-only DTOs live in `adapter/web/`; split growing `..domain..` into cohesive subpackages); mirror modules under `frontend/src/features/<module>/`.
- Keep root `*Facade` classes strictly for cross-module calls — within a module, adapters invoke `application/` use cases directly (add a facade only when another module calls in).
- Group cohesive aggregate operations into focused application modules (e.g., `ManagePlaceLists`, `ManagePlaceVisitStates`, `ImportAtlasPlace`), keeping single-purpose use cases standalone when their dependencies diverge.
- Keep geometry in PostGIS SQL via `NamedParameterJdbcTemplate`.
- Surface external failures as `resolution_jobs` outcomes (no in-process retries or circuit breakers); see `docs/adr/0006-enrichment-provider-resilience.md` for enrichment fallback and cooldown rules.

## Domain Invariants
- **Earth stats:** Report `COUNTRY` and `ADMIN1` land coverage separately (never summed), excluding `AQ`/`ATA` against the 148.94M km² denominator.
- **Memberships:** Keep `place_memberships` user-level (`UNIQUE (place_id, list_name)`); import merges keep the strongest `list_kind`, while explicit place-list edits stay authoritative until a later import re-escalates them.
- **List preferences:** Keep `list_preferences` (`user_id`, `list_name`) presentation-only — ignore `color_hex` and `hidden` in place, region, and dossier queries, and keep hidden lists readable for restore.
- **List aliases:** Add Takeout list-name aliases in `CanonicalListName` (not parsers) and backfill stored rows in the same slice.
- **Empty lists:** Include preference-only `place_count = 0` lists in list facets and the Lists panel so emptied/hidden lists stay restorable; omit `place_count = 0` from the filter dropdown.

## Code, Testing & Privacy
- Zero code comments in `backend/src/`, `frontend/src/`, or `frontend/e2e/` (put design rationale in `docs/adr/`).
- Extract `static final` constants for reused values, thresholds, and pinned versions (`libs.versions.toml` → `TestEnvironment`); inline single-use messages and field names.
- Use a small private scanner for genuinely stateful lexers.
- Record design rationale in `docs/adr/NNNN-title.md` (`Context`, `Decision`, `Consequences`).
- Testing Trophy: pure JUnit for domain/parsers, in-memory Fakes for external ports, and real HTTP + PostGIS Testcontainers `@SpringBootTest(RANDOM_PORT)` E2E tests; reuse `*TestData` helpers for CSV/JSON payloads.
- Never `Thread.sleep`/`TimeUnit.sleep` in production or test code — `RuntimeSafetyArchitectureTest` fails the build; await async outcomes with Awaitility (`await().atMost(...).until(...)`).
- Keep real Takeout/Timeline exports and DB backups outside the repo via `APP_IMPORTS_DIR` and `APP_BACKUPS_DIR` (see `.env.example`).
- Never run `docker compose down -v` or `docker volume rm` against `meander-atlas-mvp` without first running `./scripts/backup-db.sh` and getting explicit user confirmation (`dev-up.sh` pins `meander_atlas_pgdata` as external via `compose.personal.yml`).
- Repo skills (`.agents/skills/`): `meander-vertical-slice` (features), `meander-pr-preflight` (pre-PR gate), `meander-correct` (review findings/bugs).
