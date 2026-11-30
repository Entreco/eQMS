---
title: EQMS-130 reader-first document view design and risk assessment
status: draft
related: [EQMS-130, EQMS-129, EQMS-128]
---

# EQMS-130 reader-first document view

Issue: #119. Depends on EQMS-129 (`document revise`).

## Design

- A tab whose document is not an editable Draft (Effective, Approved, In Review, Obsolete, Superseded, or a historical revision) shows only the paginated, styled rendered document. No editor, Markdown view, mode switcher, Save button or metadata editing is offered.
- An Effective, non-historical tab shows **Request new revision**. It asks for confirmation, calls `DocumentCapabilities.reviseDocument` (`qms document revise`), then the same tab switches to the editor on the new Draft.
- Draft documents (new, or a revision in progress) open directly in the editor with Save and Submit for review. The mode switcher remains for Drafts only.
- Opening a document shows its latest revision. When that is an in-progress Draft the editor is shown; the published Effective revision stays readable from Show history.
- The Review panel offers the same action; Effective -> Obsolete/Superseded actions are unchanged.

## Risk assessment

Risk Management applies (accidental edit of controlled content). Hazard: a user edits published content. Mitigation: the editor is not rendered for non-Draft states, and the core rejects `save` unless the state is Draft. Hazard: revise on a dirty or stale tab; mitigated by disabling the button while dirty and by the core `--expected` check. Security Risk Management: no new input surface, no new CLI argument kinds beyond EQMS-129. Residual limitations: author is a configured identity claim; no reason or approval capture; the previous Effective revision is not auto-superseded when the new Draft is published (see EQMS-129). No approvals are implied.
