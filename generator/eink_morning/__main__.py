"""Run with python -m eink_morning from generator/."""

import argparse
from datetime import datetime
import json
import os
from pathlib import Path
import sys
import tempfile

from PIL import Image

from .collect import collect_news, collect_weather
from .data import SECTIONS, Story, Weather, now_seoul
from .render import render
from .summarize import summarize


def fake_data():
    payload = json.loads(Path(__file__).with_name("fixture.json").read_text(encoding="utf-8"))
    weather = Weather(**payload["weather"])
    sections = {key: [Story(**{**item, "published_at": datetime.fromisoformat(item["published_at"]) if item.get("published_at") else None})
                      for item in payload["sections"][key]] for key in SECTIONS}
    return sections, weather, payload["weather_note"]


def write_outputs(image, out: Path, metadata: dict):
    out.mkdir(parents=True, exist_ok=True)
    # The Kindle's framework screensaver renderer expects the same PNG shape as
    # its stock sleep images: 8-bit indexed (palette), not grayscale. A 256-entry
    # palette keeps the bit depth at 8 and preserves every grey level.
    kindle = image.convert("P", palette=Image.ADAPTIVE, colors=256)
    savers = {
        "dashboard.png": lambda path: image.save(path, format="PNG"),
        "dashboard-kindle.png": lambda path: kindle.save(path, format="PNG"),
        "meta.json": lambda path: path.write_text(json.dumps(metadata, ensure_ascii=False) + "\n", encoding="utf-8"),
    }
    staged = []
    try:
        for name, save in savers.items():
            with tempfile.NamedTemporaryFile(dir=out, prefix="." + name, suffix=".tmp", delete=False) as temporary:
                path = Path(temporary.name)
            staged.append((path, out / name))
            save(path)
        # Stage all before replacing. Each published file is individually atomic.
        for source, destination in staged:
            os.replace(source, destination)
    finally:
        for source, _ in staged:
            source.unlink(missing_ok=True)


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description="서울 아침 날씨와 뉴스 대시보드")
    parser.add_argument("--out", type=Path, default=Path(__file__).resolve().parents[1] / "out")
    parser.add_argument("--fake", action="store_true", help="네트워크와 Claude 없이 예제 데이터 사용")
    parser.add_argument("--no-llm", action="store_true", help="실제 피드의 원문 제목 사용")
    args = parser.parse_args(argv)
    now = now_seoul()
    # An old output must never make a failed new generation look successful.
    previous_png = None
    try:
        destination = args.out / "dashboard.png"
        if destination.exists():
            previous_png = destination.stat().st_ino
        if args.fake:
            sections, weather, note = fake_data()
            status = "ok"
        else:
            weather = collect_weather(now)
            candidates = collect_news(now)
            sections, note, status = summarize(candidates, weather, no_llm=args.no_llm)
        image = render(sections, weather, note, now, status)
        metadata = {"generated_at": now.isoformat(timespec="seconds"), "date": now.date().isoformat(), "status": status, "version": 1}
        write_outputs(image, args.out, metadata)
        print(f"대시보드 생성 완료: {status}")
        return 0
    except Exception as error:
        print(f"대시보드 생성 실패: {type(error).__name__}", file=sys.stderr)
        try:
            # A metadata replacement failure can occur after the new PNG was written.
            return 0 if destination.exists() and destination.stat().st_ino != previous_png else 1
        except OSError:
            return 1


if __name__ == "__main__":
    raise SystemExit(main())
