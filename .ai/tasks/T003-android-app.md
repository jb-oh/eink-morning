# T003: Android app for the Poke 3

Status: accepted
Owner: codex
Depends on: None (uses the public file contract only)

## Objective

A sideloaded Kotlin app `app.einkmorning` in `android/` that, every morning, downloads the
dashboard PNG, swaps it into the Onyx sleep-screen file and re-locks the device so the new image shows.

## Why

The Onyx sleep screen only redraws on a sleep transition. Without this app the published image
never reaches the screen.

## Context

- Read `.ai/context/environment.md` (Poke 3 section) and `.ai/context/architecture.md` (flow, meta.json contract).
- Device is Android 10 (API 29), no root, Onyx firmware with aggressive background killing.
  The user will enable Onyx "Stay active in the background" for this app and Claude will add it to
  the deviceidle whitelist with adb. Still, design for the process being killed between runs:
  all scheduling state must survive process death and reboot.
- Target file: `/sdcard/Pictures/dashboard/dashboard.png`. It exists already and was created by
  the adb shell user (`rw-rw---- root:sdcard_rw`). Use `targetSdk 29` with
  `android:requestLegacyExternalStorage="true"` and `WRITE_EXTERNAL_STORAGE` (Claude grants it with
  `pm grant`), and plain `java.io.File` writes. Replace atomically: write `.dashboard.tmp` in the
  same folder (leading dot so the media scanner and Onyx ignore it), validate, then `renameTo`.
- On sleep, Wi-Fi is off. Turning the screen on makes Onyx reconnect. So the run must wake the
  screen first, then wait for a validated network.
- Waking: `PowerManager` wake lock `SCREEN_BRIGHT_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP` (deprecated but
  effective on API 29) held only for the run, with a hard timeout.
- Re-locking: `DevicePolicyManager.lockNow()` with a `DeviceAdminReceiver` declaring `force-lock`.
  Claude activates it via `adb shell dpm set-active-admin`. If admin is not active, release the wake
  lock and let auto-sleep happen; record that in status.
- Base URL `https://jb-oh.github.io/eink-morning/` from a `BuildConfig` field set in Gradle
  (overridable with a Gradle property `dashboardBaseUrl`). Add a cache-busting query (`?t=<epoch>`).
- Build setup: copy the Gradle wrapper from `~/repo/hotspot-relay/android` and use the same
  AGP/Kotlin/Compose versions (see environment.md). Java 21 is available.

## Relevant files

- `android/` : empty, create a single-module project (`:app`).
- `~/repo/hotspot-relay/android` : reference for wrapper, version catalog, Gradle setup. Read only.

## Implementation requirements

1. Scheduling
   - `AlarmManager.setAlarmClock` for the next 07:00 local time (time stored in prefs, default 07:00).
   - Receivers for the alarm, `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED` that (re)schedule.
   - After a run: if it failed or `meta.json` `date` is not today (Asia/Seoul), schedule a retry
     30 minutes later, at most 3 retries per morning; otherwise schedule tomorrow's 07:00.
   - Pure Kotlin function for "next trigger time" (input: now, configured time, attempt state) with unit tests.
2. Run (foreground service started from the alarm receiver, type `dataSync`, notification channel low importance)
   - Acquire screen wake lock (timeout 120 s).
   - Wait up to 60 s for a validated internet network (`ConnectivityManager` callback).
   - GET `meta.json` then `dashboard.png` with `HttpURLConnection`, 20 s timeouts.
   - Validate PNG: decodes with `BitmapFactory` bounds-only, width 1072 and height 1448, size under 5 MB.
   - Atomic replace as described. Never leave a partial file at the target path.
   - If anything changed, call `lockNow()` (when admin active) after a 2 s pause, then release the wake lock.
     If nothing changed (same bytes as current file), skip the lock step.
   - Always release the wake lock and stop the service, including on exceptions and timeouts.
