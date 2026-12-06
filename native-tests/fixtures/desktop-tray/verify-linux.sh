#!/usr/bin/env bash
set -euo pipefail

app=$(cd -- "$(dirname -- "$0")" && pwd)
target="$app/target"
archive="$target/desktop-tray-1.jar"
if [[ $# -lt 1 || $# -gt 2 ]]; then
    echo "Usage: $0 jvm|native [headless|unavailable|tray]" >&2
    exit 2
fi
case ${2:-} in
    ""|headless|unavailable|tray) ;;
    *) echo "Unknown tray mode: $2" >&2; exit 2 ;;
esac
classpath=$(cat "$target/runtime-classpath")
case ${1:-} in
    jvm)
        command=(java -Dprism.order=sw -cp "$archive:$classpath" de.neitzel.lib.nativetray.TrayContract)
        java_options=()
        ;;
    native)
        executable="$target/app/desktop-tray"
        command=(env -u JAVA_HOME -u LD_LIBRARY_PATH "$executable")
        java_options=(-XX:MissingRegistrationReportingMode=Exit -Dprism.order=sw)
        ;;
    *)
        echo "Usage: $0 jvm|native [headless|unavailable|tray]" >&2
        exit 2
        ;;
esac

run=$(mktemp -d "$target/tray-run.XXXXXXXX")
mkdir "$run/work"
printf 'Run directory: %s\n' "$run"
fx_archive=$(tr ":" "\n" <<< "$classpath" | awk '/\/de\/neitzel\/lib\/fx\/[^/]+\/fx-[^/]+\.jar$/ { print; exit }')
sha256sum "$archive" "$fx_archive" | tee "$run/sha256"
if [[ $1 == native ]]; then
    sha256sum "$executable" | tee -a "$run/sha256"
    distribution=${executable%/*}
    find "$distribution" -maxdepth 1 \( -type f -o -type l \) -name '*.so*' -print | sort > "$run/sidecars"
    {
        LD_LIBRARY_PATH="$distribution" ldd "$executable"
        while IFS= read -r library; do
            printf '\n%s\n' "$library"
            LD_LIBRARY_PATH="$distribution" ldd "$library"
        done < "$run/sidecars"
    } > "$run/libraries"
    while IFS= read -r library; do sha256sum "$library"; done < "$run/sidecars" >> "$run/sha256"
    if grep -F '=> not found' "$run/libraries"; then
        echo "Unresolved desktop tray native libraries in $run/libraries" >&2
        exit 1
    fi
fi

for mode in headless unavailable tray; do
    if [[ -n ${2:-} && $mode != "$2" ]]; then continue; fi
    if [[ $mode == tray ]]; then
        mkdir "$run/tray"
        (cd "$run/work" &&
            timeout --kill-after=5s 45s xvfb-run -a python3 "$app/drive-linux.py" "$run/tray" \
                "${command[@]}" "${java_options[@]}")
    else
        awt_headless=false
        if [[ $mode == headless ]]; then awt_headless=true; fi
        if [[ $1 == jvm ]]; then
            invocation=(java "-Djava.awt.headless=$awt_headless" "${command[@]:1}")
        else
            invocation=("${command[@]}" "${java_options[@]}" "-Djava.awt.headless=$awt_headless")
        fi
        status=0
        (cd "$run/work" && timeout --kill-after=5s 45s sh "$app/../../run-with-xvfb.sh" "${invocation[@]}" "$mode") \
            > "$run/$mode.stdout" 2> "$run/$mode.stderr" || status=$?
        cat "$run/$mode.stdout"
        cat "$run/$mode.stderr" >&2
        if (( status != 0 )); then exit "$status"; fi
        grep -Fxq "Desktop tray $mode passed" "$run/$mode.stdout"
    fi
    printf '[native-test] PASS run=%s runtime=%s case=DesktopTray[%s]\n' "${run##*/}" "$1" "$mode"
done
