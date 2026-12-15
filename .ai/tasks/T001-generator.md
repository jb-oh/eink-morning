# T001: Generator (collect, summarize, render)

Status: accepted
Owner: codex
Depends on: None

## Objective

A Python program in `generator/` that produces `generator/out/dashboard.png` and
`generator/out/meta.json` for today, per `.ai/requirements.md`.

## Why

This is the content of the whole project. Publishing (T002) and the device app (T003) only move its output.

## Context

- Read `.ai/context/environment.md` for the exact feed URLs, the Open-Meteo location, the font path
  and the exact `claude -p` invocation. Use that invocation as given (flags matter for cost).
- Read `.ai/context/architecture.md` for the `meta.json` contract. T003 depends on it exactly.
- Target screen is 1072x1448 portrait e-ink, viewed at arm's length on a 6" panel (about 300 ppi).
  Small type disappears: body text at least 30 px, headlines bold, pure black on white,
  no gray text lighter than about #404040, no anti-aliased hairlines thinner than 2 px.
- The image is public. It must not contain any account name, email or path.

## Relevant files

- `generator/` : empty, create the package here.
- `.ai/context/environment.md` : feeds, font, headless command.

## Implementation requirements

1. Entry point `python3 -m eink_morning` run from `generator/` (package `generator/eink_morning/`),
   with flags:
   - `--out DIR` (default `generator/out`)
   - `--fake` : skip network and Claude, use bundled fixture data (for tests and layout work)
   - `--no-llm` : real network, skip Claude (raw headlines path)
   Exit code 0 when a PNG was written, non-zero only if no image could be produced at all.
2. Collect
   - Weather from Open-Meteo for Seoul (current temperature and weather code, today's max/min,
     max precipitation probability, hourly temperature and precipitation probability for 06-24h).
     Map WMO weather codes to short Korean words (맑음, 구름조금, 흐림, 비, 눈, 소나기, 뇌우, 안개 ...).
   - RSS 2.0 and Atom with stdlib `xml.etree` plus `urllib`. Browser-like User-Agent, 15 s timeout
     per feed, one feed failing must not stop the others. Keep items from the last 36 hours when
     dates parse, otherwise the first 15 items. Strip HTML from descriptions, cap each at 400 chars.
3. Summarize
   - One `claude -p` call for all sections. Use the exact flags from environment.md, binary path
     from env `CLAUDE_BIN` defaulting to `~/.local/bin/claude`, stdin `/dev/null`, cwd a temp dir,
     timeout 240 s.
   - Send candidates as compact numbered lines per section (section, id, source, title, description).
   - JSON schema output: `{"sections": [{"key": "general|tech|ai|vc", "items": [{"id": int, "headline": str, "summary": str}]}], "weather_note": str}`.
     Instruct: pick 3 items per section (2 to 4 allowed), prefer important and non-duplicate stories,
     Korean output, headline at most 28 Korean characters, summary at most 45, use only facts in the
     given text, `weather_note` one short practical line (umbrella, cold, etc.) from the weather numbers given.
   - Validate the response: unknown ids dropped, lengths truncated with an ellipsis if over limit.
     Source name comes from our own candidate data, not the model.
   - On any failure (non-zero exit, timeout, `is_error`, invalid JSON, empty sections): fall back to
     raw titles (first 3 per section, truncated) and set status `degraded`. Log the reason to stderr.
4. Render with Pillow, 8-bit grayscale `L`, 1072x1448, white background:
   - Header: Korean date with weekday (e.g. `12월 16일 화요일`) large, generation time `06:41 업데이트` small on the right.
   - Weather block: big current temperature, condition word, `최고 X° / 최저 Y°`, `강수 Z%`, `weather_note`,
     and an hourly strip (every 3 hours from 06 to 24: hour, temp, precip %) as text in columns.
   - Four sections with a bold section label (`종합`, `Tech`, `AI`, `VC`), then items:
     headline bold, summary regular on the next line, source name small at line end.
     Wrap by measured pixel width, at most 2 lines for headline and 2 for summary.
   - Content must fit: if the total height overflows, drop items from the end of the longest
     section first, keeping at least 2 per section. Never draw past the bottom margin.
   - `degraded` status shows a small `요약 실패: 원문 제목` marker near the header.
   - Font: AppleSDGothicNeo.ttc, pick faces by index for regular and bold. Font path overridable by env `EINK_FONT`.
5. Write `meta.json` per the architecture contract (`date` and `generated_at` in Asia/Seoul).
   Write both files atomically (temp file then rename).
6. `generator/requirements.txt` with Pillow only. `generator/README.md` with setup (venv) and run commands, short.
7. Tests in `generator/tests/` with `unittest`, no network:
   - feed parsing for RSS 2.0 and Atom samples (fixtures in `tests/fixtures/`)
   - LLM response validation and fallback (feed a fake runner, no subprocess)
   - `--fake` run produces a 1072x1448 `L` PNG and a valid `meta.json`; overflow input with long
     texts still fits (assert nothing drawn in the bottom margin rows)

## Non-goals

- Publishing, git, launchd (T002). Android (T003).
- Any configuration UI, multiple cities, caching layers, retries beyond one feed fetch attempt.
- Third-party packages other than Pillow (no feedparser, no requests).

## Acceptance criteria

- [ ] `python3 -m eink_morning --fake --out /tmp/x` writes a valid PNG and meta.json.
- [ ] A real run (`python3 -m eink_morning --out <dir>`) on this Mac produces a PNG with all four
      sections filled from today's feeds and status `ok`; with `CLAUDE_BIN=/usr/bin/false` it produces status `degraded` with raw titles.
- [ ] Unit tests pass.
- [ ] Text in the image is legible at the sizes above and nothing overlaps or is cut at the edges
      (Claude will inspect the PNG).
- [ ] No personal data in the image or meta.json.

## Required checks

- `cd generator && python3 -m venv .venv && .venv/bin/pip install -r requirements.txt`
- `cd generator && .venv/bin/python -m unittest discover -s tests -v`
- `cd generator && .venv/bin/python -m eink_morning --fake --out out-fake`
- `cd generator && .venv/bin/python -m eink_morning --out out` (real run, needs network and claude; report time taken)
- `cd generator && CLAUDE_BIN=/usr/bin/false .venv/bin/python -m eink_morning --out out-degraded`

## Expected output

`generator/eink_morning/*`, `generator/tests/*`, `generator/requirements.txt`, `generator/README.md`,
`generator/.gitignore` (venv and out dirs), and `.ai/handoffs/T001-handoff.md`.
Leave the rendered PNGs in `generator/out*` for review.

## Change 2 (user request 2026-12-15): show each story's publish time

Status: accepted

- Keep the feed item's parsed publish time on the candidate and carry it to the rendered story.
  The LLM never sees or returns it: map it back by candidate id after validation (fallback path too).
- Render it next to the source on the right of the summary line: `연합뉴스 · 12/15 17:20`.
  Format `MM/DD HH:mm`, converted to Asia/Seoul, zero-padded, 24-hour.
- Undated items show the source only. Do not invent a time.
- Keep the right column from colliding with the summary text (the existing width budget must
  include the longer label; truncate the summary, not the label).
- Tests: date carried through by id (including fallback), KST conversion from a UTC feed date,
  undated item renders source only. Regenerate `generator/out-fake/` and do one live run to `generator/out/`.
