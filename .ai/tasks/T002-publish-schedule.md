# T002: Publish to gh-pages and schedule with launchd

Status: accepted
Owner: codex
Depends on: T001

## Objective

Daily 06:40 KST job on the Mac that runs the generator and publishes `dashboard.png` and
`meta.json` to the `gh-pages` branch of `origin` (`https://github.com/jb-oh/eink-morning`).

## Why

Without it the generator only runs by hand and the device has nothing to download.

## Context

- `origin` exists and is reachable over HTTPS with the user's `gh` credential helper. The repo is public.
- Main branch history is Claude's concern. The publish step must never touch the main working tree,
  index or current branch: build the gh-pages commit in a temp directory.
- launchd runs with a minimal environment: set PATH explicitly, use absolute paths, the real claude
  binary path from environment.md.
- launchd `StartCalendarInterval` runs a missed job once when the Mac wakes. That is the catch-up behavior we want.

## Relevant files

- `generator/` : from T001 (entry point `python3 -m eink_morning --out DIR`, venv at `generator/.venv`).
- `launchd/` : empty, create here.

## Implementation requirements

1. `launchd/run-daily.sh`: resolve repo root from its own location, run the generator with the venv
   Python into `generator/out`, then `launchd/publish.sh`. Log with timestamps to
   `~/Library/Logs/eink-morning/run.log` (create dir). Exit non-zero if publishing failed.
   Prevent overlapping runs (lock dir).
2. `launchd/publish.sh DIR`: create a temp dir, `git init`, copy `dashboard.png`, `meta.json` and an
   `index.html` (tiny page showing the image, no personal text) and `.nojekyll`, commit as a single orphan
   commit with a neutral message (`dashboard <date>`), force-push to `origin gh-pages` using the
   origin URL read from the main repo. Use git identity from the main repo config; do not invent one.
   Clean up the temp dir. Never print credentials.
3. `launchd/app.einkmorning.generator.plist.template` with `StartCalendarInterval` Hour 6 Minute 40,
   `RunAtLoad` false, stdout/stderr to the log dir, `ProgramArguments` pointing at run-daily.sh
   (placeholder for absolute path).
4. `launchd/install.sh` renders the template with absolute paths into
   `~/Library/LaunchAgents/app.einkmorning.generator.plist` and loads it with `launchctl bootstrap gui/$UID`
   (bootout first if loaded). `launchd/uninstall.sh` reverses it. Both idempotent.
5. Root `README.md`: what this is, the two halves, setup steps (venv, install.sh, device app install),
   and how to run once by hand. Short, Korean is fine. No em dash.

## Non-goals

- Do not run install.sh, do not push. Claude does both after review.
- No GitHub Actions, no Pages API calls, no notifications.

## Acceptance criteria

- [ ] `bash -n` passes for all scripts; `shellcheck` clean if available (report if not installed).
- [ ] `publish.sh` with a fake out dir and `GIT_DIR`-safe dry run mode (`--dry-run`: build commit, skip push, print the commit tree) works and leaves the main repo state unchanged (`git status` identical before and after).
- [ ] Rendered plist passes `plutil -lint`.

## Required checks

- `bash -n launchd/*.sh`
- `launchd/publish.sh --dry-run generator/out-fake` then `git status --short` unchanged
- render the plist to a temp path and `plutil -lint` it

## Expected output

`launchd/*`, `README.md`, `.ai/handoffs/T002-handoff.md`.
