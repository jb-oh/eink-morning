# Requirements

## Objective

Every morning the Poke 3 sleep screen shows a fresh dashboard: Seoul weather plus short Korean
summaries of news in four areas. Reading it costs no extra battery during the day.

## Functional

1. Content
   - Header: date (Korean, with weekday) and the time the image was generated.
   - Weather for Seoul: current temperature, today's high and low, precipitation probability,
     a one-word condition, and a compact hourly outlook for the day.
   - News sections, in this order: Tech (4, mostly Hacker News and GeekNews), AI (3), World (3, foreign outlets: macroeconomy and international relations). 종합 and VC removed 2026-12-15 at the user's request. Each item is a short
     Korean headline plus a one-line Korean summary. No source or date label (user request 2026-12-15).
   - Summaries come only from the collected feed text. No invented facts.
2. Generation (Mac)
   - Runs daily at 06:40 KST via launchd. If the Mac was asleep, it runs when it wakes.
   - Summarization uses Claude Code headless (`claude -p`) with the user's existing login.
     No Anthropic API key.
   - Output: `dashboard.png` (1072x1448, 8-bit grayscale) and `meta.json` (generation time and status).
   - Publishes both to the `gh-pages` branch of the GitHub repo `eink-morning` (public Pages).
   - If summarization fails, still publish an image with weather and raw headlines.
3. Device (Poke 3)
   - At 07:00 local time: wake the screen, wait for Wi-Fi, download `dashboard.png`, replace
     `/sdcard/Pictures/dashboard/dashboard.png` atomically, then lock the device so Onyx
     redraws the sleep screen with the new file.
   - Retry later the same morning if the download fails or the published image is not from today.
   - Manual "refresh now" in the app.
   - Survives reboot (reschedules itself).

## Non-functional

- No root. Android 10 (API 29). Everything must work on the stock Onyx 3.5 firmware.
- Image must read well on e-ink: high contrast, no thin gray text, large type.
- Low battery cost: the device is awake for well under a minute per day for this.

## Exclusions

- No calendar, email or other personal data in the image (it is public).
- No Play Store release. The app is installed with adb.

## Acceptance (whole project)

- After the 07:00 run, the sleep screen shows today's dashboard without the user touching the device.
- A failed news step still yields a dashboard with weather and headlines.
