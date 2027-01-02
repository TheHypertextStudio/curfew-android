#!/usr/bin/env bash
# Temporary: see .github/workflows/icon-pictures.yml.
set -x
mkdir -p out
shot() { sleep 3; adb exec-out screencap -p > "out/$1.png"; }
adb root; sleep 5; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
app=$(find app/build/outputs/apk -name '*plain*debug*.apk' ! -name '*androidTest*' | head -1)
tests=$(find app/build/outputs/apk -name '*androidTest*.apk' | head -1)
adb install -r -g "$app" && adb install -r -g "$tests" || exit 1
runner=$(adb shell pm list instrumentation | tr -d '\r' | grep curfew | head -1 | sed 's/instrumentation:\([^ ]*\).*/\1/')
package=$(adb shell pm list instrumentation | tr -d '\r' | grep curfew | head -1 | sed 's/.*target=\([^)]*\)).*/\1/')
adb shell am instrument -w -e class studio.hypertext.curfew.ui.LauncherIconInstrumentedTest "$runner" | tee out/tests.txt
adb exec-out run-as "$package" cat files/launcher-icon-review.png > out/launcher-icon-review.png
adb shell input keyevent KEYCODE_HOME; sleep 5
shot home-before
size=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); w=${size%x*}; h=${size#*x}
adb shell input swipe $((w/2)) $((h*8/10)) $((w/2)) $((h*2/10)) 300
shot drawer
adb shell uiautomator dump /sdcard/u.xml; adb pull /sdcard/u.xml out/drawer.xml
at=$(python3 - <<'P'
import re
x=open('out/drawer.xml').read()
m=re.search(r'<node[^>]*(?:text|content-desc)="Curfew[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else None
P
)
adb shell input draganddrop $at $((w/2)) $((h*45/100)) 4000
adb shell input keyevent KEYCODE_HOME
shot home-color
for path in icon_themed set_icon_themed; do
  adb shell content update --uri "content://com.google.android.apps.nexuslauncher.grid_control/$path" --bind boolean_value:b:true
done
shot home-themed
adb shell cmd uimode night yes
shot home-themed-dark
adb shell am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d "package:$package"
shot app-info
exit 0
