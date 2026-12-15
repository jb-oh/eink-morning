# T001 Handoff

Status: implemented

## Summary

Implemented the generator only. It collects Seoul weather and the specified RSS/Atom feeds,
summarizes all four sections with one isolated Claude CLI call, and writes the public grayscale
dashboard and metadata. Fake data, raw-title mode, and automatic degradation are supported.
No Android, publishing, launchd, requirements, or architecture files were changed. No commit or push.

## Files changed

- `generator/eink_morning/__main__.py`
  - CLI, Seoul timestamps, bundled fixture loading, atomic output staging and replacement.
- `generator/eink_morning/collect.py`
  - Open-Meteo, Korean WMO labels, RSS/Atom parsing, date filtering, HTML removal, isolated feed failures.
- `generator/eink_morning/summarize.py`
  - Exact specified Claude flags, structured response validation, trusted source lookup, raw-title fallback.
- `generator/eink_morning/render.py`
  - Measured text wrapping, font faces, weather strip, section fitting and grayscale rendering.
- `generator/eink_morning/data.py`, `generator/eink_morning/__init__.py`, `generator/eink_morning/fixture.json`
  - Shared data types, package entry, explicitly labeled example content.
- `generator/tests/test_collect.py`, `generator/tests/test_summarize.py`, `generator/tests/test_render.py`
  - 27 offline unittest cases, including Correction 1, Change 2 and its layout correction.
- `generator/tests/fixtures/rss.xml`, `generator/tests/fixtures/atom.xml`
  - Feed samples with dates, HTML and namespaced content.
- `generator/requirements.txt`, `generator/README.md`, `generator/.gitignore`
  - Pillow dependency, setup/run instructions, generated-file exclusions.
- `.ai/handoffs/T001-handoff.md`
  - This handoff.

## Implementation notes

- Claude runs once with the specified Sonnet/tools/settings/MCP flags, `/dev/null` stdin,
  a temporary working directory outside the repository, and a 240-second timeout.
  CLI output and arbitrary exception messages are never logged.
- Validation drops unknown/duplicate IDs, uses source names from collected candidates,
  enforces headline/summary limits with ellipses, and requires at least two valid items in each section.
  Invalid, empty, missing, or failed responses fall back to the first three raw titles per section.
- Weather collection includes every hour from 06 through next-day midnight. Rendering selects
  06/09/12/15/18/21/24. Missing weather shows unavailable values instead of invented numbers.
- Apple SD Gothic Neo Regular is face 0; Bold is face 6, verified on this Mac.
  Headlines are 32px, summaries 30px, and rules are 2px black. Source/time/hour labels use smaller type.
- Overflow drops the last item from the section with the most items, keeping two per section.
  Headlines now occupy one line with the source/time label on the same baseline.
  If extreme text still overflows, summaries are limited to one line. Font sizes stay fixed.
  Correction 1's section and item gaps remain in the height budget.
- Both files are staged before replacement. Each replacement is atomic; the pair is not a single
  filesystem transaction. PNG is replaced before metadata. An old PNG does not hide a failed generation.
- Generated review artifacts remain in `generator/out/`, `generator/out-fake/`, and
  `generator/out-degraded/`. They are ignored by Git.

## Validation (initial implementation)

### Passed

Commands below ran from `generator/`.

- `python3.12 -m venv .venv && .venv/bin/pip install -r requirements.txt`
  - Python 3.12.12; installed Pillow 13.0.0. Pip's cache was unavailable, so installation used no cache.
- `.venv/bin/python -m unittest discover -s tests -v`
  - Final run: 18 tests passed in 10.877 seconds. All tests run without network or a real Claude subprocess.
  - Covers RSS/Atom, 36-hour cutoff, undated limit, HTML stripping, description caps, weather hours,
    feed failure isolation, Claude invocation flags, response validation/fallback, fake entry point,
    metadata, overflow, blank margins, failed staging cleanup, and stale-output exit handling.
- `.venv/bin/python -m eink_morning --fake --out out-fake`
  - Exit 0; 1072x1448 `L` PNG and valid metadata with status `ok`.
- `/usr/bin/time -p .venv/bin/python -m eink_morning --out out`
  - Final run: exit 0, wall time 16.93 seconds, status `ok`, all four sections filled from live feeds.
  - An earlier real run also passed in 17.27 seconds.
- `CLAUDE_BIN=/usr/bin/false .venv/bin/python -m eink_morning --out out-degraded`
  - Final run: exit 0; status `degraded`, raw titles in all four sections, visible failure marker.
  - An earlier run encountered a transient Hacker News fetch failure and still produced the image.
