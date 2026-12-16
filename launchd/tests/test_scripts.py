"""Offline checks. Never install a LaunchAgent or push a branch."""

import os
from pathlib import Path
import plistlib
import shutil
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]


class DailyRunTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory(prefix="eink-scripts-")
        self.addCleanup(self.temporary.cleanup)
        base = Path(self.temporary.name).resolve()
        self.root = base / "project & space"
        self.home = base / "home & space"
        self.home.mkdir()
        (self.root / "launchd").mkdir(parents=True)
        binary = self.root / "generator/.venv/bin/python"
        binary.parent.mkdir(parents=True)
        shutil.copy2(ROOT / "launchd/run-daily.sh", self.root / "launchd/run-daily.sh")
        binary.write_text('''#!/bin/bash
set -eu
[[ "$CLAUDE_BIN" == "$HOME/.local/bin/claude" && "$TZ" == Asia/Seoul ]]
[[ $# == 4 && "$1" == -m && "$2" == eink_morning && "$3" == --out && "$4" == "$PWD/out" ]]
if read -r ignored; then exit 41; fi
touch "$HOME/generator-ran"
printf 'generator output\\n'
exit "${GENERATOR_EXIT:-0}"
''')
        binary.chmod(0o755)
        publisher = self.root / "launchd/publish.sh"
        publisher.write_text('''#!/bin/bash
set -eu
[[ "$1" == "$(cd "$(dirname "$0")/.." && pwd)/generator/out" ]]
touch "$HOME/publisher-ran"
printf 'publisher output\\n'
exit "${PUBLISH_EXIT:-0}"
''')
        publisher.chmod(0o755)
        self.log_dir = self.home / "Library/Logs/eink-morning"
        self.environment = dict(os.environ, HOME=str(self.home))

    def run_daily(self, **environment):
        result = subprocess.run(
            [str(self.root / "launchd/run-daily.sh")], cwd="/",
            env=dict(self.environment, **environment), input="unexpected input\n",
            capture_output=True, text=True, timeout=10,
        )
        self.assertEqual(result.stdout, "")
        self.assertEqual(result.stderr, "")
        log = (self.log_dir / "run.log").read_text()
        for line in log.splitlines():
            self.assertRegex(line, r"^\[\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\+0900\] ")
        return result, log

    def test_success_logs_and_releases_lock(self):
        result, log = self.run_daily()
        self.assertEqual(result.returncode, 0)
        self.assertIn("Daily run completed", log)
        self.assertIn("generator output", log)
        self.assertIn("publisher output", log)
        self.assertTrue((self.home / "publisher-ran").exists())
        self.assertFalse((self.log_dir / "run.lock").exists())

    def test_generator_failure_skips_publish_and_releases_lock(self):
        result, log = self.run_daily(GENERATOR_EXIT="9")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("generator failed", log)
        self.assertFalse((self.home / "publisher-ran").exists())
        self.assertFalse((self.log_dir / "run.lock").exists())

    def test_publish_failure_exits_nonzero_and_releases_lock(self):
        result, log = self.run_daily(PUBLISH_EXIT="23")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("publishing failed", log)
        self.assertFalse((self.log_dir / "run.lock").exists())

    def test_existing_lock_skips_work_and_keeps_lock(self):
        (self.log_dir / "run.lock").mkdir(parents=True)
        result, log = self.run_daily()
        self.assertEqual(result.returncode, 0)
        self.assertIn("another run holds the lock", log)
        self.assertFalse((self.home / "generator-ran").exists())
        self.assertTrue((self.log_dir / "run.lock").is_dir())

    def test_plist_escapes_absolute_paths(self):
        for name in ("render-plist.py", "app.einkmorning.generator.plist.template"):
            shutil.copy2(ROOT / "launchd" / name, self.root / "launchd" / name)
        result = subprocess.run(
            [str(ROOT / "generator/.venv/bin/python"), str(self.root / "launchd/render-plist.py")],
            env=self.environment, capture_output=True, check=True, timeout=10,
        )
        configuration = plistlib.loads(result.stdout)
        self.assertEqual(configuration["ProgramArguments"], [str(self.root / "launchd/run-daily.sh")])
        self.assertEqual(configuration["StandardOutPath"], str(self.log_dir / "stdout.log"))
        self.assertEqual(configuration["StandardErrorPath"], str(self.log_dir / "stderr.log"))
        self.assertEqual(
            configuration["StartCalendarInterval"],
            [{"Hour": 0, "Minute": 0}, {"Hour": 6, "Minute": 0},
             {"Hour": 12, "Minute": 0}, {"Hour": 18, "Minute": 0}],
        )
        self.assertIs(configuration["RunAtLoad"], False)


class PublishTests(unittest.TestCase):
    def test_dry_run_ignores_git_overrides_and_removes_temporary_repository(self):
        def git_status():
            return subprocess.check_output(["git", "-C", str(ROOT), "status", "--short"])

        before = git_status()
        index = ROOT / ".git/index"
        index_before = index.read_bytes() if index.exists() else None
        head_before = (ROOT / ".git/HEAD").read_bytes()
        with tempfile.TemporaryDirectory(prefix="eink-publish-") as directory:
            temporary = Path(directory)
            output = temporary / "fake out"
            output.mkdir()
            (output / "dashboard.png").write_bytes(b"fake image")
            (output / "dashboard-kindle.png").write_bytes(b"fake kindle image")
            (output / "meta.json").write_text('{}\n')
            scratch = temporary / "scratch"
            scratch.mkdir()
            environment = dict(
                os.environ, TMPDIR=str(scratch), GIT_DIR=str(ROOT / ".git"),
                GIT_WORK_TREE=str(ROOT), GIT_INDEX_FILE=str(index),
                GIT_CONFIG_COUNT="1", GIT_CONFIG_KEY_0="user.name", GIT_CONFIG_VALUE_0="",
            )
            result = subprocess.run(
                [str(ROOT / "launchd/publish.sh"), "--dry-run", str(output)],
                cwd="/", env=environment, capture_output=True, text=True, check=True, timeout=10,
            )
            files = {line.split("\t")[1] for line in result.stdout.splitlines()}
            self.assertEqual(files, {"dashboard.png", "dashboard-kindle.png", "meta.json", "index.html", ".nojekyll"})
            self.assertEqual(result.stderr, "")
            self.assertEqual(list(scratch.iterdir()), [])
        self.assertEqual(git_status(), before)
        self.assertEqual(index.read_bytes() if index.exists() else None, index_before)
        self.assertEqual((ROOT / ".git/HEAD").read_bytes(), head_before)


if __name__ == "__main__":
    unittest.main()
