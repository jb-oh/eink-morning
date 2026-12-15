#!/bin/bash
set -euo pipefail

export PATH=/usr/bin:/bin:/usr/sbin:/sbin
label=app.einkmorning.generator
domain="gui/$(id -u)"
if /bin/launchctl print "$domain/$label" >/dev/null 2>&1; then
    /bin/launchctl bootout "$domain/$label"
fi
rm -f -- "$HOME/Library/LaunchAgents/$label.plist"
printf '%s\n' 'LaunchAgent uninstalled (logs retained)'
