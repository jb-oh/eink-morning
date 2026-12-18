#!/bin/sh
# eink-morning dashboard daemon for jailbroken Kindle (reader + sleep-screen dashboard)
#
# The framework's blanket "screensaver" module draws the sleep image itself and
# also handles wake/unlock, so we leave it loaded and instead replace the image
# files it reads (/usr/share/blanket/screensaver/bg_ss*.png) with our dashboard.
# Those files must be 8-bit indexed (palette) PNGs, like the stock ones, so we
# fetch the palette build published for the Kindle (dashboard-kindle.png), not
# the grayscale one the Android app uses. This daemon keeps that image fresh and
# reinstalls it into the screensaver slots only when it actually changes.
DIR=/mnt/us/dash
IMG="$DIR/dash-kindle.png"; TMP="$DIR/.dk.tmp"; STAMP="$DIR/.lastfetch"; LOG="$DIR/dashd.log"
SSDIR=/usr/share/blanket/screensaver
FETCH_MIN_AGE=3600  # refetch only if cached image older than 1h (published every 6h; slot writes happen only when the image changed)
# Published palette image. Set the real address on the device in
# /mnt/us/dash/dashd.conf (URL=...); that file is device-local and not committed.
FETCH_TRIES=12      # tries per wake
FETCH_WAIT=5        # seconds between tries (about a minute in total)
LOCK="$DIR/.fetch.lock"
URL="https://example.org/dashboard/dashboard-kindle.png"
[ -f "$DIR/dashd.conf" ] && . "$DIR/dashd.conf"

log(){ echo "$(date '+%m-%d %H:%M:%S') $*" >> "$LOG"; }

# True when two files have identical contents (cmp if present, else size compare).
same(){
  if command -v cmp >/dev/null 2>&1; then cmp -s "$1" "$2"; return $?; fi
  [ -f "$1" ] && [ -f "$2" ] || return 1
  [ "$(wc -c < "$1")" = "$(wc -c < "$2")" ]
}

# Copy the fetched dashboard into every screensaver slot, but only when it differs
# from what is already installed, to avoid a rootfs write on every wake.
install_slots(){
  [ -s "$IMG" ] || return 1
  if same "$IMG" "$SSDIR/bg_ss00.png"; then return 0; fi
  mount -o remount,rw / 2>/dev/null || { log "remount rw failed"; return 1; }
  n=0; for f in "$SSDIR"/bg_ss*.png; do rm -f "$f"; cp "$IMG" "$f" && n=$((n+1)); done
  mount -o remount,ro / 2>/dev/null
  log "installed dashboard into $n screensaver slots"
}

# Wi-Fi comes back a few seconds after wake, so a single try right at the wake event
# fails almost every time. Retry until the network is up, one fetch at a time.
fetch_if_stale(){
  now=$(date +%s); last=0; [ -f "$STAMP" ] && last=$(cat "$STAMP" 2>/dev/null || echo 0)
  [ $((now - last)) -lt "$FETCH_MIN_AGE" ] && return 1
  mkdir "$LOCK" 2>/dev/null || return 1
  try=1
  while [ "$try" -le "$FETCH_TRIES" ]; do
    if curl -sS --max-time 25 -o "$TMP" "$URL" 2>/dev/null && [ -s "$TMP" ]; then
      mv "$TMP" "$IMG"; chmod 666 "$IMG" 2>/dev/null; date +%s > "$STAMP"; log "fetched ok (try $try)"
      install_slots; rmdir "$LOCK"; return 0
    fi
    rm -f "$TMP"; try=$((try+1)); sleep "$FETCH_WAIT"
  done
  rmdir "$LOCK"; log "fetch failed after $FETCH_TRIES tries"; return 1
}

# Keep the screensaver module loaded so wake/unlock keeps working.
lipc-set-prop com.lab126.blanket load screensaver >/dev/null 2>&1
rmdir "$LOCK" 2>/dev/null   # a lock left by a killed fetch must not block later ones
log "dashd start pid $$ (palette slots; screensaver module draws dashboard)"
( fetch_if_stale ) &   # refresh once at startup
lipc-wait-event -m com.lab126.powerd '*' 2>/dev/null | while read evt rest; do
  case "$evt" in
    outOfScreenSaver) log "wake"; ( fetch_if_stale ) & ;;
  esac
done
