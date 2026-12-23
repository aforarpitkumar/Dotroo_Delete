# NOTES.md — <Project name>

Project memory so no agent repeats work. Every entry is one line and starts with its area, so
`grep -n -i "area" NOTES.md` finds it. Pointers, not copies. Max ~100 lines; delete stale lines.

## Map
Format: `area → path — one-line note`

## Decisions
Format: `area: what was chosen — why (YYYY-MM-DD)`

## Tried
Format: `area: what was tried → failed | user rejected — why, what to do instead`

## Gotchas
Format: `area: non-obvious trap — how to avoid it`
