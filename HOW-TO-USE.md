# Web dev kit for Claude Code — Sonnet, token-lean

This file is for you, not Claude. Keep it in the template folder; do not copy it into projects.

## Install (per project)

1. Copy `CLAUDE.kit.md`, `NOTES.kit.md`, `SETUP.md` and the `.claude/` folder into the project
   root. The `.kit` names mean nothing existing gets overwritten; setup merges them into the
   project's own `CLAUDE.md` and settings if they exist, and links Next.js's `AGENTS.md`.
2. Start Claude Code in the project and say: `run SETUP.md`.
3. Answer its questions, check the new files in.

Optional, once per machine: in `~/.claude/settings.json` set the defaults so every session starts
cheap:

```json
{ "model": "sonnet", "effortLevel": "medium" }
```

## Which effort to use

Switch any time with `/effort low|medium|high`. Start at medium; move only when the task tells you to.

| Effort | Use for |
|---|---|
| low | Questions about the code, renames, copy/text changes, small CSS fixes, adding a field that mirrors an existing one |
| medium | Normal features, components, API routes, fixing a bug you can reproduce |
| high | Bugs with no obvious cause, auth/payments/data logic, refactors across many files, async/race issues |

If high fails twice on the same problem, stop and rethink the approach (or describe the problem
better) instead of retrying.

## Habits that save the most tokens

1. **`/clear` between unrelated tasks.** Every message resends the whole conversation; old
   context is paid for again on every turn. Biggest single saving.
2. **Be specific.** "Fix the submit button in `app/(auth)/login/page.tsx` not disabling while
   loading" costs a fraction of "the login is broken". Name the file if you know it.
3. **Paste the error, not the log.** The first error and its stack trace are enough.
4. **`/compact` in long sessions** when you want to keep going on the same task.
5. **Turn off MCP servers you are not using** (`/mcp`). Browser automation MCPs are heavy;
   screenshots are the most expensive thing Claude can read.
6. **Sub-agents are not free.** Each one starts from zero. The kit only uses them for wide searches
   or genuinely parallel work (`/orchestrate`).
7. **Keep CLAUDE.md short.** It is sent with every session. Facts go in NOTES.md, which Claude
   reads only when relevant. Check `/context` occasionally to see what is eating space.
8. **When you reject something, say why in one sentence.** ("No modals, use inline panels.")
   That sentence goes into NOTES.md under Tried and no future session tries it again.

## How the project memory works

`NOTES.md` has four short sections, one line per entry, each starting with the area
(`checkout`, `auth`, `navbar`...):

- **Map** — where things live, so Claude opens the right file instead of searching.
- **Decisions** — what was chosen and why, so it is not re-debated.
- **Tried** — what failed or you rejected, so it is not tried again.
- **Gotchas** — traps that cost time once.

Claude greps it by area before work and updates it in the same turn. Skim it now and then and
delete anything wrong; a wrong note is worse than none. Commit it with the code.

## What is in the kit

- `CLAUDE.kit.md` — becomes `CLAUDE.md`: reply style (terse = fewer output tokens), token rules, how to work, web lessons.
- `NOTES.kit.md` — becomes `NOTES.md`: project memory, read on demand.
- `.claude/settings.kit.json` — becomes `settings.json`: blocks reading `node_modules`, build output, lockfiles, source maps
  and `.env` files (big token sinks, and secrets).
- `.claude/agents/` — three Sonnet workers: low (read-only), medium, high.
- `.claude/skills/orchestrate/` — when and how to use them. Loaded only when invoked.
