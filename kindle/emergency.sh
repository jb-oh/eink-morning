#!/bin/sh
# eink-morning: autostart the dashboard daemon at boot (run by kmc.conf if present)
# Supervisor: keep the daemon alive if its lipc subscription drops.
(
  while true; do
    if ! pgrep -f /mnt/us/dash/dashd.sh >/dev/null 2>&1; then
      [ -x /mnt/us/dash/dashd.sh ] && /mnt/us/dash/dashd.sh
    fi
    sleep 30
  done
) >/dev/null 2>&1 &
