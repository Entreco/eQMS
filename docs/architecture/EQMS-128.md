---
title: EQMS-128 Desktop and qms CLI synchronization
status: draft
related: [EQMS-128, EQMS-115]
---

# EQMS-128 design and risk assessment

Issue: #117. Not approved compliance evidence.

## Problem

After EQMS-115 the desktop passed `--style` and `--project`, but
`./gradlew run` executed a stale `target/release/qms` built before those flags.
Users saw raw clap errors (`unexpected argument '--style' found`). Nothing
rebuilt the executable and nothing detected the mismatch.

## Decision

- Gradle `buildQms` (`cargo build --release --locked -p eqms-cli`) runs before
  every desktop `JavaExec` (`run`, `hotRun`, packaging runs) and `Test` task. It
  is skipped when `EQMS_QMS_PATH` is set, because that is an explicit user choice.
- `qms --version --json` additionally returns `data.capabilities`, a list of
  feature identifiers (`document.render.style`,
  `document.render-buffer.project`). Core logic is unchanged; only the CLI output
  layer advertises them. Existing `data.version` is unchanged (schema stays v2,
  additive field).
- The desktop (`QmsCompatibility`) probes capabilities only after a CLI usage
  error (`INVALID_ARGUMENT`, null command). If required capabilities are
  missing, the existing error display shows an actionable message to rebuild or
  fix `EQMS_QMS_PATH`. No extra process runs on the success path.
- `QmsContractTest` drives the real binary through the desktop adapters
  (init, create, render-buffer, render with pin and with `--template`, save).
  Each new CLI feature a desktop screen needs must add its capability string to
  both sides and a contract test case.

## Risk Management

Hazard: a mismatched executable yields no or wrong document rendering.
Mitigations: automatic build, capability probe, real-binary contract test.
Residual: an explicit `EQMS_QMS_PATH` binary is trusted and not rebuilt;
older binaries that lack `capabilities` are reported as out of date only after a
usage error occurs; packaged builds still do not bundle `qms` (BuildAndRun).

## Security Risk Management

No new input surface: the probe runs the same configured executable with fixed
arguments, no shell, and parses bounded JSON. The executable path appears in
the message shown to the local user only. Residual: executable path remains
user-controlled as before.
