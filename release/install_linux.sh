#!/bin/sh
# One UI 9 for POCO X8 Pro (klee) - o9-68 - clean install (WIPES DATA)
# Writes to the CURRENT active slot only. Never runs set_active. Never touches
# preloader, lk or IMEI partitions (nvram, nvdata, nvcfg, persist, protect1/2, md_sec, proinfo, seccfg).
cd "$(dirname "$0")" || exit 1
FB=fastboot; VER=o9-68; MODE="clean install"

# ---------- look ----------
UI=0; [ -t 1 ] && [ "${TERM:-dumb}" != dumb ] && UI=1
U8=0; case "${LC_ALL:-${LC_CTYPE:-${LANG:-}}}" in *UTF-8*|*utf-8*|*UTF8*|*utf8*) U8=1;; esac
c(){ [ $UI = 1 ] && printf '\033[%sm' "$1"; return 0; }
R=$(c 0); B=$(c 1); DIM=$(c 2); RED=$(c '1;31'); GRN=$(c '1;32'); YEL=$(c '1;33'); CYA=$(c '1;36'); PUR=$(c '38;5;141'); BLU=$(c '38;5;75')
if [ $U8 = 1 ]; then OK="✓"; NO="✗"; AR="❯"; FULL="█"; EMPTY="░"; LINE="──────────────────────────────────────────────────────"
else OK="+"; NO="x"; AR=">"; FULL="#"; EMPTY="."; LINE="------------------------------------------------------"; fi
rep(){ printf '%*s' "$2" '' | sed "s/ /$1/g"; }
mmss(){ printf '%d:%02d' $(($1 / 60)) $(($1 % 60)); }
now(){ date +%s; }
rule(){ echo "  $DIM$LINE$R"; }
good(){ echo "  $GRN$OK$R $1"; }
die(){ [ $UI = 1 ] && printf '\r\033[K\033[?25h'; echo; echo "  $RED$NO $1$R"; exit 1; }
banner(){
  echo
  if [ $UI = 1 ] && [ $U8 = 1 ]; then
    n=0; while IFS= read -r l; do
      set -- 39 75 111 141 177 213; shift $n; printf '  \033[1;38;5;%sm%s\033[0m\n' "$1" "$l"; n=$((n + 1))
    done <<'A'
 ██████╗ ███╗   ██╗███████╗    ██╗   ██╗██╗     █████╗
██╔═══██╗████╗  ██║██╔════╝    ██║   ██║██║    ██╔══██╗
██║   ██║██╔██╗ ██║█████╗      ██║   ██║██║    ╚██████║
██║   ██║██║╚██╗██║██╔══╝      ██║   ██║██║     ╚═══██║
╚██████╔╝██║ ╚████║███████╗    ╚██████╔╝██║     █████╔╝
 ╚═════╝ ╚═╝  ╚═══╝╚══════╝     ╚═════╝ ╚═╝     ╚════╝
A
  else echo "  ${B}ONE UI 9$R"; fi
  echo "  ${B}POCO X8 Pro (klee)$R  $DIM$VER, $MODE$R"; rule; }

# ---------- run a command in the background and draw the live line ----------
TMP=$(mktemp -d) || exit 1; CUR=""
LOG=${LOG:-install_log.txt}; : > "$LOG" 2>/dev/null || { LOG="${TMPDIR:-/tmp}/install_log_$$.txt"; : > "$LOG"; }
cleanup(){ [ $UI = 1 ] && printf '\033[?25h'; rm -rf "$TMP"; }
stop(){ [ -s "$TMP/pid" ] && kill "$(cat "$TMP/pid")" 2>/dev/null
  if [ -n "$CUR" ]; then die "Interrupted while flashing ($CUR). Do NOT reboot. Keep bootloader mode and run this script again."; fi
  die "Cancelled. Nothing was written."; }
trap cleanup EXIT; trap stop INT TERM
[ $UI = 1 ] && TICK=0.15 || TICK=0.05
F=0
spin(){ F=$(((F + 1) % 8))
  if [ $U8 = 1 ]; then set -- "⠋" "⠙" "⠹" "⠸" "⠼" "⠴" "⠦" "⠧"; else set -- "|" "/" "-" "\\" "|" "/" "-" "\\"; fi; shift $F; S=$1; }
