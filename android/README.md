# Android 앱

Poke 3 Android 10용 `app.einkmorning` 디버그 앱

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
```

SDK는 `ANDROID_HOME` 또는 로컬 `local.properties`의 `sdk.dir`로 지정한다.
APK 경로: `app/build/outputs/apk/debug/app-debug.apk`
공개 주소는 `-PdashboardBaseUrl=https://example.org/dashboard/`로 빌드 시 변경할 수 있다.

- 앱을 열면 `/sdcard/Pictures/dashboard/dashboard.png`를 흰 배경의 전체 화면에 비율을 유지해 표시한다.
  상태 표시줄과 탐색 막대는 숨긴다. 화면 어디든 길게 누르면 기존 설정 화면이 열린다.
- 이미지가 없으면 `대시보드가 아직 없습니다. 길게 눌러 설정을 여세요`를 표시한다.
  저장소 권한은 설정 화면을 처음 열 때 요청한다.
- 화면으로 돌아오거나 PNG가 교체되면 백그라운드에서 디코딩해 다시 표시한다.
  디렉터리의 `MOVED_TO`와 `CLOSE_WRITE`를 감시하며 `.dashboard.tmp`는 무시한다.
- 대시보드 화면을 보고 있는 동안 전원이 연결되어 있으면 화면을 켜 둔다.
  전원을 빼거나 설정 화면 등으로 이동하면 화면 유지 플래그를 해제한다.
  배터리 사용 중에는 Onyx의 정상 절전이 적용되고, 전원 키로 깨우면 최신 이미지를 표시한다.
- 기본 갱신 시각은 기기 현지 시간 07:00이다. 게시일은 항상 `Asia/Seoul` 기준이다.
- 실패 또는 이전 게시일이면 30분 후 재시도한다. 같은 현지 날짜에 자동 재시도는 최대 3회이며 자정을 넘기지 않는다.
- 실행 시작 시 실패 대비 알람을 먼저 저장한다. 프로세스가 종료되어도 재시도 예약이 남는다.
- 부팅, 앱 교체, 시각 및 시간대 변경 시 저장된 상태로 알람을 다시 설정한다.
- 실행 전 화면이 꺼져 있었다면 결과와 무관하게 잠근다. 화면이 켜져 있었다면 잠그지 않는다.
  이전 게시일 이미지도 검증 후 적용하지만 재시도한다.
- Wi-Fi가 꺼져 있으면 켜기를 요청하고 결과를 실행 로그에 남긴다. 앱은 Wi-Fi를 다시 끄지 않는다.
  라디오 제어를 위해 target SDK는 28이며, 실행 가능한 기기는 Android 10 이상이다.
- 60초 동안 검증된 네트워크를 기다린다. HTTP 연결 및 읽기 제한은 각각 최대 20초이다.
  다운로드는 110초에 중단한다. 잠금이 필요하면 2초 대기 후 잠그고 wake lock을 해제한다.
  화면 wake lock에는 별도로 120초 제한을 둔다.
- 임시 파일은 `/sdcard/Pictures/dashboard/.dashboard.tmp`이다.
  기록된 바이트를 검증한 뒤 같은 폴더의 `dashboard.png`로 이름을 바꾼다.
- 실행 결과는 앱 화면과 앱 내부 `files/run.log`에 저장한다. 로그는 최근 200줄만 보관한다.

설치는 Claude가 수행한다. 저장소 쓰기 권한, 기기 관리자 활성화, Onyx의 백그라운드 유지 설정과
deviceidle whitelist가 필요하다. 기기 관리자가 비활성이면 상태에 기록하고 자동 절전을 기다린다.
이 펌웨어는 앱의 화면 깨우기를 차단한다. 백그라운드 Activity 깨우기 실험과 오버레이 권한은 제거했다.
수면 이미지 파일은 계속 교체하지만, 잠든 화면에서 즉시 다시 그려진다고 가정하지 않는다.
디바이스 설치 및 Onyx 화면 갱신 검증은 이 태스크에 포함하지 않는다.
