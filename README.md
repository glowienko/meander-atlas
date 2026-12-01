<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/logo-lockup-dark.png" />
    <img src="frontend/public/logo-lockup.png" alt="MeanderAtlas" width="240" />
  </picture>
</p>

# MeanderAtlas

Personal-first, SaaS-ready spatial travel atlas and trip-planning platform built on **Java 25 LTS**, **Spring Boot 4.1**, **Spring Modulith**, **PostgreSQL 17 + PostGIS**, and **React + MapLibre GL JS**.

MeanderAtlas transforms exported Google Maps saved lists and Timeline history into a minimalist 3D globe retrospective and a PostGIS-powered trip discovery and routing engine.

## Stack

- **Backend:** Pure Java 25 LTS (no Lombok), Spring Boot 4.1.3 (Spring MVC + Virtual Threads), Spring Modulith 2.1.1 (`shared`, `atlas` in Phase 0; `ingestion`, `memories`, `planning` added in v0.1–v0.4), `NamedParameterJdbcTemplate`, Flyway, PostgreSQL 17 + PostGIS 3.5, `springdoc-openapi` 3.x, Gradle 9.9.2 Kotlin DSL.
- **Frontend:** Node 26 + `pnpm 12`, React 19, Vite 8, strict TypeScript (`noUncheckedIndexedAccess`), Tailwind CSS v4 (Warm-Paper Cartographic Editorial), Biome 2, TanStack Query + `openapi-fetch` + `openapi-typescript`, MapLibre GL JS + OpenFreeMap, Vitest, Playwright.
- **Quality & Guardrails:** Spotless (`google-java-format`), Checkstyle & TypeScript AST no-comment rules, Error Prone + NullAway (JSpecify `@NullMarked`), ArchUnit + Spring Modulith verification, PostGIS Testcontainers, deterministic OpenAPI & module-doc drift gates, Playwright visual proof (`artifacts/proof/`), full-stack Docker Compose smoke gate (`verify-docker.sh`), `gitleaks`, and privacy guardrails.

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

## Quickstart

1. Copy the environment template (real exports live outside the repo at `APP_IMPORTS_DIR`):
   ```bash
   cp .env.example .env
   ```
2. Install local git pre-commit privacy and secret-scanning hooks:
   ```bash
   ./scripts/install-hooks.sh
   ```
3. Run fast loop, full verification, or full + Docker stack smoke gate:
   ```bash
   ./scripts/verify.sh --fast
   ./scripts/verify.sh
   ./scripts/verify.sh --docker
   ```
4. Start PostGIS only for local dev, or the full containerized stack (`http://localhost:8088`):
   ```bash
   docker compose up -d
   docker compose --profile app up --build
   ```

## Documentation

- Contributor & agent rules: [`AGENTS.md`](AGENTS.md)
- Architecture decisions: [`docs/adr/`](docs/adr/)
- Generated module boundaries: [`docs/modules/`](docs/modules/)
