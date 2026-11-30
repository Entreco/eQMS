---
title: EQMS-130 automated evidence
status: draft
related: [EQMS-130]
---

# EQMS-130 automated evidence

Tested revision: 02a4e7b (implementation commit; docs-only commits follow). Environment: macOS, local Gradle.

| Command | Outcome |
|---|---|
| `./gradlew :feature:document:jvmTest :feature:scaffold:jvmTest :feature:ui:jvmTest :feature:search:jvmTest` | passed |
| `GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_NOSYSTEM=1 ./gradlew :apps:desktop:test` | passed |

Limitations: Rust code is unchanged from EQMS-129 and was not re-run for this issue. The macOS integration tests (`DesktopJewelPreviewTest`) and the opt-in latency test were not run locally and may need updates for read-only documents. No performance or usability measurements were made. Manual review/testing is pending.
