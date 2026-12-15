from dataclasses import replace
from datetime import datetime, timezone
import json
from pathlib import Path
import subprocess
import unittest

from eink_morning.data import Candidate, SECTIONS, Weather
from eink_morning.summarize import make_prompt, summarize, validate_response


def candidates():
    return {key: [Candidate(index * 10 + n, "공식 출처", f"원문 제목 {n}", "주어진 사실",
                           datetime(2026, 12, 14, 23, n, tzinfo=timezone.utc) if n != 3 else None)
                  for n in range(1, 5)] for index, key in enumerate(SECTIONS)}


def response():
    return {"sections": [{"key": key, "items": [{"id": item.id, "headline": "한" * 35, "summary": "사" * 55, "source": "가짜 출처"} for item in items[:3]]} for key, items in candidates().items()], "weather_note": "따뜻하게 입으세요"}


class SummaryTests(unittest.TestCase):
    def test_ids_lengths_source_and_unknown_ids(self):
        payload = response()
        payload["sections"][0]["items"].insert(0, {"id": 9999, "headline": "없는 기사", "summary": "허구"})
        payload["sections"][0]["items"].append(payload["sections"][0]["items"][1])
        sections, note = validate_response(payload, candidates())
        self.assertEqual(len(sections["tech"]), 3)
        item = sections["tech"][0]
        self.assertEqual((len(item.headline), len(item.summary)), (28, 45))
        self.assertTrue(item.headline.endswith("…"))
        self.assertEqual(item.source, "공식 출처")

    def test_publish_time_is_mapped_by_id_not_model_or_position(self):
        payload = response()
        originals = candidates()
        for section in payload["sections"]:
            section["items"].reverse()
            for item in section["items"]:
                item["published_at"] = "2099-01-01T00:00:00Z"
        sections, _ = validate_response(payload, originals)
        for section in payload["sections"]:
            lookup = {item.id: item.published_at for item in originals[section["key"]]}
            self.assertEqual([story.published_at for story in sections[section["key"]]],
                             [lookup[item["id"]] for item in section["items"]])

    def test_publish_time_is_not_sent_to_llm_or_requested_in_schema(self):
        originals = candidates()
        undated = {key: [replace(item, published_at=None) for item in items] for key, items in originals.items()}
        self.assertEqual(make_prompt(originals, Weather()), make_prompt(undated, Weather()))
        def runner(command, **kwargs):
            self.assertNotIn("published_at", command[-2])
            return subprocess.CompletedProcess(command, 0, json.dumps({"structured_output": response()}))
        self.assertEqual(summarize(originals, Weather(), runner=runner)[2], "ok")

    def test_success_and_isolated_cli_flags(self):
        def runner(command, **kwargs):
            self.assertEqual(command[1:15], ["-p", "--model", "sonnet", "--tools", "", "--setting-sources", "", "--strict-mcp-config", "--disable-slash-commands", "--no-session-persistence", "--output-format", "json", "--json-schema", command[14]])
            self.assertEqual(kwargs["stdin"], subprocess.DEVNULL)
            self.assertEqual(kwargs["timeout"], 240)
            self.assertTrue(Path(kwargs["cwd"]).is_dir())
            self.assertFalse(Path(kwargs["cwd"]).is_relative_to(Path.cwd()))
            self.assertIn("tech|1|공식 출처|원문 제목 1|주어진 사실", command[-1])
            self.assertIn('"temperature":-2', command[-1])
            self.assertIn("같은 출처의 기사를 최대 2개", command[-1])
            self.assertIn("GeekNews와 Hacker News 기사 위주", command[-1])
            self.assertIn("거시경제", command[-1])
            self.assertIn("국제관계", command[-1])
            self.assertIn("한 섹션에만 넣으세요", command[-1])
            return subprocess.CompletedProcess(command, 0, json.dumps({"structured_output": response(), "is_error": False}))
        sections, _, status = summarize(candidates(), Weather(temperature=-2), runner=runner)
        self.assertEqual(status, "ok")
        self.assertEqual(set(sections), set(SECTIONS))

    def test_all_failure_paths_use_raw_titles(self):
        missing = response()
        missing["sections"].pop()
        empty = response()
        empty["sections"][0]["items"] = []
        outputs = [
            subprocess.CompletedProcess([], 1, ""),
            subprocess.CompletedProcess([], 0, "invalid JSON"),
            subprocess.CompletedProcess([], 0, json.dumps({"is_error": True})),
            subprocess.CompletedProcess([], 0, json.dumps({"structured_output": missing})),
            subprocess.CompletedProcess([], 0, json.dumps({"structured_output": empty})),
            subprocess.CompletedProcess([], 0, "[]"),
        ]
        for output in outputs:
            with self.subTest(output=output.stdout):
                sections, _, status = summarize(candidates(), Weather(), runner=lambda *args, **kwargs: output)
                self.assertEqual(status, "degraded")
                self.assertEqual(len(sections["tech"]), 3)
                self.assertEqual(sections["tech"][0].headline, "원문 제목 1")
                self.assertEqual(sections["tech"][0].summary, "")
                for key in SECTIONS:
                    self.assertEqual([story.published_at for story in sections[key]],
                                     [item.published_at for item in candidates()[key][:3]])
        for error in [subprocess.TimeoutExpired("claude", 240), FileNotFoundError()]:
            def runner(*args, **kwargs):
                raise error
            self.assertEqual(summarize(candidates(), Weather(), runner=runner)[2], "degraded")

    def test_no_llm_does_not_call_runner(self):
        def forbidden(*args, **kwargs):
            self.fail("must not call runner")
        sections, _, status = summarize(candidates(), Weather(), runner=forbidden, no_llm=True)
        self.assertEqual(status, "degraded")
        self.assertEqual([story.published_at for story in sections["tech"]],
                         [item.published_at for item in candidates()["tech"][:3]])

    def test_html_only_response_is_rejected(self):
        payload = response()
        for item in payload["sections"][0]["items"]:
            item["headline"] = "<script>hidden</script>"
        with self.assertRaises(ValueError):
            validate_response(payload, candidates())


class FallbackMixTests(unittest.TestCase):
    def test_fallback_caps_each_source_at_three(self):
        from eink_morning.summarize import fallback
        tech = [Candidate(n, "GeekNews", f"긱 {n}") for n in range(1, 6)] + [Candidate(n, "Hacker News", f"HN {n}") for n in range(6, 9)]
        sections = fallback({"tech": tech, "ai": [], "world": []})
        self.assertEqual([story.source for story in sections["tech"]], ["GeekNews"] * 3 + ["Hacker News"])
