#!/bin/bash
# Ana vbmeta'ya boot ve vendor yama tarihini ekler, AOSP test anahtariyla yeniden imzalar. flags=3 (dogrulama kapali) kalir.
# Neden: flags=3 iken onyukleyici boot/vbmeta_vendor'u okumuyor, tarihler 0 kaliyor ve Google donanim anahtarini 400 ile reddediyor
# ("boot_patch_level `0` should be in the format YYYYMMDD").
# Kullanim: make_vbmeta.sh <images dizini> <cikti.img>     Cikti DUZ yazilir: fastboot flash vbmeta_X (--disable-* secenekleri imzayi bozar).
set -euo pipefail
I=$(realpath "$1"); O=$(realpath -m "$2"); KEY=${AVB_KEY:?AOSP external/avb/test/data/testkey_rsa4096.pem yolu}
prop(){ avbtool info_image --image "$1" | sed -n "s/.*Prop: $2 -> '\(.*\)'/\1/p"; }
B=$(prop "$I/boot.img" com.android.build.boot.security_patch); V=$(prop "$I/vbmeta_vendor.img" com.android.build.vendor.security_patch)
for d in "$B" "$V"; do [[ $d =~ ^20[0-9]{2}-[01][0-9]-[0-3][0-9]$ ]] || { echo "DUR: yama tarihi okunamadi ('$d')"; exit 1; }; done
[ -z "$(prop "$I/vbmeta.img" com.android.build.boot.security_patch)" ] || { echo "DUR: girdi zaten tarihli"; exit 1; }
mkdir -p "$(dirname "$O")"
avbtool make_vbmeta_image --output "$O" --algorithm SHA256_RSA4096 --key "$KEY" --flags 3 --padding_size 4096 \
  --include_descriptors_from_image "$I/vbmeta.img" --prop "com.android.build.boot.security_patch:$B" --prop "com.android.build.vendor.security_patch:$V"
echo "boot $B  vendor $V"; sha256sum "$O"
