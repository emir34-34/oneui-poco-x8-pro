#!/bin/sh
# One UI 9 for POCO X8 Pro (klee) - update WITHOUT wiping data. Only for phones that already run this ROM (o9-65 or newer).
# Writes to the CURRENT active slot only: super, vbmeta, and (coming from o9-65) modem + mcf_ota. Root (init_boot) stays as it is.
# Nothing is erased or formatted, the slot is not changed, preloader, lk and IMEI partitions are not touched.
cd "$(dirname "$0")" || exit 1
FB=fastboot; VER=o9-68; MODE="update, keeps your data"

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
LOG=${LOG:-update_log.txt}; : > "$LOG" 2>/dev/null || { LOG="${TMPDIR:-/tmp}/update_log_$$.txt"; : > "$LOG"; }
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
need="super super_slot_a_meta vbmeta modem mcf_ota"
check(){ grep -E 'images/(super|super_slot_a_meta|vbmeta|modem|mcf_ota)\.img$' SHA256SUMS | sha; }
fsize(){ echo $(($(wc -c < "$1"))); }

banner
command -v $FB >/dev/null 2>&1 || die "fastboot not found. Install Android platform-tools first."
if [ ! -f images/super.img ] && [ -f images/super.img.00 ]; then
  echo "  Joining super.img parts..."; cat images/super.img.?? > images/super.img.tmp && mv images/super.img.tmp images/super.img || { rm -f images/super.img.tmp; die "Could not join the parts (disk full?)."; }
fi
for f in $need; do grep -q "images/$f.img\$" SHA256SUMS || die "images/$f.img is missing from SHA256SUMS. Download again."; done
T0=$(now); [ $UI = 1 ] && printf '\033[?25l'
bg draw_check check || die "Checksum FAILED. Download again."
[ $UI = 1 ] && printf '\r\033[K\033[?25h'
good "Files are intact"

[ $UI = 1 ] && printf '  %s Waiting for the phone in bootloader (fastboot) mode...' "$AR"
prod=$($FB getvar product 2>&1 | awk '/^product:/{print $2}')
[ "$prod" = "klee" ] || die "This is not a POCO X8 Pro / klee (product: '$prod'). Stopped."
us=$($FB getvar is-userspace 2>&1 | awk '/^is-userspace:/{print $2}')
[ "$us" = "no" ] || die "The phone is not in bootloader mode (fastbootd?). Run: fastboot reboot bootloader  and start again."
slot=$($FB getvar current-slot 2>&1 | awk '/^current-slot:/{print $2}'); slot=${slot#_}
case "$slot" in a|b) ;; *) die "Could not read the current slot ('$slot'). Stopped.";; esac
[ $UI = 1 ] && printf '\r\033[K'
good "Phone found: ${B}klee$R, slot $B$slot$R ${DIM}(the slot will NOT be changed)$R"
echo
echo "  ${GRN}Your data stays.$R This ROM must ALREADY be installed on slot $slot."
echo "    Coming from HyperOS or another ROM? Stop and use install_linux.sh (that one wipes data)."
echo
echo "  ${B}Which version is on the phone now?$R  ${DIM}(68 = o9-68)$R"
printf "  %s Type 65, 66, 67 or 68: " "$PUR$AR$R"
read -r from || from=
case "$from" in 65) FW="mcf_ota modem";; 66|67|68) FW="";; *) echo "  Cancelled. Nothing was written."; exit 0;; esac
printf "  %s Type YES to update: " "$PUR$AR$R"
read -r ok || ok=
[ "$ok" = "YES" ] || { echo "  Cancelled. Nothing was written."; exit 0; }
echo; rule
echo "  ${B}Updating.$R Do not unplug the cable. This takes about 4 minutes."
echo

set -e
img(){ echo "images/$1.img"; }
TOTAL=0; DONE=0
for p in $FW vbmeta super; do TOTAL=$((TOTAL + $(fsize "$(img $p)"))); done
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
    echo; echo "  ${YEL}Full log: $LOG$R"; die "FAILED: $CUR. Do NOT reboot. Keep the phone in bootloader mode and run this script again, or ask for help."; }
  DONE=$((DONE + size)); }
group(){ G0=$(now); }
done_(){ [ $UI = 1 ] && printf '\r\033[K'; printf '  %s%s%s %-34s %s%s%s\n' "$GRN" "$OK" "$R" "$1" "$DIM" "$(mmss $(($(now) - G0)))" "$R"; }

T0=$(now); [ $UI = 1 ] && printf '\033[?25l'
if [ -n "$FW" ]; then group; for p in $FW; do step "${p}_$slot" "$(img $p)" flash "${p}_$slot" "$(img $p)"; done; done_ "Modem"; fi
group; step "One UI system" images/super.img flash super images/super.img
[ "$slot" = "b" ] || step "slot A table" images/super_slot_a_meta.img flash super images/super_slot_a_meta.img
done_ "One UI 9 system"
group; step "vbmeta_$slot" images/vbmeta.img flash "vbmeta_$slot" images/vbmeta.img; done_ "Verified boot"
group; step "reboot" - reboot; CUR=""; done_ "Rebooting"
[ $UI = 1 ] && printf '\033[?25h'
echo; echo "  $BLU$(rep "$FULL" $W)$R ${B}100%$R  ${DIM}total $(mmss $(($(now) - T0)))$R"
echo; rule
echo "  $GRN${B}Update done. Your data is still there.$R"
echo
echo "    1. The first boot takes a few minutes. You can unplug the cable."
echo "    2. Unlock with your PIN or pattern first."
rule; echo
