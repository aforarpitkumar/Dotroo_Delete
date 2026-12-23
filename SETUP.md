# SETUP.md — one-time workflow setup

The user copied this kit into the repo root and asked you to run it. Follow the steps in order.
Do not change project code. Only CLAUDE.md, NOTES.md, `.claude/`, the `*.kit.*` files and this
file are yours. Keep your own output short: this is a setup, not a report.

## 0. Merge, never overwrite

The kit ships as `CLAUDE.kit.md`, `NOTES.kit.md` and `.claude/settings.kit.json` so copying it
cannot clobber existing files. Frameworks now generate their own agent files (Next.js writes
`AGENTS.md`, often with a `CLAUDE.md` that imports it).

- No `CLAUDE.md`: rename `CLAUDE.kit.md` to `CLAUDE.md`. If `AGENTS.md` exists, add `@AGENTS.md`
  on its own line below the one-line project description.
- `CLAUDE.md` exists: keep every line of it that is not covered by the kit (imports like
  `@AGENTS.md`, project rules) and merge them into the kit's sections. Then delete
  `CLAUDE.kit.md`. Never edit `AGENTS.md` blocks a framework manages.
- NOTES.md: same, rename or merge.
- No `.claude/settings.json`: rename `settings.kit.json` to `settings.json`. Exists: add the kit's
  `permissions.deny` entries to it, then delete `settings.kit.json`.
- If an agent file the framework manages tells agents to read docs that a deny rule blocks, tell
  the user in the final reply; do not remove the deny rule yourself.

## 1. Detect (read, do not guess)

- `package.json`: framework and version (next, vite, react, vue, nuxt, svelte/sveltekit, astro,
  remix, express, nest...), TypeScript, linter (eslint/biome), formatter, test runner
  (vitest/jest/playwright/cypress), styling (tailwind, css modules, styled-components), and the
  `scripts` block.
- Package manager from the lockfile: `pnpm-lock.yaml`, `yarn.lock`, `bun.lock(b)`,
  `package-lock.json`. Do not open the lockfile.
- Backend/data: ORM or DB client (prisma, drizzle, supabase...), monorepo tool (turbo, nx).
- Version control: `.git/` or none.
- Validation: find typecheck, lint and test commands. Run each once with quiet flags and output
  capped (`| tail -n 20`). Record only the ones that work. Do not run the production build yet;
  record its command.

## 2. Ask the user, in one message, only what you could not detect

- What the project is, in one line.
- Files/folders never to touch.
- House rules (style, patterns to use or avoid).

## 3. Fill

- CLAUDE.md: replace every `<...>` placeholder. Project rules get the detected stack rules and the
  user's answers, max 8 lines. Validation gets the working commands with quiet flags.
- Version control line under Project rules: git → `Version control is git. Commit only when the
  user says so.`; none → `No version control. Keep backup copies before risky edits.`
- Delete any Lesson that cannot apply to this stack (e.g. env prefix lesson for a backend-only API).
- NOTES.md: replace the placeholder. Fill Map with the main areas only (routes/pages, API, data
  layer, auth, components, styles, config), one line each in its format, max 15 lines. Build
  quirks you hit go under Gotchas. Leave Decisions and Tried empty.
- `.claude/settings.json`: add `Read` deny entries for any other generated folder you found, and
  `Edit`/`Write` deny entries for the folders the user said never to touch.
- `.claude/agents/` and `.claude/skills/` need no setup; leave them as they are.

## 4. Clean up

- Delete SETUP.md. No `*.kit.*` file may remain.
- Grep CLAUDE.md and NOTES.md for `<`. No placeholders may remain.

## 5. Reply

Max 6 lines: stack detected, commands that work, anything left open, and "check in CLAUDE.md,
NOTES.md and .claude/".
