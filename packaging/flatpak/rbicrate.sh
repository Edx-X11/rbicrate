#!/bin/sh
# RBI Crate in its Flatpak: Java is in /app/jre, RBI Crate in /app/lib.
exec /app/jre/bin/java \
  -Dawt.useSystemAAFontSettings=lcd -Dswing.aatext=true -Dsun.java2d.uiScale.enabled=true \
  -jar /app/lib/rbicrate/rbicrate.jar "$@"