bg(){ # bg <draw function> <command...>   returns the exit code of the command
  d=$1; shift; rm -f "$TMP/rc" "$TMP/pid"; : > "$TMP/out"
  ( "$@" > "$TMP/out" 2>&1 & p=$!; echo $p > "$TMP/pid"; if wait $p; then r=0; else r=$?; fi; echo $r > "$TMP/rc.new"; mv "$TMP/rc.new" "$TMP/rc" ) &
  while [ ! -f "$TMP/rc" ]; do [ $UI = 1 ] && $d; sleep $TICK; done
  wait; rm -f "$TMP/pid"; cat "$TMP/out" >> "$LOG"; return "$(cat "$TMP/rc")"; }
draw_check(){ spin; printf '\r\033[K  %s%s%s Checking files... %s%s%s' "$CYA" "$S" "$R" "$DIM" "$(mmss $(($(now) - T0)))" "$R"; }

# macOS has no sha256sum/GNU stat: use shasum and wc there
sha(){ if command -v sha256sum >/dev/null 2>&1; then sha256sum -c -; else shasum -a 256 -c -; fi; }
check(){ sha < SHA256SUMS; }
fsize(){ echo $(($(wc -c < "$1"))); }

banner
command -v $FB >/dev/null 2>&1 || die "fastboot not found. Install Android platform-tools first."
if [ ! -f images/super.img ] && [ -f images/super.img.00 ]; then
  echo "  Joining super.img parts..."; cat images/super.img.?? > images/super.img.tmp && mv images/super.img.tmp images/super.img || { rm -f images/super.img.tmp; die "Could not join the parts (disk full?)."; }
fi
T0=$(now); [ $UI = 1 ] && printf '\033[?25l'
bg draw_check check || die "Checksum FAILED. Download again."
[ $UI = 1 ] && printf '\r\033[K\033[?25h'
good "Files are intact"

[ $UI = 1 ] && printf '  %s Waiting for the phone in bootloader (fastboot) mode...' "$AR"
prod=$($FB getvar product 2>&1 | awk '/^product:/{print $2}')
[ "$prod" = "klee" ] || die "This is not a POCO X8 Pro / klee (product: '$prod'). Stopped."
us=$($FB getvar is-userspace 2>&1 | awk '/^is-userspace:/{print $2}')
[ "$us" = "yes" ] && die "You are in fastbootd. Run: fastboot reboot bootloader  and start again."
slot=$($FB getvar current-slot 2>&1 | awk '/^current-slot:/{print $2}'); slot=${slot#_}
case "$slot" in a|b) ;; *) die "Could not read the current slot ('$slot'). Stopped.";; esac
[ $UI = 1 ] && printf '\r\033[K'
good "Phone found: ${B}klee$R, slot $B$slot$R ${DIM}(the slot will NOT be changed)$R"
echo
echo "  $YEL! ALL DATA ON THE PHONE WILL BE ERASED$R"
echo "    You need a full backup of all partitions, and Fenrir lk + preloader installed."
echo
echo "  ${B}Install with root (BakaSU)?$R"
echo "    ${CYA}1$R  Root ${GRN}(recommended)$R"
echo "    ${CYA}2$R  No root ${DIM}(banking apps may work better)$R"
while :; do
  printf "  %s Type 1 or 2: " "$PUR$AR$R"
  read -r r || { echo; echo "  Cancelled."; exit 0; }
  case "$r" in 1) IB=images/init_boot_root.img; RT="WITH root"; break;; 2) IB=images/init_boot_stock.img; RT="WITHOUT root"; break;; *) echo "    Please type 1 or 2.";; esac
done
echo
echo "  ${B}USB debugging (ADB) after the install?$R"
echo "    ${CYA}1$R  Off ${GRN}(recommended for daily use)$R"
echo "    ${CYA}2$R  On ${DIM}(testers and bug reports; the phone still asks before a computer can connect)$R"
while :; do
  printf "  %s Type 1 or 2: " "$PUR$AR$R"
  read -r r || { echo; echo "  Cancelled."; exit 0; }
  case "$r" in 1) ADB=off; break;; 2) ADB=on; break;; *) echo "    Please type 1 or 2.";; esac
done
echo
echo "  Selected: $B$RT, USB debugging $ADB$R. ${RED}ALL DATA on the phone will be erased.$R"
printf "  %s Type YES to continue: " "$PUR$AR$R"
read -r ok || ok=
[ "$ok" = "YES" ] || { echo "  Cancelled. Nothing was written."; exit 0; }
echo; rule
echo "  ${B}Installing.$R Do not unplug the cable. This takes about 5 minutes."
echo

set -e
FW="apusys audio_dsp ccu connsys_bt connsys_gnss connsys_wifi dpm gpueb gz mcf_ota mcupm modem mvpu_algo
    pi_img scp spmfw sspm tee vcp"