3. Status
   - Persist last run: time, result (`updated`, `unchanged`, `stale`, `no_network`, `http_error`, `invalid_image`, `write_error`), meta date, and next scheduled time.
   - Append one line per run to `files/run.log` (cap 200 lines) for adb inspection.
4. UI (single Compose activity, e-ink friendly: black on white, no animations, large text)
   - Shows: last run status, published date, next run time, device-admin state, storage-permission state.
   - Buttons: `지금 갱신` (runs the same service now), `시간 변경` (time picker, reschedules),
     `기기 관리자 켜기` (standard add-admin intent).
   - Korean labels.
5. Manifest: permissions INTERNET, ACCESS_NETWORK_STATE, WAKE_LOCK, RECEIVE_BOOT_COMPLETED,
   FOREGROUND_SERVICE, WRITE_EXTERNAL_STORAGE (maxSdkVersion not set). `minSdk 29`, `targetSdk 29`, compileSdk per reference.
6. Unit tests (JVM) for scheduling math and meta.json date check. No instrumentation tests.

## Non-goals

- No Play Store readiness (release signing, Play target SDK policy). Debug build is the deliverable.
- No image rendering, no content parsing beyond meta.json.
- No settings beyond the run time. No multiple URLs.
- Do not touch the device. Claude installs and tests on the Poke 3.

## Acceptance criteria

- [ ] `./gradlew :app:assembleDebug` succeeds and `./gradlew :app:testDebugUnitTest` passes.
- [ ] Scheduling unit tests cover: before 07:00, after 07:00, retry within morning, retry cap reached, stale date.
- [ ] Code path from alarm to `lockNow()` releases the wake lock on every exit path (review).
- [ ] Target file is only ever replaced by rename of a validated temp file (review).
- [ ] No hard-coded personal data besides the public base URL.

## Required checks

- `cd android && ./gradlew :app:assembleDebug`
- `cd android && ./gradlew :app:testDebugUnitTest`
- `cd android && ./gradlew :app:lintDebug` (report results; non-fatal findings are fine to list)

## Expected output

`android/` project (wrapper, settings, version catalog, `:app` sources and tests, `.gitignore`),
APK at `android/app/build/outputs/apk/debug/app-debug.apk`, and `.ai/handoffs/T003-handoff.md`.

## Correction 2 (device test 2026-12-15 17:50/17:55): screen wake from doze

Status: superseded

Device result: alarm fires on time while dozing, Wi-Fi enable works, download and file replace work.
But the screen never wakes, so Onyx never redraws the sleep image:
`PowerManagerService: wakeUpNoUpdateLocked: !!!rejected!!! uid=10070, mWakefulness=3, reason=WAKE_REASON_APPLICATION, details= einkmorning:refresh`.
Onyx rejects app wake-lock wakeups while dozing. `lockNow()` on a dozing device then does nothing.
Onyx's screensaver clock refresh does not re-read the image either (tested, reverted).

Experiment to implement:
- Add `WakeActivity`: no UI content (plain white or transparent), `setShowWhenLocked(true)`, `setTurnScreenOn(true)`,
  `FLAG_KEEP_SCREEN_ON`, excluded from recents, its own task affinity, no animation.
- When a run starts with the screen not interactive, start `WakeActivity` right away (before the Wi-Fi/network wait).
  Declare `SYSTEM_ALERT_WINDOW` so Android 10 allows the background activity start (Claude grants the appop by adb).
- Log in the run note whether the screen became interactive within 5 s (`wake=activity_ok` or `wake=activity_failed`).
- At the end of the run: finish `WakeActivity`, then the existing 2 s pause and `lockNow()`.
  The watchdog path must also finish it.
- Keep the existing wake lock as is. Manual runs (screen already on) do not start `WakeActivity`.
- Checks: assembleDebug, testDebugUnitTest, lintDebug. Add a 'Correction 2' section to the handoff.
