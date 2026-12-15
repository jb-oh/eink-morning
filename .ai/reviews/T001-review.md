# T001 Review

Verdict: accepted (after Correction 1)

- Live render checked visually twice. Correction 1 fixed: section/item spacing, bold hourly values, source mix (international sources now appear), per-feed cap 25.
- Headless command uses the exact low-cost flags; prompt tells the model to ignore instructions inside feed text.
- Unit tests re-run by Claude: 20 pass.
- Note: default `python3` is 3.13; the venv uses `python3.12`. Recorded in environment.md.

## Change 2 (publish time)

Accepted after one layout correction: label `source · MM/DD HH:mm` sits right-aligned on the headline line, summary uses full width. Live render checked, 25 tests pass (re-run by Claude).
