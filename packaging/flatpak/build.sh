#!/bin/sh
# Builds EDX Quill inside flatpak-builder: compiles with the OpenJDK SDK extension, then installs the jar,
# launcher, icons, desktop file and app description under /app. EDX_QUILL_VERSION and EDX_QUILL_DATE come
# from the manifest.
set -eu
JDK=/usr/lib/sdk/openjdk21/bin
mkdir -p build/classes
"$JDK/javac" --release 21 -encoding UTF-8 -nowarn -d build/classes $(find src/main/java -name '*.java')
if [ -d src/main/resources ]; then cp -r src/main/resources/. build/classes/; fi
printf 'Main-Class: io.github.edxx11.quill.Main\nImplementation-Title: EDX Quill\nImplementation-Version: %s\n' "$EDX_QUILL_VERSION" > build/manifest.txt
"$JDK/jar" --create --file build/edx-quill.jar --manifest build/manifest.txt -C build/classes .
install -Dm644 build/edx-quill.jar /app/lib/edx-quill/edx-quill.jar
install -Dm755 packaging/flatpak/edx-quill.sh /app/bin/edx-quill

ID=io.github.Edx_X11.EDX_Quill
"$JDK/java" -Djava.awt.headless=true -cp build/classes io.github.edxx11.quill.ui.IconExport build/icons
for s in 64 128 256 512; do
  install -Dm644 "build/icons/edx-quill-$s.png" "/app/share/icons/hicolor/${s}x${s}/apps/$ID.png"
done
install -Dm644 "packaging/flatpak/$ID.desktop" "/app/share/applications/$ID.desktop"
sed -e "s/@VERSION@/$EDX_QUILL_VERSION/g" -e "s/@DATE@/$EDX_QUILL_DATE/g" "packaging/flatpak/$ID.metainfo.xml" > build/metainfo.xml
install -Dm644 build/metainfo.xml "/app/share/metainfo/$ID.metainfo.xml"
