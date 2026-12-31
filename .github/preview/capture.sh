set -euo pipefail
mkdir -p preview
trap 'adb logcat -d -s AndroidRuntime:E > preview/errors.txt' EXIT
adb install app/build/outputs/apk/foss/debug/*.apk
adb shell am start -W -n org.fossify.messages.debug/org.fossify.messages.PreviewActivity
adb shell uiautomator dump /sdcard/window.xml
adb pull /sdcard/window.xml preview/window.xml
adb exec-out screencap -p > preview/dictation.png
grep -q 'See you in ten minutes' preview/window.xml
if grep -q 'I am I' preview/window.xml; then exit 1; fi
