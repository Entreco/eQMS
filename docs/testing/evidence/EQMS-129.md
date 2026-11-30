---
title: EQMS-129 automated evidence
status: draft
related: [EQMS-129]
---

# EQMS-129 evidence

Issue: #118. Local automated observations only; not approved compliance
evidence. Manual review/testing pending.

## Tested revision and environment

- Implementation revision: `37a94b3690002ae138c9e0cd2f523f96fd2804b5`, stacked on
  EQMS-128 (`0b675ed`). macOS arm64, JDK 25, Gradle 9.6.1, rustc 1.99.1.
- Documentation-only edits followed that revision.

## Commands and outcomes

| Command | Outcome |
|---|---|
| `cargo fmt --all -- --check` | pass |
| `cargo clippy --workspace --all-targets --locked -- -D warnings` | pass |
| `cargo test --workspace --locked` | pass, including T129-01..03 (150 core tests) |
| `GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_NOSYSTEM=1 ./gradlew :apps:desktop:test :feature:document:jvmTest` | pass, including T129-04 |

Manual CLI run on a temporary workspace confirmed: transition to Draft rejected,
revise from Effective gives a Draft, second revise rejected, save accepted,
history `[Draft, Draft, Effective, Approved, In Review, Draft]` (newest first,
Draft revisions on both ends), `show --revision` of the published revision still
Effective, `audit verify-ledger` ok.

## Limitations

- No CI run observed at this revision; no desktop UI exists yet (EQMS-130).
- Superseding the old Effective revision automatically is not implemented.
