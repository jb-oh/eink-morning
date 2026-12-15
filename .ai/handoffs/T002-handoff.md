# T002 Handoff

Status: implemented

## Summary

Implemented the scheduled Mac generator runner, isolated gh-pages publisher, LaunchAgent template,
installer/uninstaller, and root setup documentation. Installation and remote publishing were not run.
No changes were made to `android/`, `generator/`, requirements, plans, or shared context.

## Files changed

- `launchd/run-daily.sh`
  - Absolute generator paths, explicit PATH and Claude binary, timestamped logs, directory lock,
    and nonzero exit on generation or publication failure
- `launchd/publish.sh`
  - Temporary root commit containing exactly four public files, source Git identity and origin,
    credential-safe errors, cleanup, and `--dry-run` tree output
- `launchd/app.einkmorning.generator.plist.template`
  - Daily 06:40 calendar interval, RunAtLoad false, and stdout/stderr paths
- `launchd/render-plist.py`
  - Stdlib plist rendering with absolute paths and XML escaping, independent of installation
- `launchd/install.sh`, `launchd/uninstall.sh`
  - Idempotent registration/removal in the current user's GUI launchd domain
- `launchd/tests/test_scripts.py`
  - Six offline tests covering runner success/failure, locking, plist paths, and Git isolation
- `README.md`
  - Overview, Mac and device setup, manual runs, timezone requirement, and log/lock recovery
- `.ai/handoffs/T002-handoff.md`
  - This handoff

## Implementation notes

- The publisher removes inherited `GIT_*` variables before reading source configuration or creating
  the temporary repository. Source worktree, index, and HEAD are not used to build the commit.
- Git identity comes from the source repository's effective configuration and is passed to the
  temporary commit through environment variables. Identity and origin values are not printed.
- Fresh `git init` creates one parentless commit. Hooks/templates and commit signing are disabled
  for temporary operations. Explicit force-add includes all four files even with global ignores.
- Push errors are replaced with a generic error so credential-bearing URLs cannot enter logs.
- The runner uses `~/.local/bin/claude`, the generator venv, and `/dev/null` stdin. Pipeline failure
  propagation preserves generator/publisher failures while timestamping their output.
- The renderer is shared by the installer and standalone validation, so install.sh was never run.
- Calendar scheduling follows the Mac system timezone. README requires Asia/Seoul for 06:40 KST;
  generator dates and runner log timestamps explicitly use Asia/Seoul.
- Final new-file diffs were reviewed using `git diff --no-index` because these files are untracked.
  The final publisher adjustment was reviewed after the full-file diff review.

## Validation

### Passed

- `bash -n launchd/*.sh`: passed. Also checked each script individually because Bash only parses
  the first script operand in the glob form.
- `shellcheck launchd/*.sh`: passed with no diagnostics; ShellCheck is installed.
- `launchd/publish.sh --dry-run generator/out-fake`: passed, producing exactly `.nojekyll`,
  `dashboard.png`, `index.html`, and `meta.json` in the printed commit tree.
- `git status --short` before/after the required dry run: identical.
- Dry run with inherited `GIT_DIR`, `GIT_WORK_TREE`, `GIT_INDEX_FILE`, and `GIT_CONFIG_COUNT`:
  passed; source status, index contents/existence, and HEAD remained unchanged.
- Rendered `launchd/render-plist.py` output to a temporary plist and ran `plutil -lint`: passed.
  Parsed values also confirmed absolute paths, Hour 6, Minute 40, and RunAtLoad false.
- `generator/.venv/bin/python -B -m unittest discover -s launchd/tests -v`: passed, six tests.
  Tests use temporary generator/publisher stubs for runner behavior and only dry-run real publishing.
  They verify log timestamps, stdin isolation, failure propagation, lock cleanup/skip, plist escaping,
  temporary publisher cleanup, and source Git state preservation.
- Added-file whitespace and forbidden em dash scan: passed.

### Failed

- Initial six-test run: one test failed because its expected temporary path used the macOS `/var`
  alias while the renderer resolved `/private/var`. Corrected the test fixture to resolve its base
  path. The subsequent run and final post-change run both passed all six tests.

### Not run

- `launchd/install.sh`: explicitly excluded by the task; no LaunchAgent was installed or loaded.
- `launchd/uninstall.sh`: avoided changing existing user launchd state; syntax and ShellCheck passed.
- Real `git push`, Pages configuration/API calls, and commits in the source repository: excluded.
  Only the required temporary dry-run commits were created and then removed.
- Live generator run and device build/install: outside T002 verification scope; existing fake output
  was read without modifying `generator/` or `android/`.

## Acceptance criteria

- [x] Bash syntax passes for every script; ShellCheck is clean.
- [x] Required fake-output dry run builds its commit, skips push, prints the tree, and leaves source
  Git status unchanged. Inherited Git overrides were also tested.
- [x] Separately rendered plist passes `plutil -lint`.

## Deviations

None. Added a small stdlib plist renderer to validate the same rendering used by installation
without executing install.sh, plus scoped offline regression tests.

## Risks / concerns

- Real launchctl registration/idempotency and remote authentication/pushing remain for Claude's
  post-review checks, as required by the non-goals.
- The Mac system timezone must be Asia/Seoul for the calendar trigger to mean 06:40 KST.
- A SIGKILL or power loss can leave the lock directory behind. README documents removal after
  confirming no run is active. Normal exits and handled signals remove the lock.

## Suggested shared-context updates

After acceptance, Claude can update architecture state to describe the implemented launchd and
publishing scripts. No shared-context files were edited by this task.
