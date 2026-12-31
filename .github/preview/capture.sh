set -euo pipefail
mkdir -p preview
trap 'adb logcat -d -s AndroidRuntime:E InboxTest:I Messages:W > preview/errors.txt' EXIT
adb install app/build/outputs/apk/foss/debug/*.apk
adb shell am start -W -n org.fossify.messages.debug/org.fossify.messages.PreviewActivity
wait_for_marker() {
    for attempt in {1..90}; do
        logs=$(adb logcat -d -s InboxTest:I AndroidRuntime:E)
        if [[ "$logs" == *"FATAL EXCEPTION"* ]]; then echo "$logs"; return 1; fi
        if [[ "$logs" == *"$1"* ]]; then return 0; fi
        sleep 0.5
    done
    echo "Timeout waiting for $1"
    return 1
}
wait_for_marker preview-ready
adb shell uiautomator dump /sdcard/window.xml
adb pull /sdcard/window.xml preview/window.xml
adb exec-out screencap -p > preview/dictation.png
grep -q 'See you in ten minutes' preview/window.xml
if grep -q 'I am I' preview/window.xml; then exit 1; fi
pkg=org.fossify.messages.debug
adb shell cmd role add-role-holder android.app.role.SMS "$pkg"
adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
adb shell pm grant "$pkg" android.permission.READ_CONTACTS
adb shell pm grant "$pkg" android.permission.READ_PHONE_STATE
adb shell am start -W -n "$pkg/org.fossify.messages.InboxCheckActivity"
for round in 1 2 3; do
    wait_for_marker "ready-$round"
    adb emu sms send 5551234567 "incoming$round"
done
wait_for_marker passed
