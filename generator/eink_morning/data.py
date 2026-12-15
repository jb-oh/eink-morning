"""Small data types shared by collection, summarization and rendering."""

from dataclasses import dataclass, field
from datetime import datetime
from zoneinfo import ZoneInfo

SEOUL = ZoneInfo("Asia/Seoul")
SECTIONS = {"tech": "Tech", "ai": "AI", "world": "World"}
# How many stories each section shows. Tech leans on Hacker News and GeekNews.
SECTION_TARGET = {"tech": 4, "ai": 3, "world": 3}
SECTION_MAX = {"tech": 5, "ai": 4, "world": 4}


@dataclass(frozen=True)
class Candidate:
    id: int
    source: str
    title: str
    description: str = ""
    published_at: datetime | None = None


@dataclass(frozen=True)
class Story:
    headline: str
    summary: str
    source: str
    published_at: datetime | None = None


@dataclass
class Weather:
    temperature: float | None = None
    condition: str = "날씨 정보 없음"
    high: float | None = None
    low: float | None = None
    precipitation: float | None = None
    hourly: list[tuple[str, float | None, float | None]] = field(default_factory=list)


def now_seoul() -> datetime:
    return datetime.now(SEOUL)


def truncate(text: str, limit: int) -> str:
    text = " ".join(text.split())
    return text if len(text) <= limit else text[: limit - 1].rstrip() + "…"