- Additional Python/Pillow assertions against all three output directories
  - Verified dimensions, `L` mode, no embedded PNG metadata, exact metadata keys, version 1,
    expected status, date matching the Seoul timestamp, `+09:00`, blank bottom 32 rows,
    and no leftover staging files. Output date was `2026-12-15`.
- Visual inspection of fake, live and degraded PNGs
  - Readable text, all four section labels, source labels, no overlapping text or clipped page edges.
  - No account name, email, local path or credentials observed in images or metadata.
- Final source diff review
  - Reviewed all new generator files using `git diff --no-index` because the repository files are untracked.
    Changes are limited to the generator and this required handoff.
- Final whitespace and punctuation audit
  - Passed for 16 files, including this handoff. No whitespace diagnostics or literal em dash characters.

### Failed

- An initial extra whitespace-audit script incorrectly required exit 0 from
  `git diff --no-index --check`, which returned 1 for new-file differences with no diagnostics.
  Corrected the audit's exit-code assumption; the rerun passed for all 16 files.
  This was an audit-script failure, not a source or test failure.

### Not run

- No additional required checks remain. No lint/build commands are specified for this task.

## Acceptance criteria

- [x] Fake CLI writes a valid PNG and meta.json to the specified directory.
- [x] Live execution produces all four sections and status `ok`; false Claude binary produces `degraded` raw titles.
- [x] Unit tests pass.
- [x] PNGs inspected for legibility, overlap and clipping; extreme-input bottom margin checked automatically.
- [x] No personal data observed in image or meta.json.

## Deviations

- The shell's `python3` is Python 3.13.7, contrary to the environment document.
  Used the available `python3.12` explicitly for venv creation to honor the project's Python 3.12 requirement.
- No implementation scope deviations.

## Risks / concerns

- Final acceptance and physical e-ink readability remain the orchestrator's review decision.
- Feed availability and model wording vary between runs. Individual network failures are tolerated;
  a section with no candidates shows an unavailable message rather than fabricated news.
- Raw English titles remain English on fallback, as specified. The font can show an unsupported
  glyph box for an occasional unusual symbol in an upstream raw title.

## Suggested shared-context updates

- The default `python3` currently resolves to 3.13.7; Python 3.12.12 is available as `python3.12`.
- Confirmed the system font's Regular/Bold face indices are 0/6.
- Suggestions only; no shared context files were edited.

## Correction 1

Status: implemented

### Changes

- `generator/eink_morning/render.py`
  - Added 24px above each section label and 10px between items. Fitting includes exactly the same gaps.
  - Preserved the minimum of two items per section and the bottom margin. Extreme overflow can now
    limit headlines to one line after reducing summaries to one line, without shrinking either font.
  - Hourly temperatures and precipitation use Bold; hour labels remain Regular.
- `generator/eink_morning/collect.py`
  - After date filtering, sorts candidates newest first and returns at most 25 per feed.
    Undated items retain their original relative order after dated items, with the existing first-15 rule.
- `generator/eink_morning/summarize.py`
  - Added prompt instructions for at most two items from any source per section, at least one relevant
    international source in Tech/AI/VC, and no repeated story across sections even with different titles.
  - Names the international sources and places them early so overflow removal can retain them.
    These are prompt instructions; no new response validator or fallback behavior was added.
- `generator/tests/test_render.py`, `generator/tests/test_collect.py`, `generator/tests/test_summarize.py`
  - Added rendered-pixel checks for blank section/item gaps and updated extreme-overflow fitting checks.
  - Added RSS and Atom coverage for filtering before the 25-item cap and retaining the newest items.
  - Extended the existing fake-runner test to check the new prompt instructions.

Only these six generator source/test files and this handoff were edited for the correction.
No Android or other project files were edited. No commit or push.

### Validation

All required checks were rerun from `generator/`.

Passed:

- `python3.12 -m venv .venv && .venv/bin/pip install -r requirements.txt`
  - Python 3.12.12, Pillow 13.0.0 already satisfied. Used the same explicit Python 3.12 override
    documented above because `python3` is still 3.13.7. Pip's disabled cache did not prevent success.
- `.venv/bin/python -m unittest discover -s tests -v`
  - 20 tests passed in 8.279 seconds, including both new gap/cap tests and the extreme-overflow case.
- `.venv/bin/python -m eink_morning --fake --out out-fake`
  - Exit 0, status `ok`; refreshed fake PNG and metadata.
- `/usr/bin/time -p .venv/bin/python -m eink_morning --out out`
  - Exit 0, status `ok`, wall time 23.75 seconds; refreshed the live review artifacts in `generator/out/`.
  - Live PNG has two general, two Tech, three AI and three VC items. Tech includes Hacker News,
    AI includes The Verge, and VC includes Crunchbase News. No source exceeds two displayed items
    in a section. No repeated story was observed across sections; 모두의 AI appears only in VC.
