#!/usr/bin/env bash
set -euo pipefail

openbox --sm-disable &
window_manager_pid=$!
trap 'kill "$window_manager_pid" 2>/dev/null || true' EXIT

for (( attempt = 0; attempt < 50; attempt++ )); do
    if xprop -root _NET_SUPPORTING_WM_CHECK | grep -q 'window id'; then
        ./mvnw -B -ntp "$@"
        exit
    fi
    sleep 0.1
done

echo 'Openbox did not start on the virtual display.' >&2
exit 1
