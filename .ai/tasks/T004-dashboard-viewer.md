# T004: Full-screen dashboard viewer in the app

Status: accepted
Owner: codex
Depends on: T003

## Why

Read the last bullets of `.ai/context/environment.md` and the 2026-12-15 entry in `.ai/decisions.md`.
On the Poke 3 no app path can wake the screen from sleep, so the sleep image is never redrawn at 07:00.

## Objective

Add `DashboardActivity`, a full-screen viewer of `/sdcard/Pictures/dashboard/dashboard.png`, and make it the
launcher entry. The existing `MainActivity` stays as the settings screen.

## Requirements

1. `DashboardActivity` shows the PNG fit to the screen (1072x1448), white background, immersive
   (status and navigation bars hidden). Exported LAUNCHER/MAIN moves here. `MainActivity` stays, not a launcher entry.
2. Long-press anywhere opens `MainActivity`. If the file is missing, show one centered Korean line
   `대시보드가 아직 없습니다. 길게 눌러 설정을 여세요` instead of the image.
3. Reload the image in `onResume`, and while resumed whenever the file is replaced (FileObserver on the
   directory for MOVED_TO / CLOSE_WRITE of `dashboard.png`; RefreshService writes `.dashboard.tmp` then renames).
   Decode off the main thread. Ignore the temp file.
4. Keep the screen on only while charging: while resumed, track ACTION_BATTERY_CHANGED; plugged != 0 sets
   FLAG_KEEP_SCREEN_ON, unplugged clears it. On battery the normal Onyx sleep applies.
5. RefreshService lock policy simplifies: only a run that started with the screen NOT interactive calls `lockNow()`
   at the end (unchanged). A run that started interactive never locks (the viewer shows the new image live,
   and a manual run should not put the device to sleep).
6. Remove the failed `WakeActivity` experiment completely: the activity, its theme, the manifest entry,
   the `SYSTEM_ALERT_WINDOW` permission, and the `wake=` note. Keep the Wi-Fi enable logic.
7. Update `android/README.md` for the new flow.

## Non-goals

No Onyx SDK, no new third-party libraries, no generator or launchd changes, no commits.

## Checks

`cd android && ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`. Add or adjust unit tests
for any pure logic you extract (for example the keep-screen-on decision). Write `.ai/handoffs/T004-handoff.md`.
