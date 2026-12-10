#!/usr/bin/env bash
# Headless self-test of the web demo: serves web/ on 127.0.0.1:8766, opens index.html?autotest=1 in headless
# Edge/Chromium (no GPU) and prints the HTAUTO console lines until AUTOTEST PASS/FAIL. Usage: web_src/run_autotest.sh [fast] [timeronly] [tourfull] [tickms=N]
set -u
HERE="$(cd "$(dirname "$0")/.." && pwd)"
PORT=8766
BROWSER="${BROWSER:-/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe}"
# args: fast -> &fast=1 (2x clips); timeronly -> &timeronly=1 (no rVFC/rAF, throttled window); tickms=N -> driver period
Q="autotest=1"
for A in "$@"; do case "$A" in fast) Q="$Q&fast=1";; tourfull) Q="$Q&tourfull=1";; timeronly) Q="$Q&timeronly=1";; tickms=*) Q="$Q&$A";; esac; done
echo "URL query: $Q"
LOG="$(mktemp)"; PROFILE="$(mktemp -d)"
(cd "$HERE/web" && exec python -m http.server $PORT --bind 127.0.0.1 >/dev/null 2>&1) & SRV=$!
sleep 1
"$BROWSER" --headless=new --disable-gpu --no-first-run --mute-audio --autoplay-policy=no-user-gesture-required \
  --user-data-dir="$PROFILE" --enable-logging=stderr --v=0 --window-size=1280,900 \
  "http://127.0.0.1:$PORT/index.html?$Q" 2>"$LOG" & BR=$!
START=$(date +%s); SEEN=0
while :; do
  N=$(grep -c 'HTAUTO' "$LOG" 2>/dev/null || true)
  if [ "$N" -gt "$SEEN" ]; then grep 'HTAUTO' "$LOG" | sed -e 's/.*"HTAUTO \(.*\)", source.*/\1/' | tail -n +$((SEEN + 1)); SEEN=$N; fi
  grep -q 'AUTOTEST \(PASS\|FAIL\)' "$LOG" && break
  [ $(( $(date +%s) - START )) -gt 240 ] && { echo "TIMEOUT (no AUTOTEST line after 240 s)"; grep -i 'error\|uncaught' "$LOG" | tail -5; break; }
  sleep 1
done
kill $BR 2>/dev/null; taskkill //F //T //PID $BR >/dev/null 2>&1; kill $SRV 2>/dev/null
grep -q 'AUTOTEST PASS' "$LOG"; RC=$?
rm -rf "$PROFILE" "$LOG" 2>/dev/null
exit $RC
