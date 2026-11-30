---
title: EQMS-129 document revise verification
status: draft
related: [EQMS-129]
---

# EQMS-129 tests

Issue: #118. Requirements: [EQMS-129](../requirements/EQMS-129.md).

| ID | Requirements | Method and expected outcome |
|---|---|---|
| T129-01 | R129-01..04 | Core `revise_reopens_only_an_effective_document_and_keeps_the_published_revision`: rejects Draft/In Review/Approved/stale/second revise, rejects transition to Draft, Effective revision unchanged, save, lifecycle history, further transition, ledger verification. |
| T129-02 | R129-03 | Existing `lifecycle_transitions_are_strict_durable_and_isolated` still passes (Obsolete/Superseded terminal). |
| T129-03 | R129-05 | CLI `document_revise_reopens_an_effective_document_as_a_new_draft` and `structured_version`. |
| T129-04 | R129-06 | `QmsContractTest` drives `reviseDocument` through the real binary, including failure for non-Effective. |
| T129-05 | R129-06 | Manual UI: see EQMS-130 checklist; until then CLI only. |

## Required manual review/testing

- [ ] Review risk/design, requirements, mapping and evidence.
- [ ] CLI: publish a document to Effective, run `qms document revise <project> <id> --expected <revision>`, then `qms document history <project> <id>`: new Draft on top, Effective revision still listed.
