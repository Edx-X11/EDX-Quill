#!/bin/sh
# EDX Quill in its Flatpak: Java is in /app/jre, EDX Quill in /app/lib.
exec /app/jre/bin/java \
  -Dawt.useSystemAAFontSettings=lcd -Dswing.aatext=true -Dsun.java2d.uiScale.enabled=true \
  -jar /app/lib/edx-quill/edx-quill.jar "$@"