- `CLAUDE_BIN=/usr/bin/false .venv/bin/python -m eink_morning --out out-degraded`
  - Exit 0, status `degraded`; raw titles and the failure marker are visible.
  - Hacker News returned a transient `URLError`; the remaining feeds still filled all four sections.
- Additional Python/Pillow assertions for `out-fake`, `out`, and `out-degraded`
  - Correct 1072x1448 `L` PNGs, no embedded PNG metadata, blank bottom 32 rows, no leftover temp files.
    Verified exact metadata keys, status, version, matching date and Seoul offset. Date: `2026-12-15`.
- Visual inspection of all three refreshed PNGs
  - Section/item gaps are visible, hourly values are bold, and page text does not overlap or clip.
    No personal data observed in the PNGs or metadata.
- Correction diff review and whitespace/punctuation checks
  - Reviewed the six-file change against pre-correction snapshots, plus the handoff update.
    No whitespace diagnostics or literal em dash characters in the changed files.

Failed: None.

Not run: No required checks remain.

### Deviations / review notes

- No scope deviations. The extra one-line headline limit is needed only for extreme text with the
  newly required gaps; normal two-line headline wrapping remains available.
- Source diversity and cross-section deduplication remain model instructions, as requested.
  The checked live PNG follows them, but future model selections can vary.
- Artifacts remain in `generator/out*` for orchestrator review. Final acceptance remains with Claude.

## Change 2

Status: implemented

### Summary / files changed

- `generator/eink_morning/data.py`, `generator/eink_morning/collect.py`
  - Added optional `published_at` datetimes to candidates and stories. Feed parsing retains the parsed
    time and preserves it when assigning candidate IDs. Missing or invalid dates remain `None`.
- `generator/eink_morning/summarize.py`
  - Maps the original publish time by validated candidate ID, alongside the trusted source name.
    Raw-title fallback and `--no-llm` preserve the same time. The prompt, output schema and CLI flags
    do not include or request this field; model-provided timestamp fields are ignored.
- `generator/eink_morning/render.py`
  - Displays the full source label with ` · MM/DD HH:mm` when a publish time exists.
    Converts to Asia/Seoul with zero-padded, 24-hour formatting. Undated stories show only the source.
  - Reserves the full measured label width, including the time. Summary wrapping/truncation and
    raw-title wrapping respect that space; the source/time label is not truncated.
- `generator/eink_morning/__main__.py`, `generator/eink_morning/fixture.json`
  - Fake data now includes clearly labeled dated examples and undated examples. Fixture ISO timestamps
    are decoded as datetimes, including UTC examples that cross into the next calendar day in Seoul.
- `generator/tests/test_collect.py`, `generator/tests/test_summarize.py`, `generator/tests/test_render.py`
  - Covers retained feed/collection times, ID-based mapping after model reordering, ignored invented
    model timestamps, fallback/no-LLM preservation, unchanged prompt/schema, UTC-to-KST rollover,
    source-only labels for undated stories, full label width, summary truncation and raw-title spacing.
  - The extreme-overflow fixture now uses a long registered source name plus a timestamp,
    with the same very long headline/summary stress input and bottom-margin assertions.
- `.ai/handoffs/T001-handoff.md`
  - Added this section and updated the current test count. Prior validation sections remain historical.

Only these nine generator source/fixture/test files and this required handoff were edited.
No Android, launchd, shared task/context files, or metadata-contract changes. No commit or push.

### Validation

Passed:

- `.venv/bin/python -m unittest discover -s tests -v` from `generator/`
  - 25 tests passed in 28.734 seconds. Tests use no network or real Claude subprocess.
- `.venv/bin/python -m eink_morning --fake --out out-fake` from `generator/`
  - Exit 0, status `ok`; regenerated the fake PNG and metadata with both dated and undated labels.
- `/usr/bin/time -p .venv/bin/python -m eink_morning --out out` from `generator/`
  - Exactly one live run for this change. Exit 0, status `ok`, wall time 27.83 seconds.
    Four sections filled; the reviewed PNG shows two stories per section, each with a source/time label.
- Python/Pillow assertions for the refreshed `out-fake` and `out` artifacts
  - Verified 1072x1448, `L` mode, no embedded PNG metadata, blank bottom 32 rows, no staging files,
    exact metadata keys, `ok` status, version 1, matching date and Seoul timezone offset.
- Visual inspection of `out-fake/dashboard.png` and `out/dashboard.png`
  - Confirmed full source/time labels, source-only undated labels in fake output, intact section/item
    gaps, readable text, no label/summary collision, no clipping or personal data observed.
- Final diff and whitespace/punctuation review
  - Compared the nine generator files with pre-change snapshots and reviewed this handoff update.
    Changes stay within Change 2. No whitespace diagnostics or literal em dash characters.

