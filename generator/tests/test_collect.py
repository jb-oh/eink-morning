from datetime import datetime, timedelta
from pathlib import Path
import unittest
from unittest.mock import patch

from eink_morning.collect import collect_news, collect_weather, condition_word, parse_feed, parse_weather
from eink_morning.data import SEOUL

NOW = datetime(2026, 12, 15, 9, tzinfo=SEOUL)
FIXTURES = Path(__file__).with_name("fixtures")


class FeedTests(unittest.TestCase):
    def test_rss_dates_and_html(self):
        items = parse_feed((FIXTURES / "rss.xml").read_bytes(), "테스트", NOW)
        self.assertEqual([item.title for item in items], ["최근 RSS 기사", "날짜 없는 기사", "깨진 날짜"])
        self.assertEqual(items[0].description, "설명 & 사실")
        self.assertEqual(items[0].source, "테스트")
        self.assertEqual(items[0].published_at, datetime(2026, 12, 15, 6, tzinfo=SEOUL))
        self.assertIsNone(items[1].published_at)
        self.assertIsNone(items[2].published_at)

    def test_atom_namespaces_and_content(self):
        items = parse_feed((FIXTURES / "atom.xml").read_bytes(), "Atom", NOW)
        self.assertEqual([item.title for item in items], ["Atom 기사", "XHTML 기사"])
        self.assertEqual(items[0].description, "정확한 & 짧은 설명")
        self.assertEqual(items[1].description, "본문 내용")
        self.assertEqual(items[0].published_at.astimezone(SEOUL), datetime(2026, 12, 15, 8, tzinfo=SEOUL))

    def test_undated_limit_and_description_cap(self):
        xml = "<rss><channel>" + "".join(f"<item><title>{i}</title><description>{'가' * 500}</description></item>" for i in range(20)) + "</channel></rss>"
        items = parse_feed(xml.encode(), "출처", NOW)
        self.assertEqual(len(items), 15)
        self.assertEqual(len(items[0].description), 400)

    def test_cutoff_is_36_hours_including_boundary(self):
        stamps = [NOW - timedelta(hours=36), NOW - timedelta(hours=36, seconds=1)]
        xml = "<feed>" + "".join(f"<entry><title>{i}</title><updated>{stamp.isoformat()}</updated></entry>" for i, stamp in enumerate(stamps)) + "</feed>"
        self.assertEqual([item.title for item in parse_feed(xml.encode(), "출처", NOW)], ["0"])

    def test_feed_cap_after_date_filter_keeps_newest_25(self):
        for tag, date_tag in [("item", "pubDate"), ("entry", "published")]:
            with self.subTest(format=tag):
                entries = [(f"오래된 기사 {i}", NOW - timedelta(days=3)) for i in range(30)]
                entries += [(f"기사 {i}", NOW - timedelta(minutes=i)) for i in reversed(range(30))]
                xml = "<feed>" + "".join(
                    f"<{tag}><title>{title}</title><{date_tag}>{stamp.isoformat()}</{date_tag}></{tag}>"
                    for title, stamp in entries
                ) + "</feed>"
                items = parse_feed(xml.encode(), "출처", NOW)
                self.assertEqual(len(items), 25)
                self.assertEqual([item.title for item in items], [f"기사 {i}" for i in range(25)])

    def test_feed_failure_is_isolated_and_ids_unique(self):
        feeds = {"tech": [("실패", "bad"), ("정상", "good")], "ai": [("다음", "good")]}
        def fetch(url):
            if url == "bad":
                raise OSError("network")
            return (FIXTURES / "rss.xml").read_bytes()
        with patch("eink_morning.collect.FEEDS", feeds), patch("eink_morning.collect.fetch", side_effect=fetch):
            sections = collect_news(NOW)
        self.assertEqual(len(sections["tech"]), 3)
        ids = [item.id for items in sections.values() for item in items]
        self.assertEqual(len(ids), len(set(ids)))
        self.assertEqual(sections["tech"][0].published_at, datetime(2026, 12, 15, 6, tzinfo=SEOUL))
        self.assertIsNone(sections["tech"][1].published_at)


class WeatherTests(unittest.TestCase):
    def test_weather_today_and_midnight(self):
        timestamps = [(NOW.replace(hour=0) + timedelta(hours=i)).strftime("%Y-%m-%dT%H:00") for i in range(48)]
        payload = {
            "current": {"temperature_2m": -2, "weather_code": 71},
            "daily": {"time": ["2026-12-15", "2026-12-16"], "temperature_2m_max": [5, 6], "temperature_2m_min": [-4, -2], "precipitation_probability_max": [80, 10]},
            "hourly": {"time": timestamps, "temperature_2m": list(range(48)), "precipitation_probability": [20] * 48},
        }
        weather = parse_weather(payload, NOW)
        self.assertEqual((weather.temperature, weather.condition, weather.high, weather.low, weather.precipitation), (-2, "눈", 5, -4, 80))
        self.assertEqual(len(weather.hourly), 19)
        self.assertEqual(weather.hourly[0], ("06", 6, 20))
        self.assertEqual(weather.hourly[-1], ("24", 24, 20))

    def test_wmo_and_failed_weather(self):
        for code, label in [(0, "맑음"), (2, "구름조금"), (3, "흐림"), (45, "안개"), (61, "비"), (80, "소나기"), (95, "뇌우")]:
            self.assertEqual(condition_word(code), label)
        with patch("eink_morning.collect.fetch", side_effect=OSError):
            self.assertIsNone(collect_weather(NOW).temperature)
