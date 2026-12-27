One UI 9 for POCO X8 Pro (klee) - o9-68
========================================

Unofficial port. It works well for the author in daily use, but it is still a
port: read "Known issues" first and keep a backup.

What it is
- One UI 9 (Galaxy A06 SM-A066B base + some S26 Ultra parts), Android 17
- Kernel, vendor and most firmware from Infinity X 4.1 (18.10.2026), SELinux Enforcing
- Modem firmware (modem + mcf_ota) is V2.P11 from HyperOS CN
- Installs to the CURRENT active slot. The scripts never switch slots.

New in o9-68
- The installer asks: root (BakaSU, recommended) or no root. Updates keep your choice.
- Dolby Atmos works on the speaker and on Bluetooth
- Wireless DeX: quick settings button, picture, sound and the phone as a touchpad
- Google can issue hardware keys again: Play Integrity BASIC passes
- VoLTE setting is applied reliably after boot
- Development tools are gone: no open root shell, ADB asks for permission
  (ro.adb.secure=1, ro.debuggable=0)
- Knox shows 0x0. This is a fixed value, there is NO real Knox in this ROM.

Also in this ROM
- VoLTE, Wi-Fi calling (also in airplane mode), SMS, MMS, Bluetooth calls and music
- Settings > Software update opens this ROM's own update page. Small updates are
  signed, applied at the next restart, never write to a partition, and are
  removed automatically if the phone cannot start with them.
- KleeToys 1.0 (camera ring LED): Settings page and quick panel button

Requirements
- Fenrir lk + preloader (writes must work from the bootloader)
- Android platform-tools (fastboot) on your PC
- A FULL backup of all partitions. Keep it safe.
- NEVER flash or erase IMEI partitions: nvram, nvdata, nvcfg, persist,
  protect1/2, md_sec, proinfo, seccfg

Clean install (wipes userdata + metadata) - recommended
Easiest: let an AI assistant (Claude Code etc.) guide you, see AI_INSTALL_PROMPT.txt.
1. Reboot to the bootloader (fastboot mode, NOT fastbootd).
2. Linux: sh install_linux.sh   macOS: sh install_mac.sh   Windows: install_windows.bat
3. Choose 1 (root) or 2 (no root), then USB debugging: 1 (off) or 2 (on),
   then type YES.
4. First boot takes a few minutes. Finish setup, then wait 3+ minutes before
   the first reboot.

Update from o9-65 or newer (keeps your data)
1. Back up anything important anyway.
2. Reboot to the bootloader (fastboot mode, NOT fastbootd).
3. Linux: sh update_linux.sh   macOS: sh update_mac.sh   Windows: update_windows.bat
4. Tell it which version you have, then type YES.
It writes super and vbmeta, plus modem and mcf_ota when you come from o9-65.
Your root choice (init_boot) is not touched.
Do NOT go back to an older package after this update without a clean install:
your data may become unreadable (the security patch date moves forward).
If something is broken after an update, do a clean install first.

Add or remove root later (<slot> is a or b, see: fastboot getvar current-slot)
- Add:    fastboot flash init_boot_<slot> images/init_boot_root.img
- Remove: fastboot flash init_boot_<slot> images/init_boot_stock.img
The BakaSU app is installed once, on the first boot that has root.

What the install script writes (active slot only)
apusys audio_dsp ccu connsys_bt connsys_gnss connsys_wifi dpm gpueb gz mcf_ota
mcupm modem mvpu_algo pi_img scp spmfw sspm tee vcp boot init_boot vendor_boot dtbo
vbmeta vbmeta_system vbmeta_vendor super
Then: erase metadata, fastboot -w, reboot.
NOT written: preloader, lk, IMEI partitions.

Known issues
- After a reboot, unlock with PIN/pattern FIRST. Fingerprint can dismiss the
  lockscreen while storage stays locked (stuck on "Phone is starting").
  Fix: screen off/on, draw your pattern/PIN.
- Play Integrity: BASIC only, DEVICE and STRONG fail. It also depends on the
  Fenrir lk; Google may change this at any time.
- SMS does not work in airplane mode over Wi-Fi (normal SMS/MMS work).
- Wi-Fi calling: long calls and Wi-Fi <-> LTE handover are not tested.
- VoLTE/VoWiFi were tested with one carrier only; yours may differ.
- Wired DeX is impossible: the USB-C port has no video output.
- Wireless DeX was tested with one TV. The calendar panel behind the clock may
  not open.
- Gallery AI editing does not work.
- KleeToys music light: not tested with the screen off.
- Shutdown is not fully clean (no data loss seen).
- The "no root" choice was not tested on o9-68 (an earlier build did run without
  root). The clean install was tested with root.
- The Windows scripts were tested only with Wine, and the macOS scripts only in a
  macOS-like setup on Linux. Neither was tested on a real Windows PC or Mac.

Reporting bugs: steps + logcat (adb logcat -b all -d > log.txt).
Install or update problems: also send install_log.txt / update_log.txt (next to the scripts).
Can you fix bugs? DM the author on Telegram.

Source, tools & notes: https://github.com/emir34-34/oneui-poco-x8-pro

Flash at your own risk. The author is not responsible for bricked devices.
