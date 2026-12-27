#!/usr/bin/env python3
"""services.jar: Samsung 'yalniz sarj' (sec_charging, 0x40000) USB modunu Xiaomi USB gadget HAL'ine uyarlar.
HAL bu biti tanimiyor ("Combination not supported") ve USB tamamen kapaniyor (o9-68, 2026-12-27).
 1) getDefaultUsbValue: varsayilan sec_charging ise mtp olur (Samsung veri erisimini ayrica telefonda sorar).
 2) UsbGadgetAidl: HAL'e giden istekten bit silinir -> kullanici 'yalniz sarj' secerse veri kapali kalir, hata olmaz.
Kullanim: patch_services_usb.py girdi.jar cikti.jar"""
import sys,zipfile,subprocess,tempfile,os
B=os.environ.get('SMALI_DIR','.')+'/'   # baksmali.jar, smali.jar
src,dst=sys.argv[1:3]; t=tempfile.mkdtemp(); z=zipfile.ZipFile(src)
dex=[n for n in z.namelist() if n.endswith('.dex') and b'Lcom/android/server/usb/hal/gadget/UsbGadgetAidl;' in z.read(n) and b'getDefaultUsbValue :: knoxUsb' in z.read(n)]
assert len(dex)==1,dex; dex=dex[0]; open(t+'/in.dex','wb').write(z.read(dex))
subprocess.run(['java','-jar',B+'baksmali.jar','d','-a','35','-j','8','-o',t+'/s',t+'/in.dex'],check=True)
def edit(f,a,b):
    p=t+'/s/com/android/server/usb/'+f; s=open(p).read(); assert s.count(a)==1,(f,s.count(a)); open(p,'w').write(s.replace(a,b))
p=t+'/s/com/android/server/usb/UsbDeviceManager.smali'; s=open(p).read()
i=s.index('.method',s.index('.method public static -$$Nest$smgetDefaultUsbValue()J')); i=s.index('.method public static -$$Nest$smgetDefaultUsbValue()J'); e=s.index('.end method',i); m=s[i:e]
if 'knoxUsb returns MTP' not in m: raise SystemExit('yontem beklenenden farkli')
k=m.rindex('invoke-static {v1}, Landroid/hardware/usb/UsbManager;->usbFunctionsFromString(Ljava/lang/String;)J'); r=m.index('move-result-wide v0',k)+len('move-result-wide v0')
regs=int(m.split('.registers ')[1].split()[0]); assert regs>=4,regs
new=m[:r]+'''

    # klee: varsayilan sec_charging -> mtp
    const-wide/32 v2, 0x40000

    and-long/2addr v2, v0

    long-to-int v2, v2

    if-eqz v2, :klee_usb

    const-wide/32 v2, -0x40001

    and-long/2addr v0, v2

    const-wide/16 v2, 0x4

    or-long/2addr v0, v2

    :klee_usb'''+m[r:]
s=s[:i]+new+s[e:]; open(p,'w').write(s)
g=t+'/s/com/android/server/usb/hal/gadget/UsbGadgetAidl.smali'; s=open(g).read(); i=s.index('.method public final setCurrentUsbFunctions(IJJZ)V'); e=s.index('.end method',i); m=s[i:e]
a='    move-wide v1, p2\n'; assert m.count(a)==1,m.count(a)
k=m.index('Landroid/hardware/usb/gadget/IUsbGadget;->setCurrentUsbFunctions(J'); assert m.index(a)<k
m=m.replace('    const-wide/16 v4, 0x9c4\n','    const-wide/16 v4, 0x9c4\n\n    # klee: HAL sec_charging bitini tanimiyor\n    const-wide/32 v1, -0x40001\n\n    and-long/2addr p2, v1\n',1); s=s[:i]+m+s[e:]; open(g,'w').write(s)
subprocess.run(['java','-jar',B+'smali.jar','a','-a','35','-j','8','-o',t+'/out.dex',t+'/s'],check=True)
o=zipfile.ZipFile(dst,'w')
for n in z.infolist():
    d=open(t+'/out.dex','rb').read() if n.filename==dex else z.read(n); q=zipfile.ZipInfo(n.filename,date_time=n.date_time); q.compress_type=n.compress_type; q.external_attr=n.external_attr
    if q.compress_type==0:
        pad=(-(o.fp.tell()+30+len(q.filename.encode())))%4
        if pad: pad+=4; q.extra=b'\xd9\x35'+(pad-4).to_bytes(2,'little')+b'\0'*(pad-4)
    o.writestr(q,d)
o.close(); assert zipfile.ZipFile(dst).testzip() is None; print('tamam',dex,t)
