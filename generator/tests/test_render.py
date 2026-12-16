from datetime import datetime
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from PIL import Image, ImageDraw

from eink_morning.__main__ import fake_data, main, write_outputs
from eink_morning.data import SECTIONS, SEOUL, Story, Weather
from eink_morning.render import BOTTOM_MARGIN, CONTENT_TOP, HEIGHT, ITEM_GAP, MARGIN, SECTION_GAP, WIDTH, fit_sections, font, item_layout, render, wrap


class RenderTests(unittest.TestCase):
    def test_fake_entry_point_and_metadata(self):
        with tempfile.TemporaryDirectory() as directory:
            with patch("eink_morning.__main__.collect_news", side_effect=AssertionError("network")), patch("eink_morning.__main__.collect_weather", side_effect=AssertionError("network")), patch("eink_morning.__main__.summarize", side_effect=AssertionError("Claude")):
                self.assertEqual(main(["--fake", "--out", directory]), 0)
            with Image.open(Path(directory) / "dashboard.png") as image:
                self.assertEqual(image.size, (1072, 1448))
                self.assertEqual(image.mode, "L")
            kindle_png = (Path(directory) / "dashboard-kindle.png").read_bytes()
            with Image.open(Path(directory) / "dashboard-kindle.png") as kindle:
                self.assertEqual(kindle.size, (1072, 1448))
                self.assertEqual(kindle.mode, "P")
            # The Kindle screensaver renderer needs an 8-bit indexed PNG: IHDR
            # bit depth (byte 24) is 8 and colour type (byte 25) is 3 (palette).
            self.assertEqual((kindle_png[24], kindle_png[25]), (8, 3))
            metadata = json.loads((Path(directory) / "meta.json").read_text())
            self.assertEqual(set(metadata), {"date", "generated_at", "status", "version"})
            stamp = datetime.fromisoformat(metadata["generated_at"])
            self.assertEqual(stamp.utcoffset().total_seconds(), 9 * 3600)
            self.assertEqual(metadata["date"], stamp.date().isoformat())
            self.assertEqual(metadata["status"], "ok")
            self.assertEqual(metadata["version"], 1)
            self.assertEqual(sorted(path.name for path in Path(directory).iterdir()), ["dashboard-kindle.png", "dashboard.png", "meta.json"])

    def test_extreme_overflow_keeps_two_per_section_and_margins_white(self):
        sections = {key: [Story("긴제목" * 200, "긴요약 " * 200, "Crunchbase News", datetime(2026, 12, 15, 17, 20, tzinfo=SEOUL))
                          for _ in range(12)] for key in SECTIONS}
        chosen, lines = fit_sections(sections)
        self.assertTrue(all(len(items) >= 2 for items in chosen.values()))
        self.assertTrue(all(len(item_layout(item, lines)[0]) == 1 for items in chosen.values() for item in items))
        height = sum(SECTION_GAP + 42 + sum(item_layout(item, lines)[2] for item in items)
                     + ITEM_GAP * (len(items) - 1) for items in chosen.values())
        self.assertLessEqual(CONTENT_TOP + height, HEIGHT - BOTTOM_MARGIN)
        image = render(sections, Weather(), "날씨 정보 없음", datetime(2026, 12, 15, tzinfo=SEOUL), "degraded")
        self.assertEqual(image.crop((0, HEIGHT - BOTTOM_MARGIN, WIDTH, HEIGHT)).getextrema(), (255, 255))
        self.assertEqual(image.crop((0, 0, MARGIN, HEIGHT)).getextrema(), (255, 255))
        self.assertEqual(image.crop((WIDTH - MARGIN + 1, 0, WIDTH, HEIGHT)).getextrema(), (255, 255))

    def test_section_and_item_gaps_are_blank_in_rendered_image(self):
        sections = {key: [Story("기사 제목", "기사 요약", "출처") for _ in range(2)] for key in SECTIONS}
        chosen, summary_lines = fit_sections(sections)
        image = render(sections, Weather(), "날씨 정보 없음", datetime(2026, 12, 15, tzinfo=SEOUL), "ok")
        y = CONTENT_TOP
        for key in SECTIONS:
            self.assertEqual(image.crop((0, y, WIDTH, y + 24)).getextrema(), (255, 255))
            y += SECTION_GAP
            self.assertLess(image.crop((0, y, WIDTH, y + 30)).getextrema()[0], 255)
            y += 42
            for index, story in enumerate(chosen[key]):
                if index:
                    self.assertEqual(image.crop((0, y, WIDTH, y + 10)).getextrema(), (255, 255))
                    y += ITEM_GAP
                self.assertLess(image.crop((0, y, WIDTH, y + 30)).getextrema()[0], 255)
                y += item_layout(story, summary_lines)[2]
        self.assertLessEqual(y, HEIGHT - BOTTOM_MARGIN)

    def test_wrap_uses_measured_width_and_ellipsis(self):
        face = font(32, True)
        lines = wrap("한국어 LongUnbrokenEnglishWord " * 20, face, 250, 2)
        self.assertEqual(len(lines), 2)
        self.assertTrue(lines[-1].endswith("…"))
        self.assertTrue(all(face.getlength(line) <= 250 for line in lines))

    def test_headline_uses_full_width_and_is_truncated(self):
        story = Story("긴 제목 " * 30, "긴 요약 " * 100, "Crunchbase News", datetime(2026, 12, 15, 17, 20, tzinfo=SEOUL))
        headlines, summaries, height = item_layout(story, 2)
        self.assertEqual(len(headlines), 1)
        self.assertTrue(headlines[0].endswith("…"))
        self.assertLessEqual(font(32, True).getlength(headlines[0]), WIDTH - 2 * MARGIN)
        self.assertGreater(font(32, True).getlength(headlines[0]), WIDTH - 2 * MARGIN - 80)
        self.assertTrue(all(font(30).getlength(line) <= WIDTH - 2 * MARGIN for line in summaries))
        self.assertEqual(height, 36 + len(summaries) * 32 + 6)

    def test_typical_day_fits_all_sections(self):
        story = Story("짧은 제목", "가" * 32, "출처")
        _, summaries, _ = item_layout(story, 2)
        self.assertEqual(summaries, [story.summary])
        chosen, summary_lines = fit_sections({key: [story] * n for key, n in zip(SECTIONS, [4, 3, 3])})
        self.assertEqual([len(chosen[key]) for key in SECTIONS], [4, 3, 3])
        self.assertEqual(summary_lines, 2)

    def test_no_source_or_date_is_drawn(self):
        story = Story("기준선 확인", "요약 확인", "MIT Tech Review", datetime(2026, 12, 15, 17, 20, tzinfo=SEOUL))
        sections = {key: [story] * 2 for key in SECTIONS}
        original_text = ImageDraw.ImageDraw.text
        with patch("eink_morning.render.ImageDraw.ImageDraw.text", autospec=True, side_effect=original_text) as draw_text:
            render(sections, Weather(), "날씨 정보 없음", datetime(2026, 12, 15, tzinfo=SEOUL), "ok")
        texts = [call.args[2] for call in draw_text.call_args_list]
        self.assertEqual(texts.count(story.headline), 2 * len(SECTIONS))
        self.assertFalse(any("MIT Tech Review" in text or "12/15" in text for text in texts))
        headlines = [call for call in draw_text.call_args_list if call.args[2] == story.headline]
        summaries = [call for call in draw_text.call_args_list if call.args[2] == story.summary]
        for headline, summary in zip(headlines, summaries):
            self.assertEqual(headline.kwargs["anchor"], "ls")
            self.assertEqual(summary.args[1], (MARGIN, headline.args[1][1] - font(32, True).getmetrics()[0] + 36))

    def test_longest_section_loses_last_item_first(self):
        sections = {key: [Story("제목" * 25, "요약" * 30, "출처") for _ in range(n)] for key, n in zip(SECTIONS, [6, 4, 4])}
        chosen, _ = fit_sections(sections)
        self.assertEqual([len(chosen[key]) for key in SECTIONS], [2, 2, 3])

    def test_atomic_staging_failure_preserves_existing_pair(self):
        sections, weather, note = fake_data()
        image = render(sections, weather, note, datetime(2026, 12, 15, tzinfo=SEOUL), "ok")
        with tempfile.TemporaryDirectory() as directory:
            out = Path(directory)
            (out / "dashboard.png").write_bytes(b"old png")
            (out / "meta.json").write_bytes(b"old metadata")
            with patch.object(Path, "write_text", side_effect=OSError), self.assertRaises(OSError):
                write_outputs(image, out, {})
            self.assertEqual((out / "dashboard.png").read_bytes(), b"old png")
            self.assertEqual((out / "meta.json").read_bytes(), b"old metadata")
            self.assertEqual(len(list(out.iterdir())), 2)

    def test_stale_png_does_not_hide_generation_failure(self):
        with tempfile.TemporaryDirectory() as directory:
            (Path(directory) / "dashboard.png").write_bytes(b"old png")
            with patch("eink_morning.__main__.render", side_effect=OSError):
                self.assertEqual(main(["--fake", "--out", directory]), 1)
