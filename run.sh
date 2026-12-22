#!/bin/bash
# Usage: SERIAL=<device> ./run.sh <mode> <starts> [seconds] [launchMs] [ui|bg]
set -uo pipefail
MODE=$1; STARTS=$2; SECONDS_PER_RUN=${3:-8}; LAUNCH_MS=${4:-5000}; HOW=${5:-bg}
PKG=com.example.bugsnagrepro
ADB=(adb); [[ -n "${SERIAL:-}" ]] && ADB=(adb -s "$SERIAL")
OUT=results/$(date +%m%d-%H%M%S)-$MODE; mkdir -p "$OUT"
crashes=0; finished=0
for ((i = 1; i <= STARTS; i++)); do
    "${ADB[@]}" shell am force-stop $PKG
    since=$("${ADB[@]}" shell "date +'%m-%d %H:%M:%S.000'" | tr -d '\r')
    extras="--es mode $MODE --ei seconds $SECONDS_PER_RUN --ei launchMs $LAUNCH_MS"
    if [[ $HOW == ui ]]; then
        "${ADB[@]}" shell am start -n $PKG/.MainActivity $extras >/dev/null
    else
        "${ADB[@]}" shell am broadcast -f 0x10000020 -n $PKG/.StartReceiver $extras >/dev/null
    fi
    status=timeout
    for ((t = 0; t < (SECONDS_PER_RUN + 10) * 2; t++)); do
        sleep 0.5
        log=$("${ADB[@]}" logcat -d -b main,crash -T "$since" 2>/dev/null | grep -E "BugsnagRepro|Fatal signal|>>> $PKG|DEBUG  *:" || true)
        if grep -q ">>> $PKG" <<<"$log"; then sleep 1; status=crash; break; fi
        if grep -q "DONE mode=$MODE" <<<"$log"; then status=finished; break; fi
    done
    "${ADB[@]}" logcat -d -b main,crash -T "$since" 2>/dev/null | grep -E "BugsnagRepro|Bugsnag |BugsnagNDK|Fatal signal|DEBUG  *:|AndroidRuntime" | grep -v "failed to readlink" > "$OUT/$i.log"
    [[ $status == crash ]] && crashes=$((crashes + 1))
    [[ $status == finished ]] && finished=$((finished + 1))
    [[ $status != finished || $STARTS -le 10 ]] && echo "run $i: $status; $(grep -E 'DONE|PROGRESS' "$OUT/$i.log" | tail -1 | sed 's/.*BugsnagRepro: //')"
done
echo "mode=$MODE starts=$STARTS finished=$finished crashes=$crashes logs=$OUT"
"${ADB[@]}" shell am force-stop $PKG
