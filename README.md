# eink-morning

Onyx Boox Poke 3의 잠금 화면에 서울 날씨와 한국어 뉴스 요약을 표시합니다.
Mac이 매일 이미지를 만들고, Android 앱이 내려받아 절전 화면을 갱신합니다.

- `generator/`: 날씨·RSS 수집, 기존 Claude Code 로그인으로 요약, 1072×1448 흑백 PNG 생성
- `launchd/`: 매일 06:40에 생성 후 `origin`의 `gh-pages` 브랜치로 게시
- `android/`: 매일 07:00에 이미지 다운로드, 파일 교체 후 화면 잠금

`dashboard.png`와 `meta.json`은 공개됩니다. 개인정보를 넣지 마세요.

## Mac 설정

Python 3.12, 로그인된 Claude Code(`~/.local/bin/claude`), Git과 `gh`가 필요합니다.
`origin`의 HTTPS 인증과 Git `user.name`·`user.email` 설정을 먼저 확인하세요.

저장소 루트에서 실행합니다.

```sh
python3.12 -m venv generator/.venv
generator/.venv/bin/pip install -r generator/requirements.txt
launchd/install.sh
```

Mac 시스템 시간대를 `Asia/Seoul`로 설정해야 06:40 KST에 실행됩니다.
설치 직후에는 실행하지 않습니다. 잠든 동안 놓친 일정은 깨어날 때 한 번 실행합니다.
GitHub 저장소의 Pages 설정에서 `gh-pages` 브랜치의 루트를 게시 소스로 선택하세요.
게시할 때마다 네 파일만 담은 새 루트 커밋으로 `gh-pages`를 교체합니다.
현재 작업 브랜치와 인덱스는 수정하지 않습니다.

## 한 번 실행과 확인

```sh
# 실제 생성 및 게시
launchd/run-daily.sh

# 네트워크 없이 예제 생성 및 게시 커밋 확인 (푸시하지 않음)
(cd generator && .venv/bin/python -m eink_morning --fake --out out-fake)
launchd/publish.sh --dry-run generator/out-fake

# 일정 해제 (로그 보존)
launchd/uninstall.sh
```

실행 로그는 `~/Library/Logs/eink-morning/run.log`에 시각과 함께 쌓입니다.
launchd의 표준 출력·오류는 같은 폴더의 `stdout.log`·`stderr.log`에 남습니다.
중복 실행은 잠금 디렉터리로 건너뜁니다. 강제 종료로 잠금이 남으면 실행 중인 작업이 없는지
확인한 뒤 `~/Library/Logs/eink-morning/run.lock`을 `rmdir`로 지우세요.

## Poke 3 앱 설치

Android SDK와 Java 21을 준비합니다. Pages 기본 주소를 `DASHBOARD_BASE_URL`에 지정하세요.
주소 끝에는 `/`를 붙입니다.

```sh
cd android
./gradlew assembleDebug -PdashboardBaseUrl="$DASHBOARD_BASE_URL"
adb devices
# 목록에서 확인한 Poke 3 serial을 DEVICE_SERIAL에 지정한 뒤 실행
adb -s "$DEVICE_SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
```

앱을 열고 저장소 권한과 기기 관리자 권한을 허용합니다.
Onyx 앱 최적화의 기타 설정에서 백그라운드 활동 유지를 켜세요.
Onyx 절전 화면은 `/sdcard/Pictures/dashboard/dashboard.png` 한 장으로 설정합니다.
`지금 갱신`으로 첫 이미지를 내려받으세요. 기기의 시간대도 서울로 맞추세요.
자세한 생성기 옵션은 [generator/README.md](generator/README.md)를 참고하세요.
