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

## 2026-12-18: 꺼져 있던 동안 놓친 갱신은 켜진 뒤 바로 따라잡는다 (사용자 보고)

보고: Poke 화면이 두 슬롯 동안 갱신되지 않았다. Mac 발행과 Pages는 정상이었다.
원인: Poke가 멈춰 강제 종료된 뒤 한동안 꺼져 있었다. 꺼진 기기에서는 알람이 울리지 않아 그 사이의
슬롯이 실행되지 않았고, 부팅 때의 재예약은 미래 슬롯만 잡았다. 이전 부팅의 커널 로그에는 패닉이나
워치독이 없었고, 이 앱의 마지막 실행은 멈춤보다 두 시간 넘게 앞서 정상 종료됐다.

수정: `nextTriggerTime`에서 마지막 시도의 슬롯이 현재 슬롯보다 오래됐으면 1분 뒤 실행을 잡는다.
다음 슬롯에 닿으면 다음 슬롯을 그대로 쓴다. 시도 기록이 없는 첫 설치는 예전처럼 다음 슬롯을 기다린다.
1분은 부팅 직후 Wi-Fi와 시스템이 자리 잡을 여유로 Claude가 정한 값이다.
기기 확인: 시도 기록을 이전 슬롯으로 되돌리고 업데이트 설치하자 조작 없이 약 90초 뒤 갱신이 돌았다.

남는 제약: 재부팅하면 adb TCP 모드가 꺼져 잠든 상태의 화면 다시 그리기는 `adb tcpip 5555`를 다시
실행할 때까지 동작하지 않는다. 그동안은 이미지 파일만 바뀌고, 다음에 잠들 때 새 이미지가 그려진다.

## 2026-12-18: Kindle 데몬은 깨어난 뒤 Wi-Fi를 기다리며 다시 시도한다 (사용자 보고)

원인: `dashd.sh`는 깨어남 이벤트 직후 한 번만 받았다. 그 시점에는 Wi-Fi가 아직 없어 1초 안에 실패했고
다음 깨어남까지 재시도가 없었다. 기기 로그에서 최근 네 번이 모두 그렇게 실패했고, 이전의 성공은
몇 초 안에 두 번 깨운 경우뿐이었다.

수정: 한 번 깨어날 때 5초 간격으로 최대 12번 시도한다(약 1분, Claude가 정한 값). 연달아 깨울 때 겹치지
않도록 `mkdir` 잠금을 두고, 데몬 시작 때 남은 잠금을 지운다. 가짜 curl로 재시도, 잠금, 전부 실패를 확인했다.
새 이미지는 받은 뒤 다음에 잠들 때부터 보인다는 점은 그대로다.
