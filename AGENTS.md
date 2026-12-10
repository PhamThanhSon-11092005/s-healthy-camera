# S-Healthy project instructions

S-Healthy supports family health, care coordination and local camera monitoring. Preserve the existing behavior when a task changes structure. Start with the current source, the approved baseline and the user’s requested scope. See the [project structure](docs/architecture/PROJECT_STRUCTURE.md).

## Ownership

- The Spring Boot modular monolith lives at the Maven root. Keep Java packages under `com.app_theo_doi_suc_khoe` grouped by feature. Keep medical document access, storage and cleanup in `medical.document`. Place API integration tests in `integration` and the native MediaMTX test in `camera`. Keep the bootstrap and migration tests in their existing packages.
- The frontend uses `src/app` for the two entry modules, navigation and API facade. Place domain UI in `src/features`, composed screens in `src/pages` and reusable presentation in `src/shared/ui`. Preserve relative imports, type-only edges and CSS order.
- Worker runtime stays under `worker`. Keep the CLI at `worker/monitor.py` and the transport adapters in `worker/integrations`. Keep research scripts in `worker/experiments` and reuse the existing requirements and test entrypoints.
- Put architecture, API, feature, guide and historical report content in their respective directories under `docs`. Keep HTTP requests under `docs/api/http` and collection materials under `docs/postman`.

## Build and test

Use the project-pinned Java 21 toolchain and Maven Wrapper. Run `.\mvnw.cmd -o --no-transfer-progress test` and `.\mvnw.cmd -o --no-transfer-progress package` on isolated test data. Run `npm.cmd run typecheck` and `npm.cmd run build` from `frontend`. From the project root, run `node --test --test-isolation=none frontend/tests/poseTracking.test.mjs`. With the project Python environment, run `python -B worker/test_monitor.py -v` and `python -B worker/experiments/test_motion_research.py -v`.

For structural backend changes, compare H2 and isolated PostgreSQL suites by test identity and outcome. Compare complete normalized OpenAPI documents and Flyway checksums. For frontend changes, verify both HTML outputs, hash navigation, CSS order, asset resolution and Chrome smoke at mobile and desktop widths. For worker and infrastructure changes, verify CLI compatibility, outbox and delivery mocks, offline synthetic analysis, Compose configuration, PowerShell syntax and loopback media behavior as appropriate.

## Security and data

Use generated fixtures and isolated storage for tests. Keep credentials, tokens, local Postman settings, model cache and user data outside tracked files. Keep tests on loopback or mocked interfaces. Use read-only verification for operating data. Preserve opaque Bearer tokens, permission checks, runtime entrypoints and environment contracts within structural tasks. Preserve released Flyway files and their checksums. A requested schema change needs a separately approved forward migration and isolated upgrade validation.

## Scope and review

Check current branch, staged, unstaged and untracked changes before editing. Preserve user changes. Keep each batch limited to the approved mapping. Present conflicting source behavior, scope needs or new regressions before proceeding. Changes to behavior, security, the API, schema or dependencies require explicit authorization if outside the task. Commit, merge, remote and deployment operations require separate approval.

Completion requires an exact scope diff, tests compared with the baseline, preserved API and data contracts, and evidence of which checks passed, failed, were blocked or were not run. Report existing failures separately and retain their assertions. Leave the working tree ready for independent review when required.
