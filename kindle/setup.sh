#!/bin/sh
# One-time on-device setup for the Kindle sleep-screen dashboard.
# Run this ON the jailbroken Kindle, from the directory that holds dashd.sh and
# emergency.sh. It writes to the read-only rootfs, so it must run as root.
#
# Usage: sh setup.sh <dashboard-kindle.png URL>
#
# It installs the daemon, records the image URL (device-local, not committed),
# backs up the stock screensaver images once, and installs the dashboard into
# the screensaver slots. The daemon keeps the image fresh after that; emergency.sh
# (run at boot by /etc/upstart/kmc.conf) starts and supervises it.
set -e

url=$1
[ -n "$url" ] || { echo "usage: sh setup.sh <dashboard-kindle.png URL>" >&2; exit 1; }

here=$(cd "$(dirname "$0")" && pwd)
dir=/mnt/us/dash
ssdir=/usr/share/blanket/screensaver
backup=/mnt/us/SO-BACKUP/blanket-ss

mkdir -p "$dir" "$backup"
cp "$here/dashd.sh" "$dir/dashd.sh"
cp "$here/emergency.sh" /mnt/us/emergency.sh
chmod +x "$dir/dashd.sh" /mnt/us/emergency.sh
printf 'URL=%s\n' "$url" > "$dir/dashd.conf"

# Back up the stock sleep images once (skip any slot already replaced).
mount -o remount,rw /
for f in "$ssdir"/bg_ss*.png; do
    name=$(basename "$f")
    { [ -e "$backup/$name" ] || [ -L "$f" ]; } || cp -p "$f" "$backup/$name"
done
mount -o remount,ro /

# First fetch and install into the slots.
tmp=$dir/.dk.tmp
curl -sS --max-time 25 -o "$tmp" "$url" && [ -s "$tmp" ] || { echo "fetch failed: $url" >&2; exit 1; }
mv "$tmp" "$dir/dash-kindle.png"
date +%s > "$dir/.lastfetch"
mount -o remount,rw /
for f in "$ssdir"/bg_ss*.png; do rm -f "$f"; cp "$dir/dash-kindle.png" "$f"; done
mount -o remount,ro /

# Start the daemon now; it is already set to autostart at boot via emergency.sh.
pkill -f "$dir/dashd.sh" 2>/dev/null || true
/mnt/us/emergency.sh
echo "setup done"
