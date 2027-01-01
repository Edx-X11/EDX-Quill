#!/bin/bash
# Tries EDX Quill on a simulated iPhone: mobile/ios/try.sh EDXQuill.app
set -euxo pipefail
app=$1 bid=xyz.etworks.edxquill; mkdir -p screens
id=$(xcrun simctl list devices available -j | python3 -c 'import json,sys; d=json.load(sys.stdin)["devices"]; print([x["udid"] for k in sorted(d) if "iOS" in k for x in d[k] if x["name"].startswith("iPhone")][-1])')
xcrun simctl boot "$id" || true
xcrun simctl bootstatus "$id" -b
shot() { xcrun simctl io "$id" screenshot "screens/$1.png"; sips -Z 1000 "screens/$1.png" --out screens/small.png >/dev/null; set +x; echo "PICTURE $1"; base64 -b 4000 -i screens/small.png; echo ENDPICTURE; set -x; }
xcrun simctl install "$id" "$app"
xcrun simctl launch "$id" $bid --try
docs="$(xcrun simctl get_app_container "$id" $bid data)/Documents"
r=; for i in $(seq 40); do sleep 3; r=$(cat "$docs/result.txt" 2>/dev/null || true); [ -z "$r" ] || break; done
echo "$r"; shot tried
[ -n "$r" ] || { xcrun simctl spawn "$id" log show --last 3m --predicate 'process == "EDXQuill"' | grep -v "^Filter" | tail -60; ls -la "$docs"; exit 1; }
cp "$docs/Try.pdf.txt" screens/try-ios.pdf || true; cp "$docs/Renamed.docx" screens/try-ios.docx || true
set +x; echo "PICTURE pdf"; base64 -b 4000 -i screens/try-ios.pdf; echo ENDPICTURE; set -x
case $r in *NOT*) exit 1 ;; esac
xcrun simctl terminate "$id" $bid; xcrun simctl launch "$id" $bid; sleep 7; shot home