Failed: None.

Not run:

- Venv setup/install and an additional forced-failure network CLI run were not requested for Change 2.
  Used the existing Python 3.12 venv. Timestamp preservation on failure is covered by fake-runner tests.
  `out-degraded` retains its Correction 1 artifacts and was not regenerated for this change.

### Acceptance / deviations

- [x] Parsed feed publish times reach stories through ID lookup, including fallback.
- [x] The added timestamp field is absent from the LLM prompt/schema and never trusted from the model.
- [x] Source/time labels use Seoul `MM/DD HH:mm`; undated items have no invented time.
- [x] Full labels retain their width; adjacent summaries wrap or truncate without collision.
- [x] Unit tests passed, fake output regenerated, and one live run completed in `generator/out/`.
- Deviations: None. Final acceptance remains the orchestrator's decision.

## Change 2 correction

Status: implemented

### Changes

- `generator/eink_morning/render.py`
  - Moved the full source/time label to the headline row, right-aligned at the content edge.
    The 32px bold headline and 22px regular label use Pillow's baseline anchors (`ls` and `rs`)
    at the same baseline coordinate.
  - The headline always has one row, reserves the measured label width plus 22px, and uses an
    ellipsis when too long. The label stays intact. This also applies to raw-title fallback.
  - Summaries use the full content width, with no label column. Timestamp mapping and formatting,
    the LLM prompt/schema, source selection, and metadata were not changed.
  - Height calculation now uses one 36px headline row, 32px per summary row, and the existing
    6px story spacing. It retains the 24px section gaps, 10px item gaps, minimum two stories per
    section, and blank bottom margin. Removed the obsolete headline-line reduction step.
- `generator/tests/test_render.py`
  - Updated width/height and overflow tests for the fixed headline row and full-width summaries.
  - Added checks for exact baseline/right alignment, unchanged small regular type, and preserving
    three AI and VC items with representative summaries that previously needed two lines.
  - Existing timestamp, undated-label, source-label, gap and bottom-margin tests remain covered.
- `generator/README.md`
  - Updated the layout description to match headline-row labels and full-width summaries.
- `.ai/handoffs/T001-handoff.md`
  - Added this section and updated the current test count and layout notes. Earlier validation
    sections document their respective historical versions; this correction supersedes the
    summary-row label layout described in Change 2.

Only these three generator files and this required handoff were edited. No Android or launchd
changes, no task/context edits, no commit or push.

### Validation

Passed:

- `.venv/bin/python -m unittest discover -s tests -v` from `generator/`
  - Final run: 27 tests passed in 7.268 seconds, without network or real Claude calls.
- `.venv/bin/python -m eink_morning --fake --out out-fake` from `generator/`
  - Exit 0, status `ok`; regenerated the fake review PNG and metadata.
- `/usr/bin/time -p .venv/bin/python -m eink_morning --out out` from `generator/`
  - Exactly one live run for this correction. Exit 0, status `ok`, wall time 28.03 seconds.
  - Live PNG has two general, two Tech, three AI and three VC stories. All summaries occupy
    one line in this run, with labels beside their headlines.
- Python/Pillow assertions against the refreshed fake and live artifacts
  - Verified 1072x1448 `L` PNGs, no embedded PNG metadata, blank bottom 32 rows, no staging files,
    exact metadata keys, version 1, `ok` status, matching date and Seoul timezone offset.
- Visual inspection of `out-fake/dashboard.png` and `out/dashboard.png`
  - Verified headline-row labels, baseline alignment, full-width summaries, section/item gaps,
    no clipping or overlap, and no personal data observed.
- Final diff review and whitespace/punctuation checks
  - Compared renderer, tests and README with pre-correction snapshots; reviewed this handoff update.
    No unrelated changes, whitespace diagnostics, or literal em dash characters.

Failed (resolved):

- The initial unit-test run had one failure in the new alignment test because it compared Pillow
  font object identity. Equivalent cached font calls can return distinct objects. Changed the test
  to assert font size and face name; the final full test run passed. Rendering code did not need
  a change for this test failure.

Not run:

- No requested checks remain. Setup/install and another forced-failure network run were not
  requested for this correction; the existing venv and offline fallback coverage were used.
  `out-degraded` was not regenerated.

### Acceptance / deviations

- [x] Full source/time label sits on the headline baseline, right-aligned in the same small type.
- [x] Headline reserves label width and a gap, truncating with an ellipsis before collision.
- [x] Summary uses the full content width with no right column.
- [x] Height/overflow math and tests reflect the new row layout and preserve the bottom margin.
- [x] Fake output regenerated, one live run completed, and review artifacts remain in `generator/out*`.
- Deviations: None. Final acceptance remains the orchestrator's decision.
