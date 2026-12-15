"""Render absolute paths without loading a LaunchAgent."""

from pathlib import Path
import plistlib
import sys


def main():
    directory = Path(__file__).resolve().parent
    with (directory / "app.einkmorning.generator.plist.template").open("rb") as source:
        configuration = plistlib.load(source)
    configuration["ProgramArguments"] = [str(directory / "run-daily.sh")]
    log_dir = Path.home() / "Library" / "Logs" / "eink-morning"
    configuration["StandardOutPath"] = str(log_dir / "stdout.log")
    configuration["StandardErrorPath"] = str(log_dir / "stderr.log")
    plistlib.dump(configuration, sys.stdout.buffer)


if __name__ == "__main__":
    main()
