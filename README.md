
![One UI 9 on Poco X8 Pro](docs/banner.png)

# One UI 9 on the Poco X8 Pro (klee, MT6899)

An unofficial port of Samsung's One UI 9 (Android 17) to the Xiaomi Poco X8 Pro (codename `klee`,
MediaTek mt6899). It is installed in place of the previous ROM and runs on the phone's Infinity X 4.1
kernel and vendor, with SELinux Enforcing.

> **Status (2026-12-28): the first stable build, o9-68, is out.** [Download and install](#download-o9-68) ·
> [Live status page and bug form](https://claude.ai/artifact/Kxu3mmvGbkSQ8Z3eDZLh5y)
>
> Sister project: [Ubuntu Touch for the Poco X8 Pro](https://github.com/emir34-34/ubuntu-touch-poco-x8-pro).

## Disclaimer

**Use this at your own risk.** Installing it means flashing from the bootloader, and a mistake can
leave the phone unable to start. The author takes **no responsibility** for any damage to your device
or data. Provided "as is", without warranty of any kind (GPL-2.0, sections 11 and 12).

This repository contains **no Samsung or Xiaomi files**, only patches, scripts, app sources and notes.

## Status (o9-68)

✅ works · 🟡 partly · ❌ does not work. "Works" means it was tried on the author's phone.

| Area | Status |
|---|---|
| Clean install with root, setup wizard, restart | ✅ tested 2026-12-27, about 4 minutes, no crashes |
| Install without root | ❔ not tested on o9-68 (an earlier build did run without root) |
| Calls, VoLTE, Wi-Fi calling | ✅ two-way audio; one carrier only, long calls and Wi-Fi/LTE handover not tested |
| Mobile data, SMS, MMS, 5G (NSA) | ✅ SMS does not work in airplane mode over Wi-Fi |
| Bluetooth calls and music | ✅ |
| Dolby Atmos | ✅ speaker and Bluetooth |
| PIN / pattern lock | ✅ after a restart use the PIN or pattern first, not the fingerprint |
| In-display fingerprint, Always On Display | ✅ |
| Wi-Fi, GPS, Google and Samsung sign-in, Galaxy Store, Theme Store | ✅ |
| Camera (Xiaomi app), adaptive brightness, flashlight levels | ✅ |
| Fast charging | ✅ ~35–55 W |
| 120 Hz option, Galaxy S24 Ultra moving wallpapers | ✅ |
| KleeToys camera-ring LED | ✅ music mode not tested with the screen off |
| Update page in Settings | ✅ tested with trial updates; none has been released yet |
| Wireless DeX | 🟡 worked on one TV; the phone touchpad was changed afterwards and not tried again on a TV |
| App drawer blur | 🟡 missing with the moving wallpapers |
| Menu animation glitch | 🟡 cause not proven, still being watched |
| Play Integrity | 🟡 BASIC passes, DEVICE and STRONG do not; banking apps may not work |
| Shutdown | 🟡 not fully clean, no data loss seen |
| Gallery AI editing | ❌ needs Samsung-only hardware services |
| Wired DeX | ❌ impossible: the USB-C port has no video output |

There is no real Knox in this ROM; the `0x0` in Settings is a fixed value.
How the fixes work is in **[NOTES.md](NOTES.md)**.

## Download (o9-68)

- Google Drive, 7.1 GB: [OneUI9_klee_o9-68.zip](https://drive.google.com/file/d/1ytaFbRZrMBGOAemFgmL3yJZC5WIhV7Fk/view?usp=sharing)
- SHA-256 `27484cd3018d4bbd3c37580b8d2212593bef0a78121b3a5a5586fe5145990438`

The zip is hosted outside this repository because it contains Samsung and Xiaomi software.

### Before you start

- Fenrir lk + preloader, and Android platform-tools (`fastboot`) on the PC.
- A **full backup of all partitions**. Never flash or erase the IMEI partitions (nvram, nvdata, nvcfg,
  persist, protect1/2, md_sec, proinfo, seccfg).
- The scripts write the **current active slot** and never switch slots. Preloader and lk are not written.

### Clean install (wipes all data)

1. Reboot to the bootloader (fastboot mode, **not** fastbootd).
2. Run the script from the extracted folder: `sh install_linux.sh`, `sh install_mac.sh` or `install_windows.bat`.
3. Choose root (BakaSU) or no root, USB debugging off or on, then type `YES`.
4. The first boot takes a few minutes. Finish the setup and wait 3+ minutes before the first restart.

An AI coding assistant can guide you: paste [`release/AI_INSTALL_PROMPT.txt`](release/AI_INSTALL_PROMPT.txt).
The Windows scripts were tested only with Wine and the macOS scripts only on Linux, not on a real PC or Mac.

### Update from o9-65 or newer (keeps data)

Back up what matters, then run `update_linux.sh`, `update_mac.sh` or `update_windows.bat` the same way.
Do not go back to an older package afterwards without a clean install: the data may become unreadable.

Full instructions and known issues: [`release/PACKAGE_README.txt`](release/PACKAGE_README.txt).

## Bugs and contact

[Open an issue](https://github.com/emir34-34/oneui-poco-x8-pro/issues/new?template=bug_report.yml) with the
steps and a logcat, and remove personal data first: issues are public. Developers who can fix bugs are very welcome.
Telegram [@Pearto_tech](https://t.me/Pearto_tech) · Instagram [@pearto_tech](https://instagram.com/pearto_tech)

## Base

- System: Galaxy A06 5G (SM-A066B) One UI 9, with SystemUI, AODService and Galaxy AI apps from
  the Galaxy S26 Ultra.
- Kernel, vendor, odm and most firmware: Infinity X 4.1 (Android 17, vendor API 202604). Modem firmware:
  HyperOS CN.

## Repository layout

| Path | Contents |
|---|---|
| `port/` | what makes Samsung's system run on the Xiaomi vendor in o9-68: `klee_port.sh`, its init scripts and its own enforcing SELinux domain (`kleeport.cil`) |
| `apps/kleetoys/` | KleeToys 1.0: camera-ring LED app, quick panel tile and daemon (no Xiaomi library, no signing key) |
| `apps/kleeupdater/` | Settings > Software update: signed small updates mounted at boot, never written to a partition |
| `tools/patch_services_usb.py` | makes Samsung's "charging only" USB default work with the Xiaomi USB HAL |
| `tools/make_vbmeta.sh` | adds the boot and vendor patch dates to vbmeta, so Google can issue hardware keys (Play Integrity BASIC) |
| `tools/make_adb_patch.sh` | builds the 8 KB add-on behind the installer's "USB debugging: on" choice |
| `NOTES.md` | everything learned: the fixes, why they are needed, the test loop |
| `tools/build_image.sh` | builds the EROFS `system.img` with the AVB hashtree footer |
| `tools/dsu_install_file.sh` | install the image as DSU from Infinity X: push, then pipe into `gsi_tool` on the phone (32 GiB userdata, no reboot) |
| `tools/dsu_cycle.sh`, `tools/auto_install.sh` | older install + diagnosis loop |
| `tools/secil_test.sh` | compiles the split SELinux policy like `init` does, before building an image |
| `tools/build_split.sh` | splits the tree into `system`, `system_ext`, `product` images (preparation for a normal install) |
| `tools/kleevendor/` | binds patched vendor RIL libraries from `/system/etc/klee_vendor` over `/vendor/lib64` before `rild` starts |
| `tools/diag_oneui.sh` | read-only diagnosis (logcat, dumpsys, props) while One UI runs |
| `tools/build_module.sh`, `tools/push_module.sh` | build and push a small add-on module instead of a new 6 GB image |
| `tools/kleemod/klee_modmount.{sh,rc}` | module loader: overlayfs mounts before zygote, skips a module that broke the boot |
| `tools/kleemod/klee_fpfs.c` | adds `/sys/class/fingerprint/fingerprint/position`, which Samsung's lock screen and AOD read |
| `tools/build_services_mod.sh` | rebuilds `services.jar` / `secinputdev-service.jar` from smali, replacing only the dex files |
| `patches/` | smali diffs against the stock One UI 9 `services.jar`, `secinputdev-service.jar` and `framework.jar` (flashlight levels) |
| `overlay/KleeFramework/` | framework overlay source: brightness curve, AOD brightness, hysteresis |
| `module-example/` | an example module (`mod.list`, `mod.prop`, root helper script) |
| `sepolicy/oneuidbg.cil` | the permissive debug domain used by the development tools |
| `sepolicy/camera-bgservice.cil` | lets the Xiaomi camera reach its image-processing service |
| `docs/NORMAL_INSTALL.md` | the normal install: `super` layout, flashing, what changed in o9-68 |
| `tools/build_normal_super.sh` | builds the full `super.img` (One UI system/system_ext/product + the phone's vendor/odm/dlkm) with `lpmake` |
| `tools/normal_kur_ilerleme.sh`, `tools/normal_guncelle_ilerleme.sh`, `tools/fastboot_ilerleme.py` | first install (with format) / update keeping data, with a progress bar |
| `tools/apk_swap_entry.py` | replaces a file inside a system APK (e.g. a dex) with one of a different size, keeping the original APK Signing Block |
| `tools/apk_graft_sig.py` | puts the original signing block on an APK rebuilt with apktool (to add resources) |
| `tools/wallpaper_merge_s24u.py` | merges the S24 Ultra Infinity entries into `wallpaper-res`'s `resources_info.json` |
| `patches/SecSettings-120hz.patch` | smali diff adding the 120 Hz "High" option to Motion smoothness |
| `sepolicy/normal_install_enforcing.cil` | rules Samsung's system side needs under Enforcing |
| `release/` | install and update scripts (Linux, macOS, Windows), README and AI install prompt of the o9-68 package |
| `tools/make_slot_meta_patch.py` | sparse patch that rewrites only super's LP metadata for slot A |
| `tools/payload_extract.py` | minimal `payload.bin` extractor (stock `init_boot`/`vbmeta` from the Infinity X OTA) |
| `docs/` | banners and a photo of the device |

Several tools expect the author's working tree (`work/o9-N`) and unpacked firmware next to them, so they are
a reference rather than a one-command build. The DSU scripts, the module loader, `module-example/` and
`sepolicy/oneuidbg.cil` are **development tools** from earlier builds and are not part of o9-68.

## Screenshot

<img src="docs/screenshots/boot-logo.jpg" alt="Poco X8 Pro showing the Samsung Galaxy boot logo" width="300">

*The Poco X8 Pro booting One UI (photo of the real device).*

## Banners

The banner at the top (`docs/banner.png`, o9-68) was made with ChatGPT from the previous banner and a photo
of the real device. Free to use for posts about the project.

### Outdated banners

Kept for history: the o9-65 test build, and the One UI 8.5 / DSU days.

| `docs/banner_o9-65.png` (ChatGPT) | `docs/banner_old.png` (ChatGPT) |
|---|---|
| ![o9-65 banner](docs/banner_o9-65.png) | ![Old banner](docs/banner_old.png) |

| `docs/banner2.jpg` (Gemini) | `docs/banner3.png` (hand-made from the photo) |
|---|---|
| ![Banner 2](docs/banner2.jpg) | ![Banner 3](docs/banner3.png) |

## Credits

Samsung firmware download: [samloader-rs](https://github.com/topjohnwu/samloader-rs). Tools:
apktool, erofs-utils, AOSP avbtool and secilc. Thanks to the Poco X8 Pro community.

## License

GPL-2.0 for the scripts, patches and notes in this repository. Samsung's and Xiaomi's software
remains the property of its owners and is not included.
