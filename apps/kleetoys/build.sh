#!/bin/bash
# KleeToys APK derleme. One UI kutuphanesi (SESL) GitHub Packages'tan gelir: `gh` oturumunda read:packages izni gerekir.
# Xiaomi dosyalari xiaomi/ altinda yerel; repoya girmez. Proje yolundaki '*' Gradle'i bozdugu icin derleme ~/.cache'te yapilir.
set -eo pipefail
cd "$(dirname "$0")"
W=~/.cache/kleetoys-build; SDK=~/Android/Sdk; BT=$SDK/build-tools/36.0.0; [ -d "$BT" ] || BT=$(ls -d $SDK/build-tools/3[5-7]* | tail -1)
NDK=$SDK/ndk/27.3.13750724/toolchains/llvm/prebuilt/linux-x86_64/bin
# SESL Java 21 ile derlenmis; sistemde 21 yoksa tasinabilir Temurin 21 (~/.cache/kleetoys-jdk) kullanilir
JDK=$(ls -d /usr/lib/jvm/java-21-openjdk ~/.cache/kleetoys-jdk/jdk-21* 2>/dev/null | head -1 || true)
[ -n "$JDK" ] || { echo "Java 21 gerekli"; exit 1; }
GRADLE=$(ls -d ~/.gradle/wrapper/dists/gradle-9.4.1-bin/*/gradle-9.4.1/bin/gradle | head -1)
python3 tools/gen_strings.py res >/dev/null
[ -f kleetoys.jks ] || { echo "kleetoys.jks yok: imza degisirse telefondaki uygulama guncellenemez"; exit 1; }
mkdir -p "$W"
rsync -a --delete src res "$W/"
cp -- *.kts proguard.pro gradle.properties AndroidManifest.xml kleetoys.jks "$W/"
rm -rf "$W/gen"; mkdir -p "$W/gen/jniLibs/arm64-v8a" "$W/gen/assets"
"$NDK/aarch64-linux-android33-clang" -shared -fPIC -O2 -Wl,-z,max-page-size=16384 -o "$W/gen/jniLibs/arm64-v8a/libxled.so" jni/xled.c -llog -ldl
if [ -f xiaomi/libmis_audioled.so ]; then cp xiaomi/libmis_audioled.so "$W/gen/jniLibs/arm64-v8a/"; fi
if [ -f xiaomi/mis_audioled_configs.bin ]; then cp xiaomi/mis_audioled_configs.bin "$W/gen/assets/"; fi
rm -f "$W"/build/outputs/apk/release/*.apk
(cd "$W" && GITHUB_TOKEN=$(gh auth token) JAVA_HOME="$JDK" ANDROID_HOME=$SDK "$GRADLE" -q assembleRelease)
mkdir -p build; cp "$W"/build/outputs/apk/release/*.apk build/KleeToys.apk
"$BT/apksigner" verify --print-certs build/KleeToys.apk | grep SHA-256 | head -1
ls -l build/KleeToys.apk
