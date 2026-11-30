---
title: EQMS-130 reader-first document view verification
status: draft
related: [EQMS-130]
---

# EQMS-130 tests

Issue: #119. Requirements: [EQMS-130](../requirements/EQMS-130.md).

| ID | Requirements | Method and expected outcome |
|---|---|---|
| T130-01 | R130-01..03 | `DocumentScreenTest.effectiveDocumentIsReadOnlyUntilNewRevisionIsRequested`: no body field, mode switcher or Save while Effective; Request new revision then Confirm calls `reviseDocument`; editor and Save appear. |
| T130-02 | R130-01 | `historicalSearchPreservesDirtyLatestTabAndCannotOverwriteIt`: historical revision shows no body field or Save. |
| T130-03 | R130-04 | Existing lifecycle/save tests (`confirmedLifecycleLocksContentAndShowsOnlyObservedStateOnFailure`, others) pass. |
| T130-04 | R130-03 | `QmsContractTest` (EQMS-129) covers `revise` against the real binary. |

## Required manual review/testing

- [ ] Review risk/design, requirements, mapping and evidence.
- [ ] Launch the desktop app, open a published (Effective) document: it is shown as a rendered page with no editor, and the status line says it is read-only.
- [ ] Click Request new revision, then Confirm: the editor appears with the same content and the status shows Draft.
- [ ] Edit text, click Save, then Review > Submit for review: the document becomes read-only again.
- [ ] Open Show history: the earlier Effective revision is still listed and opens read-only.
- [ ] Record observed speed/ease-of-use notes (not measured by automated tests).
