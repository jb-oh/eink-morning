# T003 Handoff

Status: implemented

## Summary

Implemented the single-module Kotlin/Compose Android app `app.einkmorning` in `android/`.
It schedules a daily alarm, wakes the screen, waits for validated internet, downloads and
validates the public dashboard, atomically replaces the Onyx image, and locks when admin is active.
It persists scheduling/status state, limits automatic retries, and exposes the required Korean UI.

Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`

No changes were made to `generator/`, shared requirements, architecture, task state, or the reference project.
No device commands, commits, or pushes were performed.

## Files changed

- `android/gradlew`, `android/gradle/wrapper/*`
  - Wrapper copied from the reference project and verified byte-for-byte identical.
- `android/settings.gradle.kts`, `android/build.gradle.kts`, `android/gradle.properties`,
  `android/gradle/libs.versions.toml`, `android/app/build.gradle.kts`, `android/.gitignore`
  - Single `:app` project, reference dependency versions, compile SDK 37, min/target SDK 29,
    overridable `BuildConfig.DASHBOARD_BASE_URL`, Compose and JVM tests.
- `android/app/src/main/AndroidManifest.xml`, `android/app/src/main/res/*`
  - Required permissions, legacy storage, foreground service, receivers, force-lock policy,
    monochrome icon and light theme.
- `android/app/src/main/kotlin/app/einkmorning/Scheduling.kt`, `AlarmScheduler.kt`, `RunStore.kt`
  - Pure scheduling/date functions, alarm and lifecycle broadcasts, synchronous persisted state,
    last-run status, and a 200-line internal `files/run.log`.
- `android/app/src/main/kotlin/app/einkmorning/RefreshService.kt`, `DashboardAdminReceiver.kt`
  - Wake/network/download/validation/atomic replacement/lock flow with bounded execution and cleanup.
- `android/app/src/main/kotlin/app/einkmorning/MainActivity.kt`
  - Black-on-white Compose status screen, manual refresh, time picker, and standard add-admin intent.
    Requests storage permission on first opening if it has not already been granted.
- `android/app/src/test/kotlin/app/einkmorning/SchedulingTest.kt`
  - Nine JVM tests for scheduling and Seoul publication-date checks.
- `android/README.md`
  - Build commands, operational behavior, configuration and installation prerequisites.
- `.ai/handoffs/T003-handoff.md`
  - This handoff.

## Implementation notes

- Alarms follow the device's local configured time, default 07:00. Publication freshness always
  follows `Asia/Seoul`. A successful run schedules the following day.
- Failure/stale retries occur 30 minutes after completion, at most three automatic retries per
  local date. Retries do not cross midnight. Re-registering an alarm preserves its retry deadline;
  an overdue retry is scheduled one second ahead. Changing the configured time resets the attempt state.
- The service synchronously saves an anticipated failed attempt and arms recovery before waiting
  for network. Successful completion replaces that fallback schedule. Reboot, package replacement,
  clock and timezone broadcasts recompute alarms from persisted state.
- A low-importance `dataSync` foreground service holds a non-reference-counted screen wake lock
  with a 120-second hard timeout. Network validation waits at most 60 seconds. HTTP connect/read
  timeouts are each at most 20 seconds. A separate 110-second watchdog stops the service, cancels
  work, releases the wake lock and disconnects HTTP off the main thread.
- HTTP uses cache-busting timestamps and no-cache headers. Downloads are bounded to 64 KiB for
  metadata and strictly less than 5 MiB for the PNG. Only the metadata date is parsed/persisted.
- PNG signature, bounds-only decoding, MIME type and 1072x1448 dimensions are checked. Identical
  bytes skip replacement and locking. Changed bytes go to `.dashboard.tmp`, are synced and
  validated again from disk, then renamed over `dashboard.png`. The original target is never
  deleted or opened for writing. A guard prevents renaming after timeout/service completion.
- Changed images wait two seconds before `lockNow()`. Missing/revoked admin permission is recorded
  in status, and the device is left to auto-sleep. Stale images can be applied but still trigger retries.
- Final source review covered normal, unchanged, failure, cancellation, watchdog and `onDestroy`
  cleanup paths. Exception messages and arbitrary server content are excluded from status/logs.

## Validation

### Passed

- `cd android && ./gradlew :app:assembleDebug`: final build succeeded; debug APK exists (about 28 MiB).
- `cd android && ./gradlew :app:testDebugUnitTest`: final run passed all 9 tests, zero failures/errors/skips.
- `cd android && ./gradlew :app:lintDebug`: final run succeeded, 0 errors and 14 warnings.
  - 4 `ApplySharedPref`: synchronous commits deliberately persist state before suspension/process death.
  - 4 `UseKtx`: optional preference-edit style suggestions.
  - 5 dependency/tool update suggestions: reference versions deliberately retained.
  - 1 `ExpiredTargetSdkVersion`: required API 29 target, explicitly assigned warning severity.
- Final diff/source review: reviewed newly added project files, service cleanup and replacement paths;
  wrapper files matched the reference; source whitespace and prohibited punctuation checks passed.

### Failed

- Initial `cd android && ./gradlew :app:lintDebug`: failed on `ExpiredTargetSdkVersion` because the
  task explicitly requires target SDK 29. This was not pre-existing. Changed only that Play-policy
  diagnostic to warning severity, retained SDK 29, fixed the receiver action-validation warning,
  then reran all three required checks successfully.

### Not run

- Device/emulator installation, UI inspection, real network/file permission behavior, reboot delivery,
  and Onyx sleep-screen redraw: task explicitly prohibits touching devices; Claude owns installation
  and Poke 3 verification. No instrumentation tests were added.

## Acceptance criteria

- [x] `:app:assembleDebug` succeeds and `:app:testDebugUnitTest` passes.
- [x] Scheduling tests cover before/after 07:00, morning retry, retry cap and stale publication date.
- [x] Alarm-to-lock code path releases the wake lock on every reviewed exit path.
- [x] Target file is only replaced by rename of a validated same-directory temporary file.
- [x] No hard-coded personal data beyond the specified public base URL.

## Deviations

- No functional scope deviations. `ExpiredTargetSdkVersion` is configured as a warning because
  Play readiness is explicitly excluded and changing target SDK would violate the storage requirement.

## Risks / concerns

- Claude must confirm Onyx filesystem permissions, wake/reconnect/lock behavior, background survival,
  and alarm delivery on the Poke 3. Compilation and JVM tests do not establish firmware behavior.
- Force-stopping an Android package prevents normal scheduled execution until the app is reopened.
  Ordinary process death is handled by the pre-armed alarm and saved state.
- The reference Compose native library could not be stripped during the first debug build and was
  packaged intact. The build succeeded; release packaging is out of scope.

## Suggested shared-context updates

- Android implementation and the debug APK now exist. The public file contract is unchanged.
- Record Poke 3 installation/permission/background/wake-lock observations after Claude's device verification.

## Correction 1

Status: implemented

Read the new Poke 3 findings in `.ai/context/environment.md` before making this correction.
Claude's reported device test verified the original manual download/replace/lock/redraw flow.
The following changes supersede the original target SDK and re-lock descriptions above.

### Changes

- `android/app/build.gradle.kts`, `android/app/src/main/AndroidManifest.xml`
  - Changed only target SDK from 29 to 28. Min SDK remains 29 and compile SDK remains 37.
  - Added `ACCESS_WIFI_STATE` and `CHANGE_WIFI_STATE`.
  - Retained `requestLegacyExternalStorage` and the warning severity for `ExpiredTargetSdkVersion`.
  - Reviewed API/storage usage: API 29 calls remain available because the runtime minimum is 29;
    legacy external file access remains available with target 28. No other code branches depend
    on target SDK 29 behavior.
- `android/app/src/main/kotlin/app/einkmorning/RefreshService.kt`
  - Captures `PowerManager.isInteractive` before acquiring the screen wake lock.
  - Immediately after acquiring it, requests `setWifiEnabled(true)` if Wi-Fi is disabled.
    The request and whether it was accepted are included in the same run log line's note.
    Wi-Fi is never disabled by the app.
  - Centralized completion: a run that started with the screen off attempts to lock after
    every result, including unchanged, stale, all failure results, and the watchdog timeout.
    A run that started interactive locks only if the target image actually changed.
  - Marks image changes inside the rename guard, so a watchdog racing with completion still
    applies the correct manual-run lock rule. Validation and atomic replacement are unchanged.
  - Completion uses the main-thread handler for the two-second pause and `lockNow()`.
    The watchdog first prevents further writes, then cancels/disconnects download work.
    Coroutine cancellation and `onDestroy` leave the pending completion callback intact.
    That callback releases the wake lock and stops the service in `finally`, even if locking
    or status persistence throws. Download timeout remains 110 seconds, followed by the
    two-second lock pause when required; the independent wake-lock limit remains 120 seconds.
- `android/app/src/main/kotlin/app/einkmorning/RunStore.kt`,
  `android/app/src/test/kotlin/app/einkmorning/RunStoreTest.kt`
  - Added the exact regression: successful run today at 17:41, set time to 17:50 at 17:43,
    next alarm today at 17:50 with retry number zero.
  - The existing UI path already calls `RunStore.setTime`, which clears the old attempt before
    rescheduling. The test passes through that actual store path, so no scheduling behavior
    change was necessary. A small internal constructor permits an in-memory preferences
    substitute in the JVM test; the Android constructor and persistence behavior are unchanged.
- `android/README.md`
  - Updated only the descriptions affected by Wi-Fi enabling, the new lock policy and timeout cleanup.

### Validation

- Passed: `cd android && ./gradlew :app:assembleDebug`. Updated debug APK exists at
  `android/app/build/outputs/apk/debug/app-debug.apk`.
- Passed: `cd android && ./gradlew :app:testDebugUnitTest`. All 10 JVM tests passed,
  including the new time-change regression; zero failures, errors or skipped tests.
- Passed: `cd android && ./gradlew :app:lintDebug`. Zero errors, 14 warnings, with the same
  categories as the original final run (preferences, dependency updates and the intentional old target).
- Passed: packaged APK inspection with SDK `aapt dump badging`: package `app.einkmorning`,
  min SDK 29, target SDK 28, and both Wi-Fi permissions are present.
- Passed: final correction diff review, including main-thread normal/error/watchdog completion,
  lock policy, wake-lock cleanup and the unchanged validated rename path.
- Failed: none in this correction.
- Not run: correction APK installation or device/emulator verification. No device commands were issued.

Gradle emits a non-fatal warning for min SDK 29 being greater than target SDK 28 in both variants.
Both values follow the requested configuration. No additional warning suppression was added.
Claude still needs to verify radio enabling and the expanded re-lock policy on the Poke 3.
No files outside `android/` and this handoff were edited. No commits or pushes were performed.

## Correction 2

Status: implemented

Implemented only the screen-wake experiment specified at the end of T003. The new activity's
ability to wake the Onyx panel remains unverified until Claude's next Poke 3 test.

### Changes

- `android/app/src/main/kotlin/app/einkmorning/WakeActivity.kt`
  - Added a native activity with no content views and a plain white background.
  - Calls `setShowWhenLocked(true)` and `setTurnScreenOn(true)`, and sets `FLAG_KEEP_SCREEN_ON`.
  - Disables transitions on launch and removal. Completion clears the keep-screen-on flag
    and calls `finishAndRemoveTask()` to remove only the dedicated wake task.
  - Holds only a weak reference to the active instance. A main-thread request flag makes a
    delayed launch or process-recreated activity immediately close after its service run ends.
- `android/app/src/main/AndroidManifest.xml`, `android/app/src/main/res/values/styles.xml`
  - Declared `SYSTEM_ALERT_WINDOW` for the Android 10 background-activity-start experiment.
  - Registered a non-exported WakeActivity, excluded from recents, with its own
    `app.einkmorning.wake` task affinity and a white theme without window animations or a launch preview.
- `android/app/src/main/kotlin/app/einkmorning/RefreshService.kt`
  - Starts WakeActivity immediately after acquiring the existing wake lock only when the
    screen was not interactive at run start. Manual interactive runs do not start it.
  - Before enabling Wi-Fi or waiting for network, checks `PowerManager.isInteractive` at
    100 ms intervals for up to five seconds from the launch attempt. Persists
    `wake=activity_ok` or `wake=activity_failed` in the existing run note/log line.
    A blocked/failed launch does not prevent the existing Wi-Fi/download flow.
  - Keeps recovery scheduling before the first coroutine suspension.
  - The common completion path finishes the activity before the existing two-second pause
    and `lockNow()`. This includes watchdog, failure and service-destruction paths.
  - The original screen wake-lock flags and 120-second timeout, watchdog cancellation,
    wake-lock release, manual re-lock policy and validated atomic image replacement remain intact.

### Validation

- Passed: `cd android && ./gradlew :app:assembleDebug`. Updated APK exists at
  `android/app/build/outputs/apk/debug/app-debug.apk`.
- Passed: `cd android && ./gradlew :app:testDebugUnitTest`. All 10 tests passed,
  with zero failures, errors or skipped tests.
- Passed: `cd android && ./gradlew :app:lintDebug`. Zero errors, 14 warnings. Categories
  are unchanged: 4 `ApplySharedPref`, 4 `UseKtx`, 5 dependency/tool update suggestions,
  and the intentional `ExpiredTargetSdkVersion` warning.
- Passed: SDK `aapt dump xmltree` inspection of the built APK confirms the overlay permission,
  WakeActivity declaration, dedicated task affinity and exclusion from recents.
- Passed: final correction diff review, including conditional launch, five-second observation,
  delayed-launch cleanup, activity finish before the lock pause, and the watchdog cleanup path.
- Failed: none in this correction.
- Not run: installation, appop grants, emulator/device execution and Onyx wake/redraw verification.
  These remain Claude's device-test responsibility; no device commands were issued.

The existing non-fatal Gradle warning for min SDK 29 exceeding target SDK 28 remains unchanged.
Claude must grant the requested overlay appop before testing a background launch. Declaring the
permission alone does not establish that Onyx accepts this wake method.
No files outside the four listed Android files and this handoff were edited. `generator/` was
untouched. No commits or pushes were performed.
