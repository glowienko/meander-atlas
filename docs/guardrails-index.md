# Guardrails Index

Start with the narrowest re-run that reproduces a failure; use `.agents/skills/meander-pr-preflight/scripts/preflight.sh` for the final full gate.

| Failure class | Enforcing configuration or test | Fastest targeted re-run |
|---|---|---|
| Checkstyle: comments, complexity, parameter/file length | `backend/config/checkstyle/checkstyle.xml`, `backend/config/checkstyle/suppressions.xml` | `./backend/gradlew -p backend checkstyleMain checkstyleTest` |
| ArchUnit: module direction, facades, immutable collections, Mockito, dead code, null marking, no `Thread.sleep` in tests | `backend/src/test/java/com/meanderatlas/ModuleBoundariesArchitectureTest.java`, `backend/src/test/java/com/meanderatlas/RuntimeSafetyArchitectureTest.java`, `backend/src/test/java/com/meanderatlas/DeadCodeArchitectureTest.java` | `./backend/gradlew -p backend test --tests "*ArchitectureTest"` |
| Error Prone and NullAway | `backend/build.gradle.kts` (`JavaCompile` options) | `./backend/gradlew -p backend compileJava compileTestJava` |
| Java formatting | `backend/build.gradle.kts` (`spotless`) | `./backend/gradlew -p backend spotlessApply spotlessCheck` |
| Biome formatting and lint | `frontend/biome.json`, `frontend/package.json` | `pnpm --dir frontend run lint` |
| Frontend zero-comments rule | `frontend/scripts/check-no-comments.mjs` | `pnpm --dir frontend run check:comments` |
| React hooks and lint | `frontend/eslint.config.js`, `frontend/package.json` | `pnpm --dir frontend run lint:react` |
| TypeScript drift or type errors | `frontend/tsconfig.app.json`, `frontend/tsconfig.test.json` | `pnpm --dir frontend run typecheck` |
| Unused frontend exports and files (`knip`) | `frontend/package.json`, `frontend/knip.json` | `pnpm --dir frontend run check:dead` |
| Frontend/backend duplication (`jscpd`) | `frontend/package.json` | `pnpm --dir frontend run check:dup` |
| OpenAPI and endpoint index drift | `backend/src/test/java/com/meanderatlas/OpenApiExportTest.java` | `./backend/gradlew -p backend test --tests com.meanderatlas.OpenApiExportTest` |
| Live PostGIS schema drift | `backend/src/test/java/com/meanderatlas/SchemaExportE2eTest.java` | `./backend/gradlew -p backend test --tests com.meanderatlas.SchemaExportE2eTest` |
| Module documentation drift | `backend/src/test/java/com/meanderatlas/ModuleBoundariesArchitectureTest.java` | `./backend/gradlew -p backend test --tests com.meanderatlas.ModuleBoundariesArchitectureTest` |
| Generated TypeScript API drift | `contracts/openapi.json`, `frontend/package.json` | `pnpm --dir frontend run gen:api` |
| Flyway migration immutability | `scripts/check-flyway-immutability.sh` | `./scripts/check-flyway-immutability.sh` |
| Document line budgets | `scripts/check-docs-budget.sh` | `./scripts/check-docs-budget.sh` |
| Document path and script references | `scripts/check-docs-links.sh` | `./scripts/check-docs-links.sh` |
| Guardrail regressions | `scripts/test-guardrails.sh` | `./scripts/test-guardrails.sh` |
| Shell script lint (shellcheck -S warning) | `scripts/verify.sh`, `.githooks/pre-commit` | `shellcheck -S warning scripts/*.sh scripts/lib/*.sh .githooks/pre-* .agents/skills/*/scripts/*.sh` |
| Privacy and secret leaks | `scripts/check-privacy.sh`, `.gitleaks.toml` | `./scripts/check-privacy.sh --staged` |
| Private or machine-specific paths | `scripts/check-paths.sh` | `./scripts/check-paths.sh` |
| Silently ignored source files | `scripts/verify.sh`, `.gitignore` | `./scripts/verify.sh --fast` |
| Playwright behavior and visual proof (sequential shared-DB journey plus zero-backend demo showcase; retries disabled) | `frontend/e2e/`, `scripts/run-e2e-proof.sh`, `scripts/verify.sh`, `frontend/playwright.config.ts`, `frontend/playwright.demo.config.ts` | `./scripts/run-e2e-proof.sh` or `pnpm --dir frontend run build:demo && pnpm --dir frontend run test:e2e:demo` |
| Full frontend gate | `scripts/verify.sh`, `frontend/package.json` | `./scripts/verify.sh --frontend-only` |
| Full backend gate | `scripts/verify.sh`, `backend/build.gradle.kts` | `./scripts/verify.sh --backend-only` |
| Containerized stack smoke | `scripts/verify-docker.sh`, `compose.yml` | `./scripts/verify-docker.sh` |
