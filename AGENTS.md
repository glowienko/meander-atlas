# MeanderAtlas — Agent & Engineering Guide

## Commands
- Fast loop: `./scripts/verify.sh --fast`
- Backend-only full gate (Java-only review fixes): `./scripts/verify.sh --backend-only`
- Single final pre-PR gate: `.agents/skills/meander-pr-preflight/scripts/preflight.sh` (already runs `./scripts/verify.sh` + auto Docker smoke; never run `verify.sh` right before `preflight.sh` or run concurrent Gradle builds)
- Containerized stack smoke: `./scripts/verify.sh --docker` (or `./scripts/verify-docker.sh`)
- Format BE / FE: `./backend/gradlew -p backend spotlessApply` / `pnpm --dir frontend run format`
- Regenerate OpenAPI, module docs, and TS schema: `./backend/gradlew -p backend spotlessApply test` then `pnpm --dir frontend run gen:api`
- Local dev app / PostGIS / hooks: `./scripts/dev-up.sh` / `docker compose up -d` / `./scripts/install-hooks.sh`

## Architecture & Module Map (`com.meanderatlas`)
- Active modules: `shared` (open primitives/enums), `atlas`, `ingestion`. Scheduled: `memories` (v0.2), `planning` (v0.3–v0.4). Direction: `ingestion`/`memories`/`planning` → `atlas` → `shared`.
- Add a module only in its scheduled phase — no empty placeholder facades.
- Backend layout: `com.meanderatlas.<module>/{<Module>Facade, *View, domain/, application/, adapter/{web, persistence, http, fs}}`; split growing `..domain..` into cohesive subpackages. Frontend mirrors modules under `frontend/src/features/<module>/`.
- One use case per class named verb + noun (e.g., `GetAtlasHealth`, `MarkPlacesVisited`).
- Keep geometry in PostGIS SQL (`NamedParameterJdbcTemplate`); no in-process retries or circuit breakers — surface external failures as `resolution_jobs` outcomes (enrichment fallback/cooldown contract: `docs/adr/0006-enrichment-provider-resilience.md`).

## Domain Invariants
- **Earth stats:** Report `COUNTRY` and `ADMIN1` land coverage separately (never summed), exclude `AQ`/`ATA`, and keep the 148.94M km² denominator.
- **Memberships:** `place_memberships` is user-level (`UNIQUE (place_id, list_name)`); import merges keep the strongest `list_kind`, while explicit place-list edits are authoritative until a later import re-escalates them.
- **List preferences:** `list_preferences` (`user_id`, `list_name`) is presentation-only — `color_hex` and `hidden` never filter place, region, or dossier queries, and hidden lists remain readable for restore.
- **List aliases:** Canonicalise Takeout list names in `CanonicalListName` (never in parsers) and backfill stored rows in the same slice.
- **Empty lists:** List facets include preference-only `place_count = 0` lists so emptied/hidden lists stay restorable; the filter dropdown omits `place_count = 0` while the Lists panel keeps them.

## Code, Testing & Privacy
- Extract `static final` constants for reused values, thresholds, and pinned versions (`libs.versions.toml` → `TestEnvironment`); inline single-use error messages and field names.
- Keep stateful lexers as small private scanners rather than convoluted functional chains.
- Put design rationale in `docs/adr/NNNN-title.md` (Context, Decision, Consequences).
- Testing Trophy: pure JUnit for domain/parsers, in-memory Fakes for external ports, and real HTTP + PostGIS Testcontainers `@SpringBootTest(RANDOM_PORT)` E2E tests; reuse `*TestData` fixture helpers instead of inline CSV/JSON.
- Real Takeout/Timeline exports live outside the repo via `APP_IMPORTS_DIR` (see `.env.example`).
- Repo skills (`.agents/skills/`): `meander-vertical-slice`, `meander-pr-preflight`, `meander-correct`.
