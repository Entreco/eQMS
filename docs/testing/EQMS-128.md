---
title: EQMS-128 desktop/CLI synchronization verification
status: draft
related: [EQMS-128]
---

# EQMS-128 tests

Issue: #117. Requirements: [EQMS-128](../requirements/EQMS-128.md).

| ID | Requirements | Method and expected outcome |
|---|---|---|
| T128-01 | R128-02 | `cargo test -p eqms-cli --test cli structured_version`: capabilities include both identifiers. |
| T128-02 | R128-03 | `DesktopDocumentCapabilitiesTest.usageErrorFromAnOutdatedQmsExplainsHowToRebuild` and `WorkspaceCliTest.usageErrorWithoutCommandSurfacesCliMessage`: outdated executable gives the rebuild message; compatible executable keeps the CLI message. |
| T128-03 | R128-04 | `QmsContractTest` against the freshly built release `qms`. |
| T128-04 | R128-01 | `./gradlew :apps:desktop:test` triggers `:apps:desktop:buildQms`; with `EQMS_QMS_PATH` set the task is skipped. |
| T128-05 | R128-05 | Manual (below). |

## Required manual review/testing

- [ ] Review risk/design, requirement/test mappings and evidence.
- [ ] Run `./gradlew :apps:desktop:run` from a checkout with an old `target/release/qms`: it rebuilds, then create a new document and edit it; the preview renders and no "unexpected argument" error appears.
- [ ] Set `EQMS_QMS_PATH` to an old `qms`, launch, open a document: a message says qms is out of date and how to rebuild.
