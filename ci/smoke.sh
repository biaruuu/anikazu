#!/usr/bin/env bash
APK=$(find app/build/outputs/apk -name "*.apk" | head -1)
echo "APK=$APK"
adb install -r "$APK" || exit 1
PKG=$(adb shell pm list packages | grep -i anikazu | head -1 | cut -d: -f2 | tr -d "\r")
echo "PKG=$PKG"
for round in 1 2 3 4; do
  adb logcat -c
  adb shell am force-stop $PKG
  adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
  sleep 25
  adb logcat -d -b crash > crash$round.log || true
  adb logcat -d | grep -E "AndroidRuntime|FATAL|xcrash|CrashHandler|ThemeManager" > runtime$round.log || true
  adb exec-out screencap -p > screen$round.png || true
done
adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" > top.log || true
for f in crash1.log crash2.log crash3.log crash4.log; do echo "=== $f ==="; grep -E "Caused by|Exception|Error|Resources|biaruuu" $f | cut -c1-300 | head -30; done
adb logcat -d | grep -iE "anikazu|awery" | grep -E " E | W " | head -40
adb logcat -d | grep NativeCpp | head -3
exit 0
