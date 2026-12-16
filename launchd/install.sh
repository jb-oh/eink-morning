#!/bin/bash
set -euo pipefail

export PATH="$HOME/.local/bin:/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin"
repo_root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
label=app.einkmorning.generator
domain="gui/$(id -u)"
agents_dir="$HOME/Library/LaunchAgents"
mkdir -p "$agents_dir" "$HOME/Library/Logs/eink-morning"
temporary=$(mktemp "$agents_dir/.eink-morning.XXXXXX")
trap 'rm -f -- "$temporary"' EXIT

"$repo_root/generator/.venv/bin/python" "$repo_root/launchd/render-plist.py" > "$temporary"
/usr/bin/plutil -lint "$temporary" >/dev/null
chmod 644 "$temporary"
if /bin/launchctl print "$domain/$label" >/dev/null 2>&1; then
    /bin/launchctl bootout "$domain/$label"
fi
mv -f "$temporary" "$agents_dir/$label.plist"
/bin/launchctl bootstrap "$domain" "$agents_dir/$label.plist"
printf '%s\n' 'LaunchAgent installed (00:00, 06:00, 12:00, 18:00 system local time)'
