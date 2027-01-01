#!/bin/bash
# Builds EDX Quill for iPhone and iPad on a Mac with Xcode. No Xcode project is needed.
#   mobile/ios/build.sh VERSION OUT.ipa          for devices: not signed, so a sideloading app has to sign it
#   mobile/ios/build.sh VERSION OUT.app sim      for the simulator, with what try.sh needs
set -euo pipefail
cd "$(dirname "$0")"
version=${1:?version} out=${2:?output}
case $out in /*) ;; *) out=$OLDPWD/$out ;; esac
sdk=iphoneos target=arm64-apple-ios15.0
[ "${3:-}" = sim ] && sdk=iphonesimulator target=arm64-apple-ios15.0-simulator
sys=$(xcrun --sdk $sdk --show-sdk-path)
w=$(mktemp -d); trap 'rm -rf "$w"' EXIT
app="$w/Payload/EDXQuill.app"; mkdir -p "$app"
xcrun --sdk $sdk swiftc -O -parse-as-library -target $target -sdk "$sys" App.swift \
  -framework UIKit -framework WebKit -framework PhotosUI -framework UniformTypeIdentifiers -o "$app/EDXQuill"
cp Info.plist Icon-*.png "$app/"
cp -R ../web "$app/web"; rm -f "$app/web/sw.js"
[ "${3:-}" = sim ] && cp ../test/try.js ../../src/test/resources/samples/rich.doc "$app/web/"
printf APPL???? > "$app/PkgInfo"
plutil -replace CFBundleShortVersionString -string "${version%%-*}" "$app/Info.plist"
plutil -replace CFBundleVersion -string "${version%%-*}" "$app/Info.plist"
platform=iPhoneOS; [ $sdk = iphonesimulator ] && platform=iPhoneSimulator
plutil -insert CFBundleSupportedPlatforms -json "[\"$platform\"]" "$app/Info.plist"
plutil -convert binary1 "$app/Info.plist"
mkdir -p "$(dirname "$out")"
if [ "${3:-}" = sim ]; then
  codesign -s - "$app"; rm -rf "$out"; cp -R "$app" "$out"
else
  rm -f "$out"; (cd "$w" && zip -qry "$out" Payload)
fi
ls -ld "$out"
