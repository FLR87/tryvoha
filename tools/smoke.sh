set -x; mkdir -p o; A=ua.flr.tryvoha
adb install app/out/tryvoha.apk; adb shell pm grant $A android.permission.POST_NOTIFICATIONS; adb shell dumpsys deviceidle whitelist +$A
adb shell settings put global auto_time_zone 0; adb shell cmd alarm set-timezone Europe/Kiev; adb logcat -c
adb shell am start -W -n $A/.MainActivity; sleep 20; adb shell input tap 540 807; sleep 45; adb exec-out screencap -p > o/1.png
adb shell input swipe 500 1800 500 900 400; sleep 3; adb exec-out screencap -p > o/2.png
adb shell input swipe 500 2000 500 200 200; sleep 2; adb shell input swipe 500 2000 500 200 200; sleep 2;adb exec-out screencap -p > o/3.png
adb shell cmd statusbar expand-notifications; sleep 3; adb exec-out screencap -p > o/4.png; adb shell cmd statusbar collapse
adb shell dumpsys notification --noredact | grep -E "android.(title|text|showChrono)" > o/notif.txt
adb root; sleep 4; adb shell cat /data/data/$A/shared_prefs/tryvoha.xml > o/prefs.txt
# той самий день, але пізно: має прийти підсумок
adb shell settings put global auto_time 0; adb shell date $(TZ=Europe/Kiev date +%m%d)2356$(date +%Y).00; sleep 70
adb shell dumpsys notification --noredact | grep -E "android.(title|text)=" > o/late.txt
adb logcat -d | grep -E "FATAL|tryvoha|chromium.*ERROR|CONSOLE" | grep -v ziparchive | tail -40 > o/log.txt; true
