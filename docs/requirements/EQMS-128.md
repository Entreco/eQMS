---
title: EQMS-128 desktop/CLI synchronization requirements
status: draft
related: [EQMS-128]
---

# EQMS-128 requirements

Issue: #117.

| ID | Requirement |
|---|---|
| R128-01 | Desktop `run`, `hotRun` and test tasks build the native `qms` first unless `EQMS_QMS_PATH` is explicitly set. |
| R128-02 | `qms --version --json` reports `data.capabilities`, including `document.render.style` and `document.render-buffer.project`, without changing `data.version` or the v2 envelope. |
| R128-03 | When a desktop command gets a CLI usage error and the executable lacks a required capability, the UI shows an actionable out-of-date message instead of raw argument errors; other errors are unchanged. Applies to document and project (workspace) operations. |
| R128-04 | A contract test runs the real `qms` through the desktop adapters for create, render-buffer, saved render with pin and with an explicit template, and save, and verifies the compatibility probe. |
| R128-05 | UI path: launching the desktop and creating/opening/previewing a document shows no CLI usage error; with an outdated executable a clear message is shown. |
