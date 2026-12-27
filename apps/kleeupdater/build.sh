#!/bin/bash
# KleeUpdater APK derleme. Ayrintilar kleetoys/build.sh ile ayni (SESL, Java 21, ~/.cache'te derleme). Imza anahtari KleeToys ile ortak.
set -eo pipefail
cd "$(dirname "$0")"; W=~/.cache/kleeupdater-build; SDK=~/Android/Sdk; BT=$SDK/build-tools/36.0.0; [ -d "$BT" ] || BT=$(ls -d $SDK/build-tools/3[5-7]* | tail -1)
JDK=$(ls -d /usr/lib/jvm/java-21-openjdk ~/.cache/kleetoys-jdk/jdk-21* 2>/dev/null | head -1 || true); [ -n "$JDK" ] || { echo "Java 21 gerekli"; exit 1; }
GRADLE=$(ls -d ~/.gradle/wrapper/dists/gradle-9.4.1-bin/*/gradle-9.4.1/bin/gradle | head -1)
mkdir -p "$W"; rsync -a --delete src res "$W/"; cp -- *.kts proguard.pro gradle.properties AndroidManifest.xml "$W/"; cp ../kleetoys/kleetoys.jks "$W/klee.jks"
rm -f "$W"/build/outputs/apk/release/*.apk
(cd "$W" && GITHUB_TOKEN=$(gh auth token) JAVA_HOME="$JDK" ANDROID_HOME=$SDK "$GRADLE" -q assembleRelease)
mkdir -p build; cp "$W"/build/outputs/apk/release/*.apk build/KleeUpdater.apk
"$BT/apksigner" verify --print-certs build/KleeUpdater.apk | grep SHA-256 | head -1; ls -l build/KleeUpdater.apk
