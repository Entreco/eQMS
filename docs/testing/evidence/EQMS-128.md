---
title: EQMS-128 automated evidence
status: draft
related: [EQMS-128]
---

# EQMS-128 evidence

Issue: #117. Automated local observations only; not approved compliance
evidence. Manual review/testing remains pending.

## Tested revision and environment

- Implementation revision: `43f6c3674bb4f08e8917f174fd60820f4990f83e`
  (base `efb217dc8a902c5c5d7f05c71157ec0a05837b68`).
- macOS arm64, JDK 25, Gradle 9.6.1, rustc 1.99.1. No CI run observed yet.

## Commands and outcomes

| Command | Outcome |
|---|---|
| `cargo fmt --all -- --check` | pass |
| `cargo clippy --workspace --all-targets --locked -- -D warnings` | pass |
| `cargo test -p eqms-cli --locked` | all suites pass (includes T128-01) |
| `./gradlew --no-daemon :apps:desktop:test` | pass; `buildQms` ran; includes T128-02 and T128-03 |

## CI failure and fix

First CI run (Kotlin) failed `QmsContractTest` because hosted runners have no
git identity and `qms init` requires one. Reproduced locally with
`GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_NOSYSTEM=1`; the test now passes an
explicit synthetic author/committer environment to the child process. With
that isolation `./gradlew :apps:desktop:test --rerun` passes (fix revision is
the commit following `43f6c36`; re-check CI on the PR).

## Observations and limitations

- Root cause confirmed: `target/release/qms` (Nov 15) lacked `--style`,
  `--template` and `--project`; the current build supports them.
- Exporting `EQMS_QMS_PATH` to every Test task activated the opt-in latency
  test `DesktopDocumentRenderingTest` (input-to-layout p95 about 165 ms vs a
  150 ms budget on this machine, three runs; it passed when skipped). The
  contract test therefore locates the binary itself and the variable is not
  exported to tests. That latency budget is not addressed by this issue.
- The out-of-date message is exercised with fake executors; an actual old
  binary was not available after rebuilding.
- Manual UI checklist (T128-05) not executed by the agent.
