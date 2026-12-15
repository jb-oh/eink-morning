"""Fetch public weather and feeds without external HTTP or XML packages."""

from datetime import datetime, timedelta, timezone
from email.utils import parsedate_to_datetime
from html.parser import HTMLParser
import json
import re
import sys
from urllib.parse import urlencode
from urllib.request import Request, urlopen
import xml.etree.ElementTree as ET

from .data import Candidate, SEOUL, SECTIONS, Weather

FEEDS = {
    "tech": [
        ("GeekNews", "https://news.hada.io/rss/news"),
        ("Hacker News", "https://hnrss.org/frontpage"),
        ("TechCrunch", "https://feeds.feedburner.com/TechCrunch/"),
        ("블로터", "https://www.bloter.net/rss/allArticle.xml"),
    ],
    "ai": [
        ("AI타임스", "https://www.aitimes.com/rss/allArticle.xml"),
        ("The Verge", "https://www.theverge.com/rss/ai-artificial-intelligence/index.xml"),
        ("MIT Tech Review", "https://www.technologyreview.com/topic/artificial-intelligence/feed"),
    ],
    # International macroeconomy and international relations, all foreign outlets.
    "world": [
        ("FT Global Economy", "https://www.ft.com/global-economy?format=rss"),
        ("FT World", "https://www.ft.com/world?format=rss"),
        ("NYT Economy", "https://rss.nytimes.com/services/xml/rss/nyt/Economy.xml"),
        ("BBC World", "https://feeds.bbci.co.uk/news/world/rss.xml"),
        ("Foreign Policy", "https://foreignpolicy.com/feed/"),
    ],
}
USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 Safari/537.36"


class PlainText(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.parts = []
        self.hidden = 0

    def handle_starttag(self, tag, attrs):
        if tag in {"script", "style"}:
            self.hidden += 1
        if not self.hidden:
            self.parts.append(" ")

    def handle_endtag(self, tag):
        if tag in {"script", "style"}:
            self.hidden = max(0, self.hidden - 1)
        if not self.hidden:
            self.parts.append(" ")

    def handle_data(self, data):
        if not self.hidden:
            self.parts.append(data)


def plain_text(value: str) -> str:
    parser = PlainText()
    parser.feed(value)
    # Disallow control characters and the punctuation excluded by the project.
    return " ".join(re.sub(r"[\x00-\x1f\x7f]", " ", "".join(parser.parts)).replace("\u2014", ", ").split())


def parse_date(value: str) -> datetime | None:
    if not value:
        return None
    try:
        result = parsedate_to_datetime(value)
    except (ValueError, TypeError, OverflowError):
        try:
            result = datetime.fromisoformat(value.strip().replace("Z", "+00:00"))
        except ValueError:
            return None
    return result if result.tzinfo else result.replace(tzinfo=timezone.utc)


def parse_feed(payload: bytes, source: str, now: datetime) -> list[Candidate]:
    root = ET.fromstring(payload)
    items = []
    for index, entry in enumerate(node for node in root.iter() if node.tag.rsplit("}", 1)[-1] in {"item", "entry"}):
        fields = {}
        for child in entry:
            key = child.tag.rsplit("}", 1)[-1]
            fields[key] = "".join(child.itertext())
        published = parse_date(fields.get("pubDate") or fields.get("published") or fields.get("updated") or fields.get("date", ""))
        if published is not None:
            if not now - timedelta(hours=36) <= published <= now:
                continue
        elif index >= 15:
            continue
        title = plain_text(fields.get("title", ""))
        if title:
            description = plain_text(fields.get("description") or fields.get("summary") or fields.get("content") or fields.get("encoded", ""))[:400]
            items.append((published or datetime.min.replace(tzinfo=timezone.utc), Candidate(0, source, title, description, published)))
    items.sort(key=lambda item: item[0], reverse=True)
    return [item for _, item in items[:25]]


def fetch(url: str) -> bytes:
    request = Request(url, headers={"User-Agent": USER_AGENT, "Accept": "application/xml, application/json, */*"})
    with urlopen(request, timeout=15) as response:
        return response.read()


def collect_news(now: datetime) -> dict[str, list[Candidate]]:
    sections = {key: [] for key in SECTIONS}
    next_id = 1
    for key, feeds in FEEDS.items():
        seen = set()
        for source, url in feeds:
            try:
                entries = parse_feed(fetch(url), source, now)
            except Exception as error:
                print(f"피드 수집 실패 ({source}): {type(error).__name__}", file=sys.stderr)
                continue
            for entry in entries:
                normalized = entry.title.casefold()
                if normalized in seen:
                    continue
                seen.add(normalized)
                sections[key].append(Candidate(next_id, source, entry.title, entry.description, entry.published_at))
                next_id += 1
    return sections


def condition_word(code: int) -> str:
    if code == 0:
        return "맑음"
    if code in {1, 2}:
        return "구름조금"
    if code == 3:
        return "흐림"
    if code in {45, 48}:
        return "안개"
    if code in {51, 53, 55, 56, 57}:
        return "이슬비"
    if code in {61, 63, 65, 66, 67}:
        return "비"
    if code in {71, 73, 75, 77, 85, 86}:
        return "눈"
    if code in {80, 81, 82}:
        return "소나기"
    if code in {95, 96, 99}:
        return "뇌우"
    return "날씨 정보 없음"


def parse_weather(payload: dict, now: datetime) -> Weather:
    current, daily, hourly = (payload[key] for key in ("current", "daily", "hourly"))
    today = now.astimezone(SEOUL).date()
    day_index = daily["time"].index(today.isoformat())
    hours = []
    start = datetime.combine(today, datetime.min.time(), SEOUL) + timedelta(hours=6)
    end = start + timedelta(hours=18)
    for index, timestamp in enumerate(hourly["time"]):
        hour = datetime.fromisoformat(timestamp).replace(tzinfo=SEOUL)
        if start <= hour <= end:
            label = "24" if hour.date() != today else f"{hour.hour:02d}"
            hours.append((label, hourly["temperature_2m"][index], hourly["precipitation_probability"][index]))
    return Weather(
        current["temperature_2m"], condition_word(current["weather_code"]),
        daily["temperature_2m_max"][day_index], daily["temperature_2m_min"][day_index],
        daily["precipitation_probability_max"][day_index], hours,
    )


def collect_weather(now: datetime) -> Weather:
    query = urlencode({
        "latitude": 37.5665, "longitude": 126.9780, "timezone": "Asia/Seoul",
        "current": "temperature_2m,weather_code",
        "daily": "temperature_2m_max,temperature_2m_min,precipitation_probability_max",
        "hourly": "temperature_2m,precipitation_probability", "forecast_days": 2,
    })
    try:
        return parse_weather(json.loads(fetch("https://api.open-meteo.com/v1/forecast?" + query)), now)
    except Exception as error:
        print(f"날씨 수집 실패: {type(error).__name__}", file=sys.stderr)
        return Weather()
