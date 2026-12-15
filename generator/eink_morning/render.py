"""Measured, high-contrast Pillow layout for a six-inch e-ink screen."""

from datetime import datetime
from functools import lru_cache
import os

from PIL import Image, ImageDraw, ImageFont

from .data import SECTIONS, Story, Weather

WIDTH, HEIGHT = 1072, 1448
MARGIN = 40
BOTTOM_MARGIN = 32
CONTENT_TOP = 343
SECTION_GAP = 24
ITEM_GAP = 10
FONT_PATH = "/System/Library/Fonts/AppleSDGothicNeo.ttc"


@lru_cache(maxsize=24)
def font(size: int, bold: bool = False):
    return ImageFont.truetype(os.environ.get("EINK_FONT", FONT_PATH), size, index=6 if bold else 0)


def wrap(text: str, face, width: int, max_lines: int) -> list[str]:
    """Wrap by actual glyph widths, including CJK and unbroken English words."""
    text = " ".join(text.split())
    if not text:
        return []
    lines, line = [], ""
    for character in text:
        if face.getlength(line + character) <= width:
            line += character
            continue
        lines.append(line.rstrip())
        line = character.lstrip()
        if len(lines) == max_lines:
            last = lines[-1]
            while last and face.getlength(last + "…") > width:
                last = last[:-1]
            lines[-1] = last.rstrip() + "…"
            return lines
    if line:
        lines.append(line.rstrip())
    return lines


def number(value: float | None, suffix: str) -> str:
    return "정보 없음" if value is None else f"{value:.0f}{suffix}"


def item_layout(story: Story, summary_lines: int):
    # No source or date label: the headline gets the full width.
    available = WIDTH - 2 * MARGIN
    headlines = wrap(story.headline, font(32, True), available, 1)
    summaries = wrap(story.summary, font(30), available, summary_lines)
    height = len(headlines) * 36 + len(summaries) * 32 + 6
    return headlines, summaries, height


def fit_sections(sections: dict[str, list[Story]]):
    chosen = {key: list(sections.get(key, [])) for key in SECTIONS}
    summary_lines = 2

    def height():
        return sum(
            SECTION_GAP + (42 + sum(item_layout(item, summary_lines)[2] for item in items)
                           + ITEM_GAP * (len(items) - 1) if items else 82)
            for items in chosen.values()
        )

    available = HEIGHT - BOTTOM_MARGIN - CONTENT_TOP
    while height() > available:
        droppable = [key for key in SECTIONS if len(chosen[key]) > 2]
        if droppable:
            # Ties follow screen order, so removal is deterministic.
            key = max(droppable, key=lambda key: len(chosen[key]))
            chosen[key].pop()
        elif summary_lines == 2:
            summary_lines = 1
        else:
            raise ValueError("content cannot fit")
    return chosen, summary_lines


def render(sections: dict[str, list[Story]], weather: Weather, note: str, now: datetime, status: str) -> Image.Image:
    image = Image.new("L", (WIDTH, HEIGHT), 255)
    draw = ImageDraw.Draw(image)

    def text(x, y, value, size, bold=False, anchor="lt"):
        draw.text((x, y), value, font=font(size, bold), fill=0, anchor=anchor)

    weekday = "월화수목금토일"[now.weekday()]
    text(MARGIN, 30, f"{now.month}월 {now.day}일 {weekday}요일", 48, True)
    updated = now.strftime("%H:%M 업데이트")
    text(WIDTH - MARGIN - font(26).getlength(updated), 46, updated, 26)
    if status == "degraded":
        text(MARGIN, 86, "요약 실패: 원문 제목", 24)
    draw.line((MARGIN, 113, WIDTH - MARGIN, 113), fill=0, width=2)

    temperature = number(weather.temperature, "°") if weather.temperature is not None else "--°"
    text(MARGIN, 124, temperature, 64, True)
    text(220, 128, weather.condition, 32, True)
    text(450, 130, f"최고 {number(weather.high, '°')} / 최저 {number(weather.low, '°')}", 30)
    rain = f"강수 {number(weather.precipitation, '%')}"
    text(WIDTH - MARGIN - font(30).getlength(rain), 173, rain, 30)
    note_width = WIDTH - 2 * MARGIN - font(30).getlength(rain) - 30
    text(MARGIN, 176, (wrap(note, font(30), note_width, 1) or [""])[0], 30)

    hours = {hour: (temp, precip) for hour, temp, precip in weather.hourly}
    column_width = (WIDTH - 2 * MARGIN) / 7
    for column, hour in enumerate(("06", "09", "12", "15", "18", "21", "24")):
        temp, precip = hours.get(hour, (None, None))
        center = MARGIN + (column + 0.5) * column_width
        for y, label, size, bold in ((226, f"{hour}시", 24, False), (255, number(temp, "°") if temp is not None else "--°", 30, True), (291, number(precip, "%") if precip is not None else "--%", 24, True)):
            text(center - font(size, bold).getlength(label) / 2, y, label, size, bold)
    draw.line((MARGIN, 327, WIDTH - MARGIN, 327), fill=0, width=2)

    chosen, summary_lines = fit_sections(sections)
    y = CONTENT_TOP
    for key, label in SECTIONS.items():
        y += SECTION_GAP
        text(MARGIN, y, label, 30, True)
        label_width = font(30, True).getlength(label)
        draw.line((MARGIN + label_width + 18, y + 15, WIDTH - MARGIN, y + 15), fill=0, width=2)
        y += 42
        if not chosen[key]:
            text(MARGIN, y, "기사를 가져오지 못했습니다", 30)
            y += 40
        for index, story in enumerate(chosen[key]):
            if index:
                y += ITEM_GAP
            headlines, summaries, height = item_layout(story, summary_lines)
            row = y
            baseline = y + font(32, True).getmetrics()[0]
            for line in headlines:
                text(MARGIN, baseline, line, 32, True, anchor="ls")
                row += 36
            for line in summaries:
                text(MARGIN, row, line, 30)
                row += 32
            y += height
    return image
