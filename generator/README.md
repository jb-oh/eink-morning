# 아침 대시보드 생성기

Python 3.12와 macOS의 AppleSDGothicNeo.ttc를 사용합니다. 의존성은 Pillow뿐입니다.

```sh
cd generator
python3.12 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python -m eink_morning --fake --out out-fake
.venv/bin/python -m eink_morning
.venv/bin/python -m eink_morning --no-llm --out out-raw
.venv/bin/python -m unittest discover -s tests -v
```

기본 출력은 `generator/out/dashboard.png`와 `meta.json`입니다. 날짜와 시각은 서울 기준입니다.
`--fake`는 묶음 예제만 사용하며 네트워크와 Claude를 호출하지 않습니다.
`--no-llm`은 실제 날씨와 피드를 수집하고 원문 제목을 표시합니다.
요약을 생략하거나 요약에 실패하면 상태는 `degraded`입니다.
피드 하나의 실패는 다른 피드의 수집을 막지 않습니다. 수집 전체가 실패해도 안내 이미지를 만듭니다.

실제 요약은 기존 Claude Code 로그인과 `~/.local/bin/claude`를 사용합니다.
필요하면 `CLAUDE_BIN`으로 바이너리 위치를 지정합니다. 키를 저장할 필요는 없습니다.
빈 도구와 설정 소스, 엄격한 MCP 설정, 임시 작업 폴더로 한 번만 호출하며 제한 시간은 240초입니다.
`EINK_FONT`으로 같은 Regular(0)/Bold(6) 인덱스를 제공하는 TTC 글꼴을 지정할 수 있습니다.

글자는 줄이지 않고 먼저 가장 많은 기사가 있는 섹션의 마지막 기사를 제거합니다.
섹션당 두 기사까지 줄인 뒤에도 넘치면 요약을 한 줄로 제한합니다.
제목은 한 줄로 줄이고 출처와 발행 시각을 오른쪽에 같은 기준선으로 표시합니다.
요약은 전체 너비에서 최대 두 줄로 표시합니다.
이미지와 메타데이터는 공개되므로 개인 설정이나 로컬 경로를 넣지 않습니다.
