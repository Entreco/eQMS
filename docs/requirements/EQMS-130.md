---
title: EQMS-130 reader-first document view requirements
status: draft
related: [EQMS-130]
---

# EQMS-130 requirements

Issue: #119.

| ID | Requirement |
|---|---|
| R130-01 | A non-Draft or historical document is shown as a rendered document only: no editor field, Markdown view, mode switcher or Save button. |
| R130-02 | An Effective, non-historical document offers Request new revision after confirmation; it is disabled while the tab has unsaved changes. |
| R130-03 | On success the same tab shows the editor on the new Draft (Save, Submit for review, metadata) and the document list and search refresh. On failure the error is shown and the tab stays read-only. |
| R130-04 | Drafts keep the existing editor, save and Submit for review behavior. |
| R130-05 | UI path for manual testing: open a published document, confirm it is read-only, choose Request new revision, Confirm, edit, Save, Submit for review. |
