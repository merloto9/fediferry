#!/usr/bin/env bash
#
# Installs the minified release build on the connected device or emulator and
# checks that it starts, twice: on a fresh install, and again on the data the
# first start left. The instrumented tests run the debug build, so a class R8
# removed by mistake shows up only here.
#
#     scripts/app-smoke-test.sh app/build/outputs/apk/release/app-release-unsigned.apk
#     scripts/app-smoke-test.sh fediferry-1.2.3.apk fediferry-1.2.2.apk
#
# With a second APK, the release before, that one is installed and started
# first and the APK under test then updates it in place, as Obtainium does. It
# has to be signed as a release is.
#
# PACKAGE is the application ID to test, app.fediferry unless set; the nightly
# build is app.fediferry.nightly.
#
# With one APK, it is signed with the public debug key, for this test only. Needs
# ANDROID_HOME, and removes an installed FediFerry with its data.

set -euo pipefail

apk=${1:?APK to test}
previous=${2:-}
package=${PACKAGE:-app.fediferry}

root=$(cd "$(dirname "$0")/.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

fail() {
    echo "::error::app smoke test: $*"
    echo "--- crash log ---"
    adb logcat -b crash -d | tail -80 || true
    exit 1
}

start() {
    adb logcat -b crash -c
    adb shell am force-stop "$package"
    out=$(adb shell am start -W -n "$package/app.fediferry.MainActivity" 2>&1) || fail "$1: am start failed: $out"
    grep -q "Status: ok" <<<"$out" || fail "$1: the app did not open: $out"
    # Long enough for the database, settings and background work to come up.
    sleep 10
    crashes=$(adb logcat -b crash -d)
    if grep -qE "Process: $package(,|:|\$)" <<<"$crashes"; then fail "$1: the app crashed"; fi
    adb shell pidof "$package" >/dev/null || fail "$1: the app is no longer running"
    echo "$1: ok"
}

version() {
    adb shell dumpsys package "$package" | tr -d '\r' | awk -F= '/^ *versionName=/ && !v { v = $2 } END { print v }'
}

adb uninstall "$package" >/dev/null 2>&1 || true

if [ -n "$previous" ]; then
    adb install "$previous" || fail "the release before does not install"
    before=$(version)
    start "release before ($before)"
    adb install -r "$apk" || fail "the APK does not update $before"
    start "updated from $before to $(version)"
    start "second start"
    echo "App update test passed"
    exit 0
fi

tools=${BUILD_TOOLS:-$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -1)}
"$tools/zipalign" -p -f 4 "$apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$root/keystore/debug.keystore" --ks-pass pass:android \
    --ks-key-alias androiddebugkey --key-pass pass:android \
    --out "$work/smoke.apk" "$work/aligned.apk"

adb install "$work/smoke.apk" || fail "the release build does not install"

start "first start"
start "second start"

echo "App smoke test passed"