BOOT="boot init_boot vendor_boot dtbo"
VB="vbmeta_system vbmeta_vendor"
# Progress is weighted by bytes, so super (most of the data) moves the bar the most.
img(){ if [ "$1" = init_boot ]; then echo "$IB"; else echo "images/$1.img"; fi; }
TOTAL=0; DONE=0
for p in $FW $BOOT $VB vbmeta super; do TOTAL=$((TOTAL + $(fsize "$(img $p)"))); done
[ "$slot" = "a" ] && TOTAL=$((TOTAL + $(fsize images/super_slot_a_meta.img)))
COLS=$(tput cols 2>/dev/null || echo 80); W=30; [ "$COLS" -lt 80 ] && W=12
draw(){ spin; at=$DONE; part=""
  nm=$(grep -E "^Sending sparse.*OKAY" "$TMP/out" 2>/dev/null | tail -1 | sed -n "s/.* \([0-9]*\)\/\([0-9]*\) (.*/\1 \2/p")
  if [ -n "$nm" ]; then at=$((DONE + size * ${nm% *} / ${nm#* })); part=" ${nm% *}/${nm#* }"; fi
  grep -q "waiting for" "$TMP/out" 2>/dev/null && part=" ${YEL}phone lost, check the cable$R"
  pct=$((at * 100 / TOTAL)); [ $pct -gt 99 ] && pct=99
  n=$((pct * W / 100)); el=$(($(now) - T0)); left=""
  [ $pct -ge 8 ] && left=", ~$(mmss $((el * (100 - pct) / pct))) left"
  printf '\r\033[K  %s%s%s %s%s%s%s%s %s%3d%%%s  %s%s %s%s%s%s' "$CYA" "$S" "$R" "$BLU" "$(rep "$FULL" $n)" "$DIM" "$(rep "$EMPTY" $((W - n)))" "$R" "$B" $pct "$R" "$CUR" "$part" "$DIM" "$(mmss $el)" "$left" "$R"; }
step(){ # step <label> <image or -> fastboot args...
  CUR=$1; size=0; [ "$2" != "-" ] && size=$(fsize "$2"); shift 2
  echo "== $CUR: fastboot $*" >> "$LOG"
  bg draw $FB "$@" || { [ $UI = 1 ] && printf '\r\033[K'; echo; tail -n 6 "$TMP/out" | sed 's/^/    /'
    echo; echo "  ${YEL}Full log: $LOG$R"; die "FAILED: $CUR. Do NOT reboot. Ask for help with this output."; }
  DONE=$((DONE + size)); }
group(){ G0=$(now); }
done_(){ [ $UI = 1 ] && printf '\r\033[K'; printf '  %s%s%s %-34s %s%s%s\n' "$GRN" "$OK" "$R" "$1" "$DIM" "$(mmss $(($(now) - G0)))" "$R"; }

T0=$(now); [ $UI = 1 ] && printf '\033[?25l'
group; for p in $FW; do step "${p}_$slot" "$(img $p)" flash ${p}_$slot "$(img $p)"; done; done_ "Modem and firmware"
group; for p in $BOOT; do step "${p}_$slot" "$(img $p)" flash ${p}_$slot "$(img $p)"; done; done_ "Kernel and boot ($RT)"
group; for p in $VB; do step "${p}_$slot" "$(img $p)" flash ${p}_$slot "$(img $p)"; done
# Plain flash on purpose: --disable-verity/--disable-verification would break the signature (the image already has them set)
step "vbmeta_$slot" images/vbmeta.img flash vbmeta_$slot images/vbmeta.img; done_ "Verified boot"
group; step "One UI system" images/super.img flash super images/super.img
[ "$slot" = "a" ] && step "slot A table" images/super_slot_a_meta.img flash super images/super_slot_a_meta.img
# Two 4K blocks inside super (product build.prop): USB debugging starts enabled on clean data
[ "$ADB" = on ] && step "USB debugging" images/super_adb_on.img flash super images/super_adb_on.img
done_ "One UI 9 system"
group; step "erase metadata" - erase metadata
step "wipe userdata" - -w; done_ "Old data erased"
group; step "reboot" - reboot; CUR=""; done_ "Rebooting"
[ $UI = 1 ] && printf '\033[?25h'
echo; echo "  $BLU$(rep "$FULL" $W)$R ${B}100%$R  ${DIM}total $(mmss $(($(now) - T0)))$R"
echo; rule
echo "  $GRN${B}All done. Welcome to One UI 9!$R"
echo
echo "    1. The first boot takes a few minutes. You can unplug the cable."
echo "    2. Finish the setup on the phone."
echo "    3. Wait 3+ minutes before the first reboot."
rule; echo
