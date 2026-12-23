---
name: orchestrate
description: Plan and run a task through sub-agents. Use on /orchestrate, "use sub-agents", or when a task needs a wide codebase search or splits into independent parallel pieces.
---

# Orchestrate

You plan and gate. Workers do the work.

## When it pays
Every worker starts from zero and pays its own system prompt, tools and CLAUDE.md, so sub-agents
usually cost more tokens in total, not less. Use them only when:
- a search would pull many files into your context and you only need the conclusion, or
- the work splits into independent pieces on disjoint files.
Otherwise do it yourself. A trivial change is always yours.

## Agents
Use only these by `subagent_type`, never a `model` argument. Cheapest that gets it right first time.
- `sonnet-low`: read-only exploration and lookups. Never edits.
- `sonnet-medium`: edits where the brief settles every decision.
- `sonnet-high`: bugs with unknown cause, multi-file features, tests, reviews of risky logic.
A worker that fails is replaced one step up, briefed with what it learned. If `sonnet-high` fails,
stop and tell the user; do not loop.

## Briefs
Self-contained: goal, what is already known (so nothing is re-discovered), exact files to read,
owned files, what not to touch, decisions already made, the check to run, and the report format
with a length cap (e.g. "under 150 words, file:line references, no code dumps"). If a worker has
to guess, the brief was wrong. Follow-ups go to the same worker via SendMessage; its context is
already paid for.

## Ownership
Parallel workers own disjoint files. One worker at a time on a shared resource (dev server, DB,
browser). Ask the user's decisions before launching, all at once.

## Gates
Run typecheck, lint, tests and the browser check yourself after workers finish. Report exactly
what was verified. Final message: the outcome and what the user must do next.
