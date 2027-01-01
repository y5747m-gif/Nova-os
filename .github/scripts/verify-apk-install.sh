#!/usr/bin/env bash
# Called by android-emulator-runner, whose `script` input runs EACH line in a
# separate `sh -c`. Keep the workflow input to a single invocation of this file.
set -euo pipefail

old_apk=website/public/SoundASO.apk
new_apk=android/app/build/outputs/apk/debug/app-debug.apk
package=com.safa.app.debug

if [[ -f "$old_apk" ]]; then
    echo 'Installing the APK currently published on the website...'
    adb install "$old_apk"
    echo 'Trying an in-place upgrade...'
    if install_log=$(adb install -r "$new_apk" 2>&1); then
        echo "$install_log"
        echo 'In-place upgrade passed.'
    else
        echo "$install_log"
        case "$install_log" in
            *INSTALL_FAILED_UPDATE_INCOMPATIBLE*)
                echo 'Expected debug-signature conflict; testing fresh install instead.' ;;
            *) echo 'Unexpected upgrade error.' >&2; exit 1 ;;
        esac
        adb uninstall "$package"
        adb install "$new_apk"
        echo 'Fresh install after uninstall passed.'
    fi
else
    adb install "$new_apk"
    echo 'Fresh install passed.'
fi

adb shell am start -W -n "$package/com.safa.app.MainActivity"
sleep 5
pid=$(adb shell pidof "$package" || true)
if [[ -z "$pid" ]]; then
    adb logcat -d -t 2500 | grep -A 25 -E "FATAL EXCEPTION|Process: $package" | tail -100 || true
    echo 'App did not stay open after launch.' >&2
    exit 1
fi
echo "App is running (PID $pid)."
