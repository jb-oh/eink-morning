# Plan

## Tasks

| Task | What | Depends | Status |
|---|---|---|---|
| T001 | generator: collect, summarize, render | - | ready |
| T002 | publish to gh-pages + launchd schedule | T001 | pending |
| T003 | Android app on the Poke 3 | - | ready |

T001 and T003 touch disjoint folders and run in parallel.

## After tasks (Claude)

1. Review each diff and the rendered PNGs.
2. Run publish once for real, enable Pages on `gh-pages`, confirm the public URL serves the PNG.
3. Install the APK on the Poke 3, grant storage permission, activate device admin, add to deviceidle
   whitelist, turn on Onyx "Stay active in the background" for the app.
4. Device test: `지금 갱신` with the device asleep afterwards, confirm sleep screen shows the dashboard.
   Then a scheduled run (set time a few minutes ahead) with the device asleep.
5. Install the LaunchAgent.

## Risks

- `lockNow()` may not trigger the same Onyx redraw path as the power key. Fallback: shell-free
  alternatives are limited, so verify early on the device.
- Onyx may kill the alarm receiver despite whitelisting. Check logcat on the first scheduled run.
- Feeds change or block. The generator degrades per feed.
