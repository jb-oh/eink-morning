#!/bin/bash
set -euo pipefail

export PATH="$HOME/.local/bin:/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin"
export TZ=Asia/Seoul
export CLAUDE_BIN="$HOME/.local/bin/claude"

repo_root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
log_dir="$HOME/Library/Logs/eink-morning"
mkdir -p "$log_dir"
log_file="$log_dir/run.log"
lock_dir="$log_dir/run.lock"

timestamp_lines() {
    while IFS= read -r line || [[ -n "$line" ]]; do
        printf '[%s] %s\n' "$(date '+%Y-%m-%dT%H:%M:%S%z')" "$line"
    done
}

log() {
    printf '%s\n' "$1" | timestamp_lines >> "$log_file"
}

# A lock left by a run that was killed (power loss, kill -9) must not block later days.
if [[ -d "$lock_dir" && -n "$(find "$lock_dir" -maxdepth 0 -mmin +180 2>/dev/null)" ]]; then
    log 'Removing stale lock older than 3 hours'
    rmdir "$lock_dir" 2>/dev/null || true
fi
if ! mkdir "$lock_dir" 2>/dev/null; then
    if [[ -d "$lock_dir" ]]; then
        log 'Run skipped: another run holds the lock'
        exit 0
    fi
    log 'Run failed: could not create lock'
    exit 1
fi
trap 'rmdir "$lock_dir"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

log 'Daily run started'
if ! (
    cd "$repo_root/generator"
    "$repo_root/generator/.venv/bin/python" -m eink_morning --out "$repo_root/generator/out" </dev/null
) 2>&1 | timestamp_lines >> "$log_file"; then
    log 'Daily run failed: generator failed'
    exit 1
fi

if ! "$repo_root/launchd/publish.sh" "$repo_root/generator/out" \
    2>&1 | timestamp_lines >> "$log_file"; then
    log 'Daily run failed: publishing failed'
    exit 1
fi
log 'Daily run completed'
