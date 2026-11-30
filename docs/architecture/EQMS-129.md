---
title: EQMS-129 Document revise
status: draft
related: [EQMS-129, EQMS-021, EQMS-128]
---

# EQMS-129 design and risk assessment

Issue: #118. Not approved compliance evidence. Stacked on EQMS-128 (#117).

## Decision

`Documents::revise(id, expected)` and `qms document revise <path> <id>
--expected <revision> [--json]` open a new Draft revision of an Effective
document.

- It is a lifecycle event of the existing type `document.lifecycle.transition`
  with `from_status` Effective and `to_status` Draft. The lifecycle replay in
  `verified_history` accepts exactly this edge (`LifecycleState::allows`), so
  existing journal/hash verification, draft-ref isolation, the repository lock
  and expected-revision check all apply unchanged. Canonical Markdown is not
  rewritten; the new revision carries the same content hash until saved.
- `transition --to Draft` is rejected: returning to Draft is only possible via
  `revise`, so the intent is explicit. Revising a non-Effective document, a
  stale `--expected`, or a document that is already Draft (one open draft) fails
  with no state change.
- The Effective revision stays in git history; `show --revision` and `history`
  still report it as Effective, which lets a client render the latest published
  revision while a Draft is open.
- Desktop adapter: `reviseDocument` (validated: same id, Draft, new revision,
  same content). `qms --version --json` advertises `document.revise` and the
  desktop requires it (EQMS-128). The UI button is delivered by EQMS-130 (#119);
  this issue has no screen of its own because the action is only meaningful in
  the reader/editor flow redesigned there.

## Risk Management

Hazard: uncontrolled change of a controlled document. Mitigations: explicit
command, expected-revision check, only from Effective, single open Draft,
published revision immutable and readable, audited lifecycle event with content
hash. Residual limitations: the previously Effective revision is not
automatically marked Superseded when the revised draft later becomes Effective
(the Effective -> Superseded transition remains manual and applies to the
head); no approval/reason capture is recorded; author identity is the configured
git identity, not an authenticated user.

## Security Risk Management

No new input beyond document id and revision (validated as for transition).
Same lock, journal and verification path. Residual: configured identity is
trusted.
