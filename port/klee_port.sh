#!/system/bin/sh
# klee: Samsung system + Xiaomi vendor uyum baglari. Kendi SELinux alani: kleeport (Enforcing). Yazilabilir dizinden hicbir sey okumaz/calistirmaz.
#   boot  : post-fs-data'da, HAL ve zygote'tan once (init bitmesini bekler)
#   serve : arka plan (Bluetooth, SIM turu, gec gelen sysfs siniflari)
#   sf    : boot_completed'da SurfaceFlinger donanim katmanlarini kapatir (menu animasyonu bozulmasi)
L(){ log -t klee_port "$*"; }
b(){ if [ -f "$1" ] && [ -f "$2" ]; then mount -o bind "$1" "$2" && L "ok $2" || L "HATA $2"; else L "YOK $1 -> $2"; fi; }
# Ana zygote64 (ebeveyni init). pidof, o an catallanan cocugu da dondurebilir
z(){ for p in $(pidof zygote64); do read -r _ _ _ pp _ < /proc/$p/stat && [ "$pp" = 1 ] && { echo $p; return; }; done 2>/dev/null; }
# Dosyayi zygote'un baglama alaninda bagla; gecici hatada yeniden dene: ad kaynak hedef
zb(){ for i in 1 2 3 4 5; do Z=$(z); [ -n "$Z" ] && nsenter -t $Z -m -- mount -o bind "$2" "$3" && { L "ok $1 (zygote $Z, deneme $i)"; return; }; sleep 0.5; done; L "HATA $1 (zygote $Z)"; }
E=/system/etc; FP="6.25,0,0,11.59,0,0,0,14.0"
case "$1" in
boot)
  # RIL yamalari (SMS, MMS, gelen arama) + Dolby (Samsung motoru 3.14 bicimli ayar ister)
  for f in $E/klee_vendor/lib64/*.so; do b "$f" /vendor/lib64/${f##*/}; done
  b $E/klee_dolby/dax-default.xml /vendor/etc/dolby/dax-default.xml
  # Ses: Samsung AIDL donusumu MTK OUT_FM portunu tanimiyor -> FM'siz ayar; Bluetooth A2DP birincil modulde (DSP offload)
  for f in audio_policy_configuration_a2dp_offload_enable_cg_enable_cts.xml audio_policy_configuration.xml bluetooth_a2dp_offload_ums_offload_audio_policy_configuration.xml; do
    b $E/klee_audio/$f /vendor/etc/$f; done
  setprop persist.bluetooth.a2dp_offload.disabled false
  # Yuz tanima (Xiaomi mifaced, dash odm'undan): salt okunur overlay
  for p in bin_hw:/odm/bin/hw lib64:/odm/lib64 mitee_ta:/odm/mitee/ta camera:/odm/etc/camera vintf:/odm/etc/vintf/manifest; do
    t=${p#*:}; mount -t overlay overlay -o ro,lowerdir=$E/klee_face/${p%%:*}:$t $t && L "ok $t" || L "HATA $t"; done
  # Parmak izi konumu: Samsung /sys/class/fingerprint/fingerprint/position okuyor, Xiaomi cekirdeginde yok
  /system/bin/klee_fpfs apply "$FP" && L "ok parmak izi konumu" || L "HATA parmak izi konumu"
  if [ ! -d /sys/class/power_supply/battery ] || [ ! -d /sys/class/leds/lcd-backlight ]; then L "sysfs kopyasi eksik, geri aliniyor"; umount -l /sys/class; fi
  ;;
serve)
  # Bluetooth: kutuphane zygote'tan once, APK PackageManager taramasindan SONRA (once baglanirsa imza farki -> system_server cokme dongusu)
  ( J=/apex/com.android.bt/lib64/libbluetooth_jni.so
    for i in $(seq 1 120); do [ -f $J ] && break; sleep 0.25; done
    b /system/lib64/klee_bt/libbluetooth_jni.so $J
    [ -n "$(z)" ] && zb jni /system/lib64/klee_bt/libbluetooth_jni.so $J
    P=; for i in $(seq 1 600); do P=$(pidof com.android.bluetooth); [ -n "$P" ] && break; sleep 0.5; done
    [ -n "$P" ] || { L "Bluetooth sureci gelmedi"; exit 0; }
    sleep 2
    for A in /apex/com.android.bt/app/Bluetooth@*/Bluetooth.apk; do break; done
    b $E/klee_bt/Bluetooth.apk "$A"
    zb apk $E/klee_bt/Bluetooth.apk "$A"
    rm -f /data/dalvik-cache/arm64/apex@com.android.bt@app@Bluetooth*
    kill $P && L "Bluetooth yeniden ($P)" || L "HATA kill $P" ) &
  # Gec yuklenen surucu siniflari
  ( for t in 20 40 120 300; do sleep $t; /system/bin/klee_fpfs sync x >/dev/null 2>&1; done ) &
  # SIM turu: Samsung ril.ICC_TYPE<n> okur, MTK RIL yazmaz (0 yok, 1 SIM, 2 USIM)
  t(){ case "$1" in SIM) echo 1;; "") echo 0;; *) echo 2;; esac; }
  while :; do
    a=$(t "$(getprop vendor.gsm.ril.uicctype)"); c=$(t "$(getprop vendor.gsm.ril.uicctype.2)")
    [ "$(getprop ril.ICC_TYPE0)" = "$a" ] || setprop ril.ICC_TYPE0 $a
    [ "$(getprop ril.ICC_TYPE1)" = "$c" ] || setprop ril.ICC_TYPE1 $c
    sleep 5
  done ;;
sf) L "sf 1008: $(service call SurfaceFlinger 1008 i32 1 2>&1)" ;;
esac
