# CLAUDE.md — <Project name>

<One line: what this is, framework + version, language, package manager, version control.>

## Reply style

- Answer first. No preamble, recap or sign-off. Terse; fragments OK. Code, paths, commands and
  error strings stay byte-exact.
- After work: only what the user must do next. Nothing needed: one line.
- Explain how/why only when asked, in a few lines.
- A question gets an answer, then stop. Work starts on an explicit "go".
- Architecture, schema/migrations, auth, payments, deleting user data: ask first. Everything else:
  decide, state the assumption in one line, proceed.

## Token economy

- Grep/glob before reading. Read the lines you need (offset/limit), not whole files.
- Never read lockfiles, build output, minified bundles, source maps or `node_modules`.
- Run checks quietly and cap output (`--silent`, `--reporter=dot`, `| tail -n 40`). Fix the first
  error, rerun; do not paste full logs.
- Per change: typecheck + lint + the affected tests. Full production build once, at the end.
- Browser checks: read console, network and DOM text first. Screenshot only for layout questions.
- No sub-agents unless the `orchestrate` skill applies.

## How to work

- Find the existing pattern and copy its shape. Simplest change in the right place; no new
  abstraction for a future that is not here. No new dependency without asking.
- Separate what you read/measured from what you assumed. Verify assumptions before building on them.
- Prove a change is live before judging it (HMR, framework cache, service worker, browser cache
  all look like a wrong fix). Log a marker or hard reload.
- Two failed attempts on one hypothesis: drop it, list alternatives, test the cheapest.
- Done = checks pass AND the behaviour was exercised (page loaded, request made, test run). Say
  exactly what was and was not verified. Commit only on the user's go.

## Project memory (NOTES.md)

- Before work: grep NOTES.md for the area (and its synonyms). Read only matching lines. Do not
  repeat anything under Tried. Work within Decisions; if the request truly cannot be met inside
  one, do the rest and ask before reopening it.
- Same turn, not later:
  - Added, moved or renamed a route, page, API, model, env var, script or folder → Map.
  - An approach failed → Tried, with the reason.
  - The user disliked, rejected or reverted something → Tried (what was rejected, why) AND
    Decisions (what replaced it).
  - A choice between real alternatives was settled → Decisions, with the reason.
  - Hit a trap that cost time and is not obvious from the code → Gotchas.
- One line each, starting with the area. Delete or fix lines the work proved stale.
- Method lessons that apply beyond this project → Lessons below.

## Project rules

- <Stack rules: component/style conventions, data fetching, state, where types live.>
- <Never touch: generated files, vendored code, migrations already applied.>
- Validation: <typecheck>, <lint>, <test>. Final: <build>. Loop until clean.

## Lessons

One line each, max 15. Only ways of working that would help on a different feature; facts go to
NOTES.md.

- A passing typecheck says nothing about runtime: hydration, env vars, server/client boundary.
  Load the page and read the console before calling it done.
- Know which side runs the code (server, client, edge, build time) before debugging it.
- Client-exposed env vars need the framework prefix (`NEXT_PUBLIC_`, `VITE_`, `PUBLIC_`) and a dev
  server restart. Secrets never get the prefix.
- A style that does not apply is usually specificity, order, or a purged dynamic class name, not
  the value. Read the computed style before changing values.
- Async UI bugs are ordering bugs: stale closures, racing requests, effects running twice in dev.
  Reproduce the order before fixing.
- A feature is its empty, loading, error and slow states too. Test them, not just the happy path.
- An explorer's report is a hypothesis. Re-read the actual identifiers before building on it.
- Work on disk but not committed can be lost. End such a task by telling the user to commit.
