# MeanderAtlas — Agent & Engineering Guide

> **Status:** Phase 0, v0.1 (Slices 1–7), v0.1.5 UX Polish, v0.1.6 hardening (Slices 1–4) merged on `master` (PRs #1–#29); v0.1.6 completed by #30 (Slice 5 omnibox + V13 `cities`) and #32 (close-out, recovering #31); next: `v0.1.7`. Decisions locked in `docs/adr/0004-v01-living-atlas-schema-and-resolution.md` and Google Drive Architecture Plan Section 8.

## Pinned Toolchain & Stack
- **Java:** 25 LTS (pure Java, no Lombok; records + JSpecify `@NullMarked` / `@Nullable`; extract `static final` constants for reused values, thresholds, and pinned versions in `libs.versions.toml` → `TestEnvironment`, but inline single-use error/validation messages and field names)
- **Backend:** Spring Boot `4.1.3` (Spring MVC + Virtual Threads + Actuator `/actuator/health/{liveness,readiness}` + RFC 9457 `problemdetails` + `forward-headers-strategy: framework` + graceful shutdown, no WebFlux), Spring Modulith `2.1.1`, Gradle `9.9.2` Kotlin DSL (`backend/gradle/libs.versions.toml`)
- **Database:** PostgreSQL `17` + PostGIS `3.5` (`postgis/postgis:17-3.5`), `NamedParameterJdbcTemplate` only (no JPA, no Spring Data, no `JdbcClient`, no JTS — geometry stays in SQL), Flyway migrations
- **Frontend:** Node `26`, `pnpm 12`, React 19 + Vite 8 + strict TypeScript (`noUncheckedIndexedAccess`), Tailwind CSS v4 (Warm-Paper `#FAF9F6`), Biome 2, TanStack Query + `openapi-fetch`, MapLibre GL JS (raw, `?url` worker, `styleLoadedRef` — no `setStyle` dark-theme complexity)
- **Containers & Security:** Temurin 25 (`jdk-noble` → `jre-alpine`), Node 26 (`bookworm-slim` + `npm install -g pnpm`, no Corepack) → `caddy:2-alpine`, `gitleaks`, `scripts/check-privacy.sh`

## Commands
- Fast loop (privacy + doc budget + guardrails + parallel backend unit/Checkstyle/NullAway + parallel FE Biome/ESLint/knip/jscpd/AST/typecheck/unit): `./scripts/verify.sh --fast`
- Backend-only full gate (for Java-only review fix rounds; + gitleaks + Spotless + PostGIS Testcontainers + JaCoCo 90% + OpenAPI/doc drift, skips FE/Playwright): `./scripts/verify.sh --backend-only`
- Single final pre-PR gate (`preflight.sh` already runs full `./scripts/verify.sh` + bash syntax + auto Docker smoke + visual proof — never run `verify.sh` and `preflight.sh` back-to-back, or run concurrent Gradle/`verify.sh` builds): `.agents/skills/meander-pr-preflight/scripts/preflight.sh`
- Full + containerized stack smoke (`compose --profile app` build, healthchecks, Caddy proxy): `./scripts/verify.sh --docker` (or `./scripts/verify-docker.sh`)
- Format backend / frontend: `./backend/gradlew -p backend spotlessApply` / `pnpm --dir frontend run format`
- Local dev app (repairs local unmerged Flyway checksum drift & rebuilds the single `meander-atlas-mvp` stack): `./scripts/dev-up.sh`
- Local PostGIS / hooks: `docker compose up -d` / `./scripts/install-hooks.sh` (merged Flyway migrations on `master` are immutable — enforced by `scripts/check-flyway-immutability.sh`)

## Modular Monolith Map (`com.meanderatlas`)

| Module | Owns (tables) | Public API (root package only) | Phase |
| --- | --- | --- | --- |
| `shared` | none | `UserId`, `PlaceId`, `GeoPoint`, `VisitSource`, `VisitStatus`, `DerivedRole`, `CoordSource`, `PlaceCategory`, `CategorySource`, `ListKind`, `CurrentUserProvider` (interface) | Phase 0 / v0.1 |
| `atlas` | `places`, `place_visit_state`, `place_memberships`, `region_boundaries`, `cities` | `AtlasFacade`, `*View`/`*Response`/`*Query`/`*Request`/`*Command` DTOs, `RegionScope`, `SearchKind`, `UnifiedSearchResponse`, `SearchResultView`, `TimelineVisitSignal`, `TimelineReconciliationOutcome` | Phase 0 / v0.1 |
| `ingestion` | `import_batches`, `import_records`, `resolution_jobs` | `ImportFacade`, `ImportStatusView`, `LocalImportSummaryView`, `AccountImportSummaryView` | v0.1 |
| `memories` | `location_visits`, `trips`, `home_bases`, `reviews` | `MemoriesFacade` | v0.2 |
| `planning` | `trip_plans`, `trip_chat_sessions`, chat memory | `PlanningFacade` | v0.3–v0.4 |

### Atlas Statistics Invariants
- Earth land coverage reports `COUNTRY` and `ADMIN1` areas separately and never sums them; `AQ`/`ATA` are excluded from numerator and denominator; the 148.94M km² denominator is locked by the v0.1.6 Slice 3 brief.

### Atlas List Preference Invariants
- `place_memberships` is user-level (`UNIQUE (place_id, list_name)`); import merges keep the strongest `list_kind` for a place/list, so re-imports never weaken a manually escalated kind, while explicit place-list edits are authoritative and the next import can re-escalate them.
- `list_preferences` is keyed `(user_id, list_name)` and is presentation-only: `color_hex` and `hidden` are never applied to place, region, or dossier queries, and hidden lists stay readable so the preferences UI can restore them.
- Takeout list names are canonicalised at import draft time by `CanonicalListName` ("Zapisane miejsca"/"Saved places"/"Starred places" → `Ważne miejsca`, "Want to go" → `Chcę odwiedzić`, "Favorite(s)" → `Ulubione miejsca`, reviews → `Moje opinie z Google Maps`); add new aliases there rather than in parsers, and backfill stored rows in the same slice.
- List facets include preference-only lists with `place_count = 0` so emptied or hidden lists stay restorable; the filter dropdown drops `place_count = 0` options while the Lists panel keeps them.

### Layout & Dependency Rules
- Add modules only in their scheduled phase (no premature empty placeholder facades); declare `@ApplicationModule(allowedDependencies = ...)` when created.
- Backend package shape: `com.meanderatlas.<module>/{<Module>Facade, *View, domain/, application/, adapter/{web, persistence, http}}`; split growing `..domain..` packages into cohesive subpackages (each with `@NullMarked` `package-info.java`) and place cross-module domain value primitives/enums in `com.meanderatlas.shared`.
- Frontend mirrors modules under `frontend/src/features/<module>/`.
- One use case per class named verb + noun (e.g., `GetAtlasHealth`, `MarkPlacesVisited`).
- Module direction: `ingestion -> atlas`, `memories -> atlas`, `planning -> atlas`; `atlas` depends only on `shared`.
- Facades only accept/return `shared` types, JDK types, and root-package DTO records/enums — never `..domain..`, `..application..`, or `..adapter..` types (including inside generics like `List<T>`).
- `..domain..` must not import `org.springframework..` or `java.sql..`.
- Enforced deterministically by `ArchitectureTest` (`ApplicationModules.verify()`, ArchUnit forbidden-stack & no-Mockito rules, and `Documenter -> docs/modules/`).

## Spring Boot 4.1 Gotchas
- **Jackson 3:** Use `tools.jackson.*` packages (never legacy `com.fasterxml.jackson.*`).
- **Modular starters:** Explicitly use `spring-boot-starter-webmvc` (not `web`) and `spring-boot-starter-flyway` + `flyway-database-postgresql`.
- **Nullability:** Use JSpecify `org.jspecify.annotations.NullMarked` per package and `@Nullable` (never `org.springframework.lang.*`); enforced as compile errors via Error Prone + NullAway.
- **Paths & Resilience:** Never use unexpanded `~/` in Java/Compose paths (use `${user.home}` / `${HOME}`); no in-process retry/backoff/circuit breakers (no Resilience4j; bounded, no-sleep failover across distinct configured Overpass mirrors is permitted at most once per mirror per logical request; when an Overpass batch fails, a key-gated Geoapify fallback (blank key disables it; 150 calls/UTC day at 1.1 s pacing with `x-api-key`, quota exhaustion defers to next UTC day) and Photon fallback (also tried after Geoapify miss, auth failure, outage, or quota deferral) are permitted per target; provider outages (`Unavailable`) defer by `provider-cooldown-seconds` (300 s, 6× on Photon-confirmed miss during Overpass outage) without burning `attempts` — see ADR-0006 — external failures surface as job outcomes and retry via `resolution_jobs`; no `Thread.sleep`, raw `Thread`/`Executors`, or no-arg `*.now()` in production (use the Spring `AsyncTaskExecutor` and an injected `Clock`; enforced by `ArchitectureTest`).
- **Testcontainers 2.x:** `org.testcontainers.postgresql.PostgreSQLContainer` (non-generic) with `@ServiceConnection`.

## Code, Testing & Agent Skills
- **Immutability & Functional Java 25:** Embrace immutable collections (`List.of`, `Set.of`, `Map.of`, `Stream.toList`, `Collectors.toUnmodifiable*`, `Stream.builder`) and concise `Stream`/`Optional`/`switch` expressions over temporary mutable `ArrayList`/`HashSet`/`HashMap` builders or `for`/`continue` loops (enforced by `ArchitectureTest` + Checkstyle); keep a small private scanner only for genuinely stateful lexers rather than convoluted functional chains.
- **No code comments in `src/` or `frontend/e2e/`:** Names, types, and tests carry intent; put design rationale in `docs/adr/NNNN-title.md` (`<=15` lines: Context, Decision, Consequences; `AGENTS.md <=120` lines). Enforced via AST (Checkstyle + `ts.createSourceFile` parser with unit tests).
- **Testing Trophy:** Pure JUnit for domain/parsers; in-memory Fakes for external ports (Mockito banned by `ArchitectureTest`); real HTTP + PostGIS Testcontainers `@SpringBootTest(RANDOM_PORT)` E2E tests.
- **Dead-Code Guardrails & Test Hygiene:** Zero unused production methods/locals/imports (enforced via Error Prone `Unused*`, `ArchitectureTest` caller rule, and Biome `noUnused*`). Keep production and test functions lean at a single abstraction level, reusing shared `*TestData` fixture helpers instead of inline JSON/CSV blocks.
- **Contract sync:** `OpenApiExportTest` generates `contracts/openapi.json`; `pnpm --dir frontend run gen:api` updates `frontend/src/api/schema.d.ts`. `verify.sh` fails on drift.
- **Repo Skills (`.agents/skills/`):** `meander-vertical-slice` (TDD slice workflow & pitfalls), `meander-pr-preflight` (deterministic pre-PR gate + Docker & proof checks), `meander-correct` (turn every review finding into a permanent automated guard).

## Public-Repo Privacy & Never-Commit List
Real Takeout/Timeline exports live outside the repo via `APP_IMPORTS_DIR` (see `.env.example`). **Never commit:**
- `.env` or `.env.*` (except `.env.example`)
- `*.pem`, `*.key`, `token.json`, `credentials*.json`
- `data/`, `pgdata/`, `artifacts/`
- `*.sql.gz`, `*.dump`, `*.kml`, `*.kmz`, `*.gpx`
- `*.zip`, `*Takeout*`, `*Timeline*`, `*Zapisane*`, `*Opinie*` (except small synthetic public-landmark files in `fixtures/synthetic-*`)
- Any file `> 500 KB` outside `fixtures/` and `frontend/public/`
