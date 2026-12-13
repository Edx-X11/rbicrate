#!/bin/sh
# Builds RBI Crate inside flatpak-builder (offline, so no Gradle): compiles both modules with the OpenJDK SDK
# extension, makes the runnable jar, and installs it with the launcher, icons, desktop file, MIME type and app
# description under /app. RBICRATE_VERSION and RBICRATE_DATE come from the manifest.
set -eu
JDK=/usr/lib/sdk/openjdk21/bin
ID=xyz.etworks.rbicrate
mkdir -p build/classes
"$JDK/javac" --release 21 -encoding UTF-8 -nowarn -d build/classes \
  $(find rbicrate-core/src/main/java rbicrate-app/src/main/java -name '*.java')
printf 'Main-Class: xyz.etworks.rbicrate.app.Main\nImplementation-Title: RBI Crate\nImplementation-Version: %s\n' "$RBICRATE_VERSION" > build/manifest.txt
"$JDK/jar" --create --file build/rbicrate.jar --manifest build/manifest.txt -C build/classes .
install -Dm644 build/rbicrate.jar /app/lib/rbicrate/rbicrate.jar
install -Dm755 packaging/flatpak/rbicrate.sh /app/bin/rbicrate

"$JDK/java" -Djava.awt.headless=true -cp build/classes xyz.etworks.rbicrate.app.ui.IconExport build/icons
for s in 64 128 256 512; do
  install -Dm644 "build/icons/rbicrate-$s.png" "/app/share/icons/hicolor/${s}x${s}/apps/$ID.png"
done
install -Dm644 packaging/icons/rbicrate.svg "/app/share/icons/hicolor/scalable/apps/$ID.svg"
install -Dm644 "packaging/flatpak/$ID.desktop" "/app/share/applications/$ID.desktop"
install -Dm644 packaging/linux/x-rbicrate.xml "/app/share/mime/packages/$ID.xml"
sed -e "s/@VERSION@/$RBICRATE_VERSION/g" -e "s/@DATE@/$RBICRATE_DATE/g" packaging/linux/$ID.metainfo.xml > build/metainfo.xml
install -Dm644 build/metainfo.xml "/app/share/metainfo/$ID.metainfo.xml"
