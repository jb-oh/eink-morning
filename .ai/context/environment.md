# Environment

## Mac (generator host)

- MacBook Air M3, on AC, system sleep disabled (Amphetamine). launchd jobs run on schedule.
- Python 3.12 at `python3.12` (plain `python3` is 3.13). The job runs from the venv at `generator/.venv`.
- Korean font: `/System/Library/Fonts/AppleSDGothicNeo.ttc` (TTC, has Regular/Medium/Bold faces by index).
- Claude Code CLI: real binary at `~/.local/bin/claude` (the `claude` on an interactive PATH may be a terminal shim; launchd must use the real path).
- Headless call that keeps cost low (measured: about 45x cheaper than defaults because it skips the
  user's global plugins, skills and MCP servers):
  `claude -p --model sonnet --tools "" --setting-sources "" --strict-mcp-config --disable-slash-commands --no-session-persistence --output-format json --json-schema '<schema>' "<prompt>"`
  Read the result from the top-level `structured_output` field. `is_error` signals failure.
  Run it with stdin from `/dev/null` and cwd outside any repo.
- `gh` is logged in. Git over HTTPS.
- Android SDK at `~/Library/Android/sdk` (platforms 35/36/37, build-tools 34-36). Java 21.
  No global gradle: use the wrapper. Reference project with a working wrapper:
  `~/repo/hotspot-relay/android` (Gradle 9.7.1, AGP 9.3.2, Kotlin 2.4.10, Compose BOM 2026.08.00).

## RSS feeds (checked 2026-12-15, all returned items)

- Tech: https://news.hada.io/rss/news , https://hnrss.org/frontpage , https://feeds.feedburner.com/TechCrunch/ , https://www.bloter.net/rss/allArticle.xml
- AI: https://www.aitimes.com/rss/allArticle.xml , https://www.theverge.com/rss/ai-artificial-intelligence/index.xml , https://www.technologyreview.com/topic/artificial-intelligence/feed
- World: ft.com/global-economy?format=rss , ft.com/world?format=rss , rss.nytimes.com/services/xml/rss/nyt/Economy.xml , feeds.bbci.co.uk/news/world/rss.xml , foreignpolicy.com/feed/ (theguardian.com feeds return 403)
- Blocked from curl (403/429), do not use: techcrunch.com/feed and category feeds, venturebeat.com feeds.
- Send a browser-like User-Agent.

Weather: Open-Meteo forecast API, no key. Seoul 37.5665, 126.9780, timezone Asia/Seoul.

## Poke 3 (device)

- Android 10 (API 29), Onyx firmware 3.5 (2023-12-12), sdm660, 2 GB RAM, screen 1072x1448.
- adb over USB (serial varies, use `adb -s`). Wireless adb uses `adb tcpip` and is lost on reboot.
- Sleep screen: Onyx Screensaver app is set to the single image `/sdcard/Pictures/dashboard/dashboard.png`.
  Onyx reads that path at every sleep transition (`GetValidDreamImageRequest: getValidImage <path>` in logcat).
  Overwriting the file does not change an already-drawn sleep screen. Wake then sleep again redraws it (verified 2026-12-15).
- Power settings: auto sleep 5 min, power-off timeout Never, Wi-Fi disconnects immediately on sleep.
- Background: Onyx re-applies AppOps `RUN_ANY_IN_BACKGROUND` (uid mode) at every boot from the per-app
  Optimize → Others → "Stay active in the background" toggle. Changing AppOps with adb does not survive reboot.
- `svc power reboot` is ignored on this firmware. `adb reboot` works but skips the AppOps flush (run `cmd appops write-settings` first).
- Onyx resets `settings global ntp_server` at boot.

## Poke 3 findings from the first app test (2026-12-15)

- Onyx blocks `AlarmManager.set*` (`AlarmManager: ***** Do not allow [pkg] set`) and wake locks
  (`PowerManager: WakeLock tag:... is forbidden`) for any app whose Optimize → Others →
  "Stay active in the background" is OFF. With it ON, `setAlarmClock` registers normally.
  The deviceidle whitelist alone does not lift this. The app is now set ON.
- Sleep turns the Wi-Fi radio fully off (`Wi-Fi is disabled`, `wifi_on=0`). A power-key wake turns it
  back on and gets a validated network in about 8 s.
- After a reboot Wi-Fi stays off unless Onyx Power → "Always turn Wi-Fi on when the device boots up" is ON (it was OFF).
- Manual "지금 갱신" with the screen on: download, atomic replace and `lockNow()` all worked, and Onyx
  redrew the sleep screen from the new file (`getValidImage` in logcat right after the lock).
- `run-as app.einkmorning cat files/run.log` works for reading the run log.
- Alarm-driven run while dozing (17:50, 17:55): alarm fires, `setWifiEnabled(true)` from the app works
  (targetSdk 28), download and replace complete in about 10 s. But Onyx rejects the app's wake-lock wakeup
  (`wakeUpNoUpdateLocked: !!!rejected!!! ... mWakefulness=3, reason=WAKE_REASON_APPLICATION`),
  so the screen stays asleep and the sleep image is not redrawn.
- Screensaver "Clock Style: Digital Clock" redraws only the clock every refresh interval. It does not re-read
  the image file. Tested and set back to "No Clock".
- Background activity with `setTurnScreenOn` (SYSTEM_ALERT_WINDOW appop granted) is also blocked while dozing:
  `ActivityTaskManager: should not start activity while device is inactive`. Conclusion: on this firmware no
  app path can wake the screen from sleep. Only the power key does. Design changed (see decisions.md, T004).
- T004 viewer on device: launcher opens the full-screen dashboard; long-press opens settings. While plugged in
  the screen stays on and a 07:00 update appears live. Daily time is set back to 07:00.
- The SYSTEM_ALERT_WINDOW appop was granted only for the Correction 2 experiment and then reset to default.

- 2026-12-16: a `SCREEN_BRIGHT_WAKE_LOCK` does not hold the CPU while dozing. The 07:00 run stalled 5 to 8 min
  between alarm, service start and Wi-Fi. A `PARTIAL_WAKE_LOCK` fixes it (7 s run asleep on battery).
  Doze tests with USB attached can hide this: test unplugged.
- 2026-12-16: shell `input keyevent 224` wakes the Poke from Dozing (not rejected, reason WAKE_KEY); `223` puts it
  back to sleep and Onyx re-reads the sleep image. `adb tcpip 5555` turned on for T013 (adbd listens on all
  addresses, USB stays connected). Lost on reboot.
- 2026-12-16 (T013): the app's own adb key is authorized on the Poke (Always allow, fingerprint checked against
  `files/adbkey.pub`). Loopback adb redraw verified asleep: wake key 15:31:07.8, sleep redraw 15:31:10.5.

## Mac schedule

- LaunchAgent `app.einkmorning.generator` installed 2026-12-15, 06:40 daily. Log: `~/Library/Logs/eink-morning/run.log`.
  A kickstart run under launchd produced status ok and published gh-pages.
