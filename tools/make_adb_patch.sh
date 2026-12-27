#!/bin/bash
# super_adb_on.img: temiz kurulumda USB hata ayiklamayi acik getiren kucuk ek (product build.prop: persist.sys.usb.config=mtp,adb).
# Yalniz degisen 4K bloklar ham, kalani DONT_CARE. Slot a ve b'de ayni konum. Kullanim: make_adb_patch.sh o9-N   (build_release_super.sh'den sonra)
set -euo pipefail; cd "$(dirname "$(realpath "$0")")/.."; N=$1; T="$PWD/tools/port/erofs/bin"; O="$PWD/work/$N"; Q="$PWD/work/release_$N"; B="$O/split/product.img"
W=$(mktemp -d -p "$O"); trap 'unshare --map-auto --map-root-user rm -rf "$W"' EXIT
U=$("$T/dump.erofs" "$B" 2>/dev/null | sed -n 's/.*UUID: *//p'); echo "uuid $U"
unshare --map-auto --map-root-user bash -c 'set -e; cp -a --reflink=auto "$1/root/product" "$2/product"; f="$2/product/etc/build.prop"; [ "$(grep -c "^persist.sys.usb.config=mtp\$" "$f")" = 1 ]
  sed -i "s/^persist.sys.usb.config=mtp$/persist.sys.usb.config=mtp,adb/" "$f"
  "$3/mkfs.erofs" -zlz4hc,9 -U "$4" --file-contexts="$1/file_contexts" --mount-point=/product -T 1640995200 "$2/p.img" "$2/product" >/dev/null 2>&1' _ "$O" "$W" "$T" "$U"
python3 -I - "$B" "$W/p.img" "$Q" <<'P'
import sys,struct,os,subprocess,re
base,var,q=sys.argv[1:]; bs=4096
assert os.path.getsize(base)==os.path.getsize(var),'boy farkli'
off={}
for s in 'ab':
    t=subprocess.run(['lpdump',f'{q}/raw/super_{s}.raw'],capture_output=True,text=True).stdout
    off[s]=int(re.search(rf'super: (\d+) \.\. \d+: product_{s} ',t)[1])*512
assert off['a']==off['b'] and off['a']%bs==0; o=off['a']//bs
d={}
with open(base,'rb') as a, open(var,'rb') as b:
    i=0
    while True:
        x=a.read(1<<24); y=b.read(1<<24)
        if not x: break
        if x!=y:
            for k in range(0,len(x),bs):
                if x[k:k+bs]!=y[k:k+bs]: d[i+k//bs]=y[k:k+bs]
        i+=len(x)//bs
print('degisen blok',len(d),sorted(d)[:8]); assert 0<len(d)<=8
# taban super'de o konumda gercekten taban product var mi
for s in 'ab':
    with open(f'{q}/raw/super_{s}.raw','rb') as f, open(base,'rb') as g:
        for k in d: f.seek((o+k)*bs); g.seek(k*bs); assert f.read(bs)==g.read(bs)
tot=os.path.getsize(f'{q}/raw/super_a.raw')//bs; ch=[]; p=0
for k in sorted(d):
    n=o+k
    if n>p: ch.append((0xcac3,n-p,b''))
    ch.append((0xcac1,1,d[k])); p=n+1
if p<tot: ch.append((0xcac3,tot-p,b''))
with open(f'{q}/super_adb_on.img','wb') as f:
    f.write(struct.pack('<IHHHHIIII',0xed26ff3a,1,0,28,12,bs,tot,len(ch),0))
    for t,n,x in ch: f.write(struct.pack('<HHII',t,0,n,12+len(x))+x)
P
stat -c '%s %n' "$Q/super_adb_on.img"; sha256sum "$Q/super_adb_on.img" | cut -c1-16
