# Decisions

## 2026-12-15 Sleep-screen image as the display surface
- Decision: show the dashboard as the Onyx sleep-screen image, not an always-on app.
- Reason: e-ink holds an image with no power. An always-on app keeps Android and Wi-Fi awake and drains a 1500 mAh battery in a day or two. TRMNL's own Android client notes FLAG_KEEP_SCREEN_ON does not work on e-ink tablets.
- Consequence: the app must wake and re-lock the device after swapping the file (verified that only a sleep transition redraws it).

## 2026-12-15 Generate on the Mac with Claude Code headless
- Decision: summarization runs `claude -p` on a Mac, using the existing Claude Code login. No API key.
- Alternatives: GitHub Actions with an Anthropic API key.
- Consequence: if the Mac is off, the device shows yesterday's image. The image shows its generation time so staleness is visible.

## 2026-12-15 Publish through GitHub Pages, not LAN
- Decision: push the PNG to the public `gh-pages` branch of `jb-oh/eink-morning`; the device downloads from Pages.
- Reason: no dependence on adb or a LAN server.
- Consequence: image content is public. No personal data in it. gh-pages is force-pushed as one orphan commit to keep history small.

## 2026-12-15 Claude returns JSON only, Python renders
- Decision: the model selects and summarizes; Pillow renders a fixed layout.
- Reason: identical layout every day, deterministic tests, the model cannot break the image.

## 2026-12-15 Minimal headless flags
- Decision: `--model sonnet --tools "" --setting-sources "" --strict-mcp-config --disable-slash-commands --no-session-persistence`.
- Reason: measured cost per small call dropped from about $0.66 to $0.015 by not loading global plugins, skills and MCP servers.

## 2026-12-15: in-app dashboard viewer instead of relying on the sleep screen redraw (Claude decided)

Onyx blocks every app path that wakes the screen from sleep (wake lock wakeup rejected, background
activity start refused). The 07:00 download works while asleep, but the sleep image cannot be redrawn.
So the app gets a full-screen dashboard viewer. While charging it keeps the screen on, so the 07:00
update appears without touching the device. On battery the device sleeps normally, and one power-key
press shows the fresh image. The sleep-screen file is still replaced so the next sleep shows the latest image.

## 2026-12-15: user request, sections and label

종합 section removed. Tech shows 4 stories, mostly Hacker News and GeekNews (up to 3 each, other tech feeds at most 1).
5 would overflow the 1448 px height by one item, so 4 (Claude decided). Story label is `source · MM/DD`, date only.

## 2026-12-15: user request, no label, World replaces VC

No source or date label on stories; headlines use the full width. VC section removed. New World section (3 stories)
from foreign outlets covering macroeconomy and international relations: FT Global Economy, FT World, NYT Economy,
BBC World, Foreign Policy (Claude picked these after checking each feed answers with recent items).

## 2026-12-15: settings screen redesign (user request)

MainActivity redone for e-ink: title with 닫기, large last-update time with result and published date, ruled rows
(매일 갱신 with 변경, 다음 갱신, 저장소 권한, 기기 관리자 with an action only when missing), one black 지금 갱신 button
that shows 갱신 중… until the run records. No ripple. Fits one Poke 3 screen without scrolling (checked on device).

## 2026-12-15: swipe to leave the dashboard (user request)

A swipe of 80 dp or more in any direction calls `moveTaskToBack(true)`, returning to the screen that was open
before the dashboard (normally the Onyx launcher), like swiping away the Onyx sleep screen. A HOME intent was
rejected: another app on top of the launcher task can open instead.
Long-press still opens settings. Tested on device.

## 2026-12-15: Fold lock screen will be a separate app

Same repo, separate Android module. The Poke app is shaped by Onyx workarounds (targetSdk 28, Wi-Fi enable,
device admin, sdcard path); the phone needs current SDK, WallpaperManager FLAG_LOCK and hourly background work.

## 2026-12-16: morning refresh fix and sleep-screen redraw over loopback adb (user report)

Report: the 07:00 update did not show until the screen was turned on. Two causes, both checked on device.

1. The run held only a screen wake lock. While the device dozes, Android 10 does not let a screen wake lock
   keep the CPU running, and Onyx rejects the wakeup. The 07:00 alarm fired on time, but the run stalled 5 to 8
   minutes, passed its 110 s deadline and ended `http_error`. Fix: a partial wake lock taken in `AlarmReceiver`
   (handoff) and held by `RefreshService` for the whole run. Retested asleep on battery: alarm 15:00:00.8,
   done 15:00:07.9.
2. The sleep screen is drawn only at the sleep transition, and Onyx rejects every app wakeup. A shell-uid key
   event is not rejected (verified: `input keyevent 224` wakes from Dozing, `223` sleeps and Onyx re-reads the
   file). An overnight keep-awake mode was built, tested
   and dropped the same day in favor of this. Decision (no root): the app connects to its own adbd at
   127.0.0.1:5555 (`adb tcpip 5555`, lost on reboot) and sends wake, 2 s, sleep after a morning run that replaced
   the image while asleep. Cost: after a reboot the Poke needs one USB `adb tcpip 5555` from a computer. T013.

## 2026-12-17: four refreshes a day instead of one (user request)

갱신 시점을 하루 네 번으로 바꾼다. Mac은 launchd로 00:00, 06:00, 12:00, 18:00 KST에 렌더링하고
발행한다(StartCalendarInterval을 네 항목 배열로). Poke 앱은 같은 네 슬롯을 따르되 각 20분 뒤
(00:20, 06:20, 12:20, 18:20 기기 로컬시)에 깨어나 받아간다. 20분은 Mac이 렌더링과 발행을
끝낼 여유로, 기존 06:40 발행 / 07:00 수신과 같은 간격을 그대로 쓴 값이다. Claude가 정한 간격이니
정확히 정시에 받길 원하면 바꿀 수 있다.

슬롯 네 개는 앱 코드에 고정 상수로 둔다. 기존의 "매일 갱신 시각 1개 + 타임피커로 변경" 모델은
없앤다(개인용, 작게 유지). 재시도는 그대로: 실패나 '오늘 게시분 아님'이면 30분 뒤 재시도, 최대 3회,
단 다음 슬롯을 넘지 않는다("다음 날" 대신 "다음 슬롯"으로 일반화). 재시도 상태(attempt)는 날짜가 아니라
슬롯 기준으로 key를 잡아 슬롯끼리 서로 간섭하지 않게 한다.

게시 신선도 판정(isPublishedToday)은 날짜 기준 그대로 둔다. 20분 간격이면 발행이 거의 항상 끝나 있어
슬롯별 generated_at 비교까지는 넣지 않는다(자정 넘김 실패는 날짜 기준으로 잡힌다). 필요해지면 그때 추가.

Kindle(eink-morning/kindle)은 손대지 않는다. dashd가 깨어날 때 6시간 스로틀로 받으므로 6시간 간격
발행과 자연히 맞는다. 사용자 요청은 Poke였다.
