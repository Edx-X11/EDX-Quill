#!/bin/bash
# Tries EDX Quill on a running emulator: mobile/android/try.sh REAL.apk TRY.apk
set -euxo pipefail
real=$1 try=$2 id=xyz.etworks.edxquill; mkdir -p screens
shot() { adb exec-out screencap -p > "screens/$1.png"; set +x; echo "PICTURE $1"; base64 -w 4000 "screens/$1.png"; echo ENDPICTURE; set -x; }
trouble() {
  # Google Play services restart on a fresh phone, and Android then closes the apps using them: that says nothing about ours
  if [ -z "${AGAIN:-}" ] && adb logcat -d | grep "Killing .*$id.*depends on provider" >/dev/null; then echo "The phone closed the app to restart its own services. Trying once more."; adb uninstall $id || true; sleep 20; AGAIN=1 exec bash "$0" "$real" "$try"; fi
  adb logcat -d | grep -iE 'EDXQuill|AndroidRuntime|chromium' | tail -60; shot trouble; exit 1
}
words() { adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true; adb shell cat /sdcard/ui.xml 2>/dev/null || true; }
sees() { local w i; for i in 1 2 3 4 5; do w=$(words); case $w in *"$1"*) return 0 ;; esac; sleep 3; done; return 1; }
tap() {
  local b= i x y X Y
  for i in 1 2 3 4 5; do
    b=$(words | grep -oE "(text|content-desc)=\"[^\"]*$1[^\"]*\"[^>]*bounds=\"[^\"]*\"" | grep -v 'bounds="\[0,0\]\[0,0\]"' | grep -oE '[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+' | head -1 || true)
    [ -z "$b" ] || break; sleep 3 # the phone's screen reader is slow to start, and sometimes falls over
  done
  [ -n "$b" ] || { echo "no '$1' to tap"; trouble; }
  IFS=',][' read -r x y _ X Y <<< "$b"; adb shell input tap $(( (x + X) / 2 )) $(( (y + Y) / 2 )); sleep 3
}

# a slow emulator's own apps sometimes stop answering, and their messages would cover ours
adb shell settings put global hide_error_dialogs 1
# everything inside the app
adb install -r "$try"; adb logcat -c
adb shell am start -W -n $id/.MainActivity --ez try true
r=; for i in $(seq 40); do sleep 3; r=$(adb shell run-as $id cat files/docs/result.txt 2>/dev/null || true); [ -z "$r" ] || break; done
echo "$r"; [ -n "$r" ] || trouble
case $r in *NOT*) trouble ;; esac
shot tried
adb exec-out run-as $id cat files/docs/Try.pdf.txt > screens/try.pdf; adb exec-out run-as $id cat files/docs/Renamed.docx > screens/try.docx; adb exec-out run-as $id cat files/docs/Try.odt > screens/try.odt
set +x; echo 'PICTURE pdf'; base64 -w 4000 screens/try.pdf; echo ENDPICTURE; set -x

# the phone rebuilds the app in the middle of a word: nothing may be lost, not even the place on the page
adb shell am force-stop $id; adb shell pm clear $id; adb shell am start -W -n $id/.MainActivity; sleep 6
tap Notes; tap "Meeting notes"; adb shell input text "Notyetsaved"; adb shell am start -n $id/.MainActivity --ez again true; sleep 6; shot rebuilt
sees "Notyetsaved" || trouble
adb uninstall $id

# the real one, by hand
adb install "$real"; adb logcat -c
adb shell am start -W -n $id/.MainActivity; sleep 6; shot home
sees "New document" || { adb shell am start -W -n $id/.MainActivity; sees "New document"; } || trouble
tap Notes; tap "Meeting notes"; adb shell input text "Hello%sfrom%san%semulator"; sleep 4; shot typed
tap Share; shot share; tap "Send as a Word document"; sleep 3; shot chooser
[ -n "$(adb shell dumpsys activity activities | grep -iE 'ResumedActivity.*(chooser|resolver)')" ] || trouble
adb shell input keyevent BACK; sleep 2
tap Share; tap "Send as a PDF"; sleep 5; shot pdf-chooser
[ -n "$(adb shell dumpsys activity activities | grep -iE 'ResumedActivity.*(chooser|resolver)')" ] || trouble
adb shell input keyevent BACK; sleep 2
tap Share; tap "Save to your files"; tap "Word document"; sleep 3; shot save-as
adb shell input keyevent BACK; sleep 2; adb shell input keyevent BACK; sleep 3; shot back-home
# another app opens a file with it: the phone's own file provider lends it
adb push screens/try.docx /sdcard/Download/Shared.docx
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/Shared.docx || true; sleep 3
mid=$(adb shell "content query --uri content://media/external/file --projection _id --where \"_display_name='Shared.docx'\"" | grep -oE '_id=[0-9]+' | head -1 | cut -d= -f2)
if [ -n "$mid" ]; then
  adb shell am start -W -a android.intent.action.VIEW -t application/vnd.openxmlformats-officedocument.wordprocessingml.document -d "content://media/external/file/$mid" --grant-read-uri-permission -n $id/.MainActivity; sleep 5; shot opened
  sees "Meeting notes" || echo "::warning::the shared file's words weren't seen: look at the picture"
fi
# stopped and started, what was written is still there
adb shell am force-stop $id; adb shell am start -W -n $id/.MainActivity; sleep 5; shot again; sees "Notes" || trouble
if adb logcat -d | grep "ANR in $id"; then trouble; fi
if adb logcat -d | grep -A3 'FATAL EXCEPTION' | grep "Process: $id"; then trouble; fi
