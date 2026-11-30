---
title: EQMS-129 document revise requirements
status: draft
related: [EQMS-129]
---

# EQMS-129 requirements

Issue: #118.

| ID | Requirement |
|---|---|
| R129-01 | `revise` creates a new Draft revision from an Effective document, carrying content unchanged, as an audited lifecycle event Effective -> Draft verified by journal replay. |
| R129-02 | `revise` fails without changing state for a stale expected revision, any non-Effective status, or an already open Draft. |
| R129-03 | `transition --to Draft` is rejected; no other transition edge changes. |
| R129-04 | The Effective revision remains unchanged, readable by revision and reported as Effective in history; saves after revise are accepted and later lifecycle transitions work; ledger verification passes. |
| R129-05 | `qms document revise` returns the new Draft snapshot in the schema v2 envelope as `document.revise`; version capabilities include `document.revise`. |
| R129-06 | The desktop adapter `reviseDocument` validates the response and fails for a non-Effective document. UI path: delivered in EQMS-130 (#119) as Request new revision. |
