// kleeupd: One UI klee guncelleme servisi (root). Bkz. docs/UPDATER.md
//   kleeupd mount    post-fs-data: secili yamayi dogrular ve overlayfs ile bindirir (zygote'tan once)
//   kleeupd booted   boot_completed: acilisi basarili isaretler
//   kleeupd serve    init soketi /dev/socket/kleeupd: yalniz com.klee.updater (ve root) konusabilir
// Dizin: D/{current,previous,staged}/{patch.img,manifest}. manifest Ed25519 ile imzalidir; imza + SHA-256 her acilista denetlenir.
// Hicbir bolume yazmaz. Supheli her durumda yama atlanir, telefon yalin tabanla acilir.
#define _GNU_SOURCE
#include <ctype.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <poll.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mount.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/statvfs.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>
#include <linux/loop.h>
#include "pubkey.h"

// BoringSSL (telefon) ve OpenSSL'de (PC testi) ortak olan arayuz; NDK'da baslik yok
typedef struct { uint8_t b[256] __attribute__((aligned(8))); } SHA256_CTX;
int SHA256_Init(SHA256_CTX *); int SHA256_Update(SHA256_CTX *, const void *, size_t); int SHA256_Final(uint8_t *, SHA256_CTX *);
void *EVP_PKEY_new_raw_public_key(int, void *, const uint8_t *, size_t); void EVP_PKEY_free(void *);
void *EVP_MD_CTX_new(void); void EVP_MD_CTX_free(void *);
int EVP_DigestVerifyInit(void *, void **, const void *, void *, void *);
int EVP_DigestVerify(void *, const uint8_t *, size_t, const uint8_t *, size_t);
#ifdef HOSTTEST
#define NID_ED25519 1087   // OpenSSL
#else
#define NID_ED25519 949    // BoringSSL
#endif

#define MAXMAN 65536
#define MAXIMG (1LL << 30)
#define PKG "com.klee.updater"
static char D[PATH_MAX - 512];     // /data/klee_update
static char R[PATH_MAX - 512];     // test koku ("" = telefon)

#ifdef HOSTTEST
#define LOGF(...) (fprintf(stderr, __VA_ARGS__), fputc('\n', stderr))
static int prop(const char *k, char *v) { const char *e = getenv(!strcmp(k, "ro.klee.version") ? "T_BASE" : "T_BOOTED"); strcpy(v, e ? e : ""); return strlen(v); }
static void reboot_now(void) { LOGF("REBOOT"); exit(42); }
static long uptime(void) { const char *e = getenv("T_UPTIME"); return e ? atol(e) : 0; }
#else
#include <android/log.h>
#include <sys/system_properties.h>
#define LOGF(...) __android_log_print(ANDROID_LOG_INFO, "kleeupd", __VA_ARGS__)
static int prop(const char *k, char *v) { return __system_property_get(k, v); }
static void reboot_now(void) { sync(); __system_property_set("sys.powerctl", "reboot,klee_update"); }
static long uptime(void) { struct timespec t; clock_gettime(CLOCK_BOOTTIME, &t); return t.tv_sec; }
#endif

// ---------- dosya yardimcilari ----------
static char *P(char *o, const char *f, ...) {   // D altinda yol
    va_list a; va_start(a, f); int n = snprintf(o, PATH_MAX, "%s/", D); vsnprintf(o + n, PATH_MAX - n, f, a); va_end(a); return o;
}
static int has(const char *n) { char p[PATH_MAX]; return access(P(p, "%s", n), F_OK) == 0; }
static void syncdir(void) { int d = open(D, O_RDONLY | O_DIRECTORY | O_CLOEXEC); if (d >= 0) { fsync(d); close(d); } }
static int put(const char *n, const char *s) {   // kucuk durum dosyasi: gecici ada yaz, fsync, yerine tasi
    char p[PATH_MAX], t[PATH_MAX]; P(p, "%s", n); P(t, "%s.tmp", n);
    int f = open(t, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0600); if (f < 0) return -1;
    size_t l = strlen(s); int ok = write(f, s, l) == (ssize_t)l && fsync(f) == 0; close(f);
    if (!ok || rename(t, p)) { unlink(t); return -1; }
    syncdir(); return 0;
}
static int slurp(const char *p, char *b, int max) {
    int f = open(p, O_RDONLY | O_CLOEXEC | O_NOFOLLOW); if (f < 0) return -1;
    int n = 0, r; while (n < max - 1 && (r = read(f, b + n, max - 1 - n)) > 0) n += r;
    close(f); b[n] = 0; return n;
}
static void get(const char *n, char *b, int max) { char p[PATH_MAX]; if (slurp(P(p, "%s", n), b, max) < 0) *b = 0; b[strcspn(b, "\n")] = 0; }
static void del(const char *n) { char p[PATH_MAX]; unlink(P(p, "%s", n)); }
static void rmslot(const char *s) {
    char p[PATH_MAX]; const char *f[] = {"manifest", "patch.img", "good", "manifest.tmp", "good.tmp"};
    for (int i = 0; i < 5; i++) unlink(P(p, "%s/%s", s, f[i]));
    rmdir(P(p, "%s", s));
}
static int mvslot(const char *a, const char *b) { char p[PATH_MAX], q[PATH_MAX]; rmslot(b); int r = rename(P(p, "%s", a), P(q, "%s", b)); syncdir(); return r; }

// ---------- imzali bilgi dosyasi ----------
// anahtar=deger satirlari; son satir "sig=<128 hex>", imza ondan onceki tum baytlari kapsar.
struct man { char base[64], version[64], sha[65]; long long seq, size; };
static int field(const char *m, const char *k, char *o, int max) {   // tam satir basi eslesmesi; iki kez gecerse gecersiz
    int kl = strlen(k), found = 0; *o = 0;
    for (const char *l = m; l && *l; l = strchr(l, '\n'), l = l ? l + 1 : l)
        if (!strncmp(l, k, kl) && l[kl] == '=') {
            int n = strcspn(l + kl + 1, "\n"); if (found++ || n >= max) return -1;
            memcpy(o, l + kl + 1, n); o[n] = 0;
        }
    return found ? 0 : -1;
}
static int hexv(int c) { return isdigit(c) ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10 : -1; }
static int sig_ok(const char *m, int len) {
    const char *s = NULL; for (const char *q = strstr(m, "\nsig="); q; q = strstr(q + 1, "\nsig=")) s = q;
    if (!s || (int)strlen(m) != len) return 0;
    int body = s + 1 - m; s += 5; uint8_t sig[64];
    for (int i = 0; i < 64; i++) { int a = hexv(s[2 * i]), b = a < 0 ? -1 : hexv(s[2 * i + 1]); if (b < 0) return 0; sig[i] = a << 4 | b; }
    if (strcmp(s + 128, "\n") && s[128]) return 0;
    void *k = EVP_PKEY_new_raw_public_key(NID_ED25519, NULL, KLEE_PUBKEY, 32), *c = EVP_MD_CTX_new();
    int ok = k && c && EVP_DigestVerifyInit(c, NULL, NULL, NULL, k) == 1 && EVP_DigestVerify(c, sig, 64, (const uint8_t *)m, body) == 1;
    EVP_MD_CTX_free(c); EVP_PKEY_free(k); return ok;
}
static int vername(const char *v) { if (!*v) return 0; for (; *v; v++) if (!isalnum((unsigned char)*v) && *v != '.' && *v != '-') return 0; return 1; }
static const char *parse(const char *m, int len, struct man *o) {   // NULL = tamam (yama iceren gecerli manifest)
    char b[64], n[32];
    memset(o, 0, sizeof *o);
    if (!sig_ok(m, len)) return "bad-signature";
    if (field(m, "klee-update", b, sizeof b) || strcmp(b, "1")) return "bad-format";
    if (field(m, "seq", n, sizeof n) || (o->seq = atoll(n)) <= 0) return "bad-format";
    if (field(m, "base", o->base, sizeof o->base) || field(m, "version", o->version, sizeof o->version)) return "no-patch";
    if (!vername(o->version) || !vername(o->base)) return "bad-format";
    if (field(m, "size", n, sizeof n) || (o->size = atoll(n)) <= 0 || o->size > MAXIMG) return "bad-format";
    if (field(m, "sha256", o->sha, sizeof o->sha) || strlen(o->sha) != 64) return "bad-format";
    char v[128]; prop("ro.klee.version", v);
    if (!*v || strcmp(v, o->base)) return "wrong-base";
    return NULL;
}
static const char *load(const char *slot, struct man *o) {
    static char m[MAXMAN]; char p[PATH_MAX];
    int n = slurp(P(p, "%s/manifest", slot), m, sizeof m); if (n <= 0) { memset(o, 0, sizeof *o); return "none"; }
    return parse(m, n, o);
}
static void hex(const uint8_t *d, char *o) { for (int i = 0; i < 32; i++) sprintf(o + 2 * i, "%02x", d[i]); }
static int img_ok(int f, const struct man *m) {
    static uint8_t b[1 << 20]; uint8_t d[32]; char h[65]; SHA256_CTX c; long long t = 0; ssize_t r;
    SHA256_Init(&c); while ((r = read(f, b, sizeof b)) > 0) { SHA256_Update(&c, b, r); t += r; }
    SHA256_Final(d, &c); hex(d, h); return r == 0 && t == m->size && !strcmp(h, m->sha);
}

// ---------- acilis ----------
// Yama yalniz bu agaclarin altindaki klasorlere binebilir; init/SELinux zaten okunmus olur, oraya binmek ise yaramaz
__attribute__((unused)) static int target_ok(const char *p) {
    if (strstr(p, "..") || strstr(p, "//") || p[strlen(p) - 1] == '/') return 0;
    for (const char *c = p; *c; c++) if (!isalnum((unsigned char)*c) && !strchr("/._-", *c)) return 0;
    if (strstr(p, "/selinux") || strstr(p, "etc/init") || !strcmp(p, "system/etc") || !strcmp(p, "system/bin")) return 0;
    return !strncmp(p, "system/", 7) || !strncmp(p, "system_ext/", 11) || !strncmp(p, "product/", 8);
}
#ifdef HOSTTEST
static int attach(const char *img, const char *mnt) { LOGF("ATTACH %s", img); (void)mnt; return getenv("T_ATTACHFAIL") ? -1 : 0; }
static int bind_all(const char *mnt) { (void)mnt; return 0; }
#else
static int attach(const char *img, const char *mnt) {
    int f = open(img, O_RDONLY | O_CLOEXEC | O_NOFOLLOW); if (f < 0) return -1;
    int c = open("/dev/loop-control", O_RDWR | O_CLOEXEC), l = -1; char dev[64];
    for (int i = 0; c >= 0 && l < 0 && i < 8; i++) {   // baska biri ayni bos aygiti kaparsa yeniden dene
        int n = ioctl(c, LOOP_CTL_GET_FREE); if (n < 0) break;
        snprintf(dev, sizeof dev, "/dev/block/loop%d", n);
        for (int k = 0; k < 50 && (l = open(dev, O_RDWR | O_CLOEXEC)) < 0; k++) usleep(20000);   // ueventd dugumu acana kadar
        if (l < 0) break;
        struct loop_config lc = {.fd = f, .block_size = 4096, .info = {.lo_flags = LO_FLAGS_READ_ONLY | LO_FLAGS_AUTOCLEAR}};
        if (ioctl(l, LOOP_CONFIGURE, &lc)) { int e = errno; close(l); l = -1; if (e != EBUSY) { LOGF("LOOP_CONFIGURE: %s", strerror(e)); break; } }
    }
    if (c >= 0) close(c);
    close(f); if (l < 0) { LOGF("loop aygiti yok: %s", strerror(errno)); return -1; }
    mkdir(mnt, 0755);
    int r = mount(dev, mnt, "erofs", MS_RDONLY | MS_NODEV | MS_NOSUID, NULL); if (r) LOGF("erofs: %s", strerror(errno));
    close(l); return r;   // AUTOCLEAR: umount olunca aygit kendiliginden birakilir
}
static int bind_all(const char *mnt) {
    char p[PATH_MAX], list[8192], done[64][256]; int n = 0, bad = 0;
    snprintf(p, sizeof p, "%s/mod.list", mnt); if (slurp(p, list, sizeof list) <= 0) { LOGF("mod.list okunamadi: %s", strerror(errno)); return -1; }
    char *sv; for (char *l = strtok_r(list, "\n", &sv); l && !bad; l = strtok_r(NULL, "\n", &sv)) {
        if (!*l || *l == '#') continue;
        struct stat a, b; char t[300], s[PATH_MAX], o[PATH_MAX * 2];
        if (n == 64 || strlen(l) > 250 || !target_ok(l)) { LOGF("izinsiz hedef: %s", l); bad = 1; break; }
        snprintf(t, sizeof t, "/%s", l); snprintf(s, sizeof s, "%s/%s", mnt, l); snprintf(o, sizeof o, "lowerdir=%s:%s", s, t);
        if (stat(t, &a) || stat(s, &b) || !S_ISDIR(a.st_mode) || !S_ISDIR(b.st_mode) || mount("overlay", t, "overlay", MS_RDONLY, o)) {
            LOGF("baglanamadi: %s (%s)", l, strerror(errno)); bad = 1; break; }
        strcpy(done[n++], t);
    }
    if (bad || !n) { while (n--) umount2(done[n], MNT_DETACH); return -1; }   // yarim yama birakma
    LOGF("%d klasor baglandi", n); return 0;
}
#endif

// PackageManager eski APK bilgisini onbellekten okumasin (dosya tarihi yanilticidir): etkin yama degisince temizle
static void clear_pkgcache(void) {
    char p[PATH_MAX]; snprintf(p, sizeof p, "%s/data/system/package_cache", R);
    DIR *d = opendir(p); struct dirent *e;
    if (!d) return;
    while ((e = readdir(d))) {
        if (e->d_name[0] == '.') continue;
        int s = openat(dirfd(d), e->d_name, O_RDONLY | O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC);
        if (s < 0) { unlinkat(dirfd(d), e->d_name, 0); continue; }
        DIR *q = fdopendir(s); struct dirent *g;
        while (q && (g = readdir(q))) if (g->d_name[0] != '.') unlinkat(s, g->d_name, 0);
        if (q) closedir(q);   // alt dizin kalir; PackageManager yeniden kullanir
    }
    closedir(d); LOGF("package_cache temizlendi");
}
static int devmod(void) {   // gelistirme modulu (klee_modmount) etkinse yama binmez
    char p[PATH_MAX]; snprintf(p, sizeof p, "%s/data/local/tmp/klee_mod/mod.img", R); if (access(p, F_OK)) return 0;
    snprintf(p, sizeof p, "%s/data/local/tmp/klee_mod/disable", R); return access(p, F_OK) != 0;
}
static void drop_current(const char *why) {   // etkin yamayi at, varsa oncekine don
    struct man m; char v[128]; load("current", &m); LOGF("geri donus (%s): %s", why, m.version);
    snprintf(v, sizeof v, "%s\n", *m.version ? m.version : "?"); rmslot("current");
    if (has("previous") && !load("previous", &m)) mvslot("previous", "current"); else rmslot("previous");
    if (strcmp(why, "user")) put("rolledback", v);
}
static int cmd_mount(void) {
    char p[PATH_MAX], q[64], was[64], mnt[PATH_MAX]; struct man m; const char *e;
    mkdir(D, 0700); chmod(D, 0700);
    // 1) Onceki acilis yarim kaldiysa. Daha once saglam acilmis yamaya bir hak daha: neden pil/elle kapatma olabilir.
    if (has("pending")) {
        get("pending", q, sizeof q); int n = atoi(q), lim = access(P(p, "current/good"), F_OK) ? 1 : 2;
        if (n >= lim) { drop_current("boot-failed"); del("pending"); }
    }
    // 2) Kullanicinin istegi
    if (has("revert")) { del("revert"); if (has("current")) drop_current("user"); del("pending"); }
    else if (has("ready")) {
        del("ready"); e = load("staged", &m);
        if (e) { LOGF("bekleyen yama atlandi: %s", e); rmslot("staged"); }
        else {
            struct man c;
            if (!load("current", &c) && !access(P(p, "current/good"), F_OK)) mvslot("current", "previous");   // yalniz saglam yama yedek olur
            else rmslot("current");
            mvslot("staged", "current"); del("pending"); del("rolledback"); LOGF("yeni yama: %s", m.version);
        }
    }
    // 3) Dogrula ve bagla. Basarisizsa yama yok; taban acilir.
    get("applied", was, sizeof was); *q = 0; del("error");
    while (has("current")) {   // en cok iki tur: etkin yama, olmazsa onceki
        e = NULL;
        if (devmod()) e = "dev-module";
        else if (!(e = load("current", &m))) {
            int f = open(P(p, "current/patch.img"), O_RDONLY | O_CLOEXEC | O_NOFOLLOW);
            if (f < 0 || !img_ok(f, &m)) e = "bad-image";
            if (f >= 0) close(f);
        }
        if (!e) {
            char c[16]; get("pending", c, sizeof c); snprintf(c, sizeof c, "%d\n", atoi(c) + 1);
            snprintf(mnt, sizeof mnt, "%s/mnt/klee_update", R);
            if (put("pending", c)) e = "storage";              // geri donus isareti yazilamiyorsa hic baslama
            else if (attach(p, mnt)) e = "mount-failed";
            else if (bind_all(mnt)) { umount2(mnt, MNT_DETACH); e = "mount-failed"; }
            if (e) del("pending"); else snprintf(q, sizeof q, "%s", m.version);
        }
        if (!e) break;
        LOGF("yama yuklenmedi: %s", e);
        if (!strcmp(e, "wrong-base")) { rmslot("current"); rmslot("previous"); break; }   // yeni taban eski yamayi zaten icerir
        if (strcmp(e, "dev-module") && strcmp(e, "storage")) { drop_current(e); continue; }   // bozuk ya da baglanamayan yama: at, oncekini dene
        char s[64]; snprintf(s, sizeof s, "%s\n", e); put("error", s); break;
    }
    if (strcmp(q, was)) { clear_pkgcache(); put("applied", q); }
    LOGF("etkin: %s", *q ? q : "taban"); return 0;
}
static int cmd_booted(void) {
    char a[64], p[PATH_MAX]; get("applied", a, sizeof a);
    if (*a && has("pending")) { put("current/good", "1\n"); LOGF("acilis tamam: %s", a); }
    del("pending"); (void)p; return 0;
}

// ---------- soket ----------
static void say(int c, const char *f, ...) { char b[512]; va_list a; va_start(a, f); int n = vsnprintf(b, sizeof b, f, a); va_end(a); if (n > (int)sizeof b - 1) n = sizeof b - 1; (void)!send(c, b, n, MSG_NOSIGNAL); }
static int peer_ok(int c) {
    struct ucred u; socklen_t l = sizeof u; if (getsockopt(c, SOL_SOCKET, SO_PEERCRED, &u, &l)) return 0;
    if (u.uid == 0) return 1;
#ifdef HOSTTEST
    if (getenv("T_ANYUID")) return 1;
#endif
    char p[PATH_MAX], line[4096]; snprintf(p, sizeof p, "%s/data/system/packages.list", R);
    FILE *f = fopen(p, "re"); int ok = 0; char n[256]; unsigned id;
    while (f && !ok && fgets(line, sizeof line, f)) ok = sscanf(line, "%255s %u", n, &id) == 2 && !strcmp(n, PKG) && id == u.uid;
    if (f) fclose(f);
    return ok;
}
static void status(int c) {
    char b[128]; struct man m;
    prop("ro.klee.version", b); say(c, "ok\nbase=%s\n", b);
    get("applied", b, sizeof b); say(c, "active=%s\n", b);
    say(c, "seq=%lld\n", load("current", &m) ? 0 : m.seq);
    say(c, "previous=%s\n", load("previous", &m) ? "" : m.version);
    if (has("ready") && !load("staged", &m)) say(c, "staged=%s\n", m.version);
    if (has("revert")) say(c, "revert=1\n");
    if (devmod()) say(c, "devmodule=1\n");
    get("rolledback", b, sizeof b); if (*b) say(c, "rolledback=%s\n", b);
    get("error", b, sizeof b); if (*b) say(c, "error=%s\n", b);
}
static const char *check(const char *m, int len, struct man *o) {
    struct man c; const char *e = parse(m, len, o); if (e) return e;
    if (!load("current", &c) && o->seq <= c.seq) return "not-newer";
    return NULL;
}
static const char *stage(const char *m, int len, int in) {
    struct man o; const char *e = check(m, len, &o); if (e) return e;
    struct stat st; struct statvfs v;
    if (in < 0 || fstat(in, &st) || !S_ISREG(st.st_mode) || st.st_size != o.size) return "bad-image";
    del("ready"); rmslot("staged");
    if (statvfs(D, &v)) return "storage";
    long long avail = (long long)(v.f_bavail * v.f_frsize);
#ifdef HOSTTEST
    if (getenv("T_FREE")) avail = atoll(getenv("T_FREE"));
#endif
    if (avail < o.size + (64LL << 20)) return "no-space";
    char p[PATH_MAX]; mkdir(P(p, "staged"), 0700);
    int f = open(P(p, "staged/patch.img"), O_RDWR | O_CREAT | O_TRUNC | O_CLOEXEC, 0600); if (f < 0) return "storage";
    static char b[1 << 20]; long long off = 0; ssize_t r = 0;
    while (off < o.size && (r = pread(in, b, sizeof b, off)) > 0) { if (write(f, b, r) != r) { r = -1; break; } off += r; }
    e = r < 0 ? "storage" : NULL;
    if (!e && (fsync(f) || lseek(f, 0, SEEK_SET))) e = "storage";
    if (!e && !img_ok(f, &o)) e = "bad-image";     // bizim kopyamiz dogrulanir; uygulama dosyayi sonradan degistirse de fark etmez
    close(f);
    if (!e && put("staged/manifest", m)) e = "storage";
    if (!e) { del("revert"); if (put("ready", "1\n")) e = "storage"; }
    if (e) { del("ready"); rmslot("staged"); }
    LOGF("hazirlama %s: %s", o.version, e ? e : "tamam"); return e;
}
static void client(int c) {   // istek: "<komut> [uzunluk]\n[manifest]"; stage icin ilk mesajda dosya fd'si
    static char b[MAXMAN + 64]; int n = 0, in = -1, len = 0; char cmd[16] = ""; char *body = NULL;
    struct timeval tv = {.tv_sec = 10}; setsockopt(c, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof tv); setsockopt(c, SOL_SOCKET, SO_SNDTIMEO, &tv, sizeof tv);
    for (;;) {
        char cb[CMSG_SPACE(sizeof(int) * 4)]; struct iovec io = {b + n, sizeof b - 1 - n};
        struct msghdr h = {.msg_iov = &io, .msg_iovlen = 1, .msg_control = cb, .msg_controllen = sizeof cb};
        ssize_t r = recvmsg(c, &h, MSG_CMSG_CLOEXEC); if (r <= 0) goto out;
        for (struct cmsghdr *m = CMSG_FIRSTHDR(&h); m; m = CMSG_NXTHDR(&h, m)) if (m->cmsg_level == SOL_SOCKET && m->cmsg_type == SCM_RIGHTS) {
            int k = (m->cmsg_len - CMSG_LEN(0)) / sizeof(int), *q = (int *)CMSG_DATA(m);
            for (int i = 0; i < k; i++) { if (in < 0) in = q[i]; else close(q[i]); }
        }
        n += r; b[n] = 0;
        if (!body) { char *nl = strchr(b, '\n'); if (!nl) { if (n > 60) goto out; continue; }
            if (sscanf(b, "%15s %d", cmd, &len) < 1 || len < 0 || len >= MAXMAN) goto out;
            body = nl + 1; }
        if (n - (body - b) >= len) break;
        if (n >= (int)sizeof b - 1) goto out;
    }
    body[len] = 0; const char *e = "bad-request"; struct man m;
    if (!peer_ok(c)) { say(c, "err=denied\n"); goto out; }   // istek okunduktan sonra: yoksa cevap karsiya ulasmiyor
    if (!strcmp(cmd, "status")) { status(c); goto out; }
    else if (!strcmp(cmd, "check")) e = check(body, len, &m);
    else if (!strcmp(cmd, "stage")) e = stage(body, len, in);
    else if (!strcmp(cmd, "cancel")) { del("ready"); del("revert"); rmslot("staged"); e = NULL; }
    else if (!strcmp(cmd, "revert")) { if (!has("current")) e = "none"; else { del("ready"); rmslot("staged"); e = put("revert", "1\n") ? "storage" : NULL; } }
    else if (!strcmp(cmd, "ack")) { del("rolledback"); e = NULL; }
    if (e) say(c, "err=%s\n", e); else say(c, "ok\n");
out:
    if (in >= 0) close(in);
}
static int cmd_serve(void) {
    const char *e = getenv("ANDROID_SOCKET_kleeupd"); if (!e) return 1;
    int s = atoi(e); if (listen(s, 4)) return 1;
    for (;;) {
        // Bekci: yama bagliyken 6 dakikada acilis bitmediyse bir kez yeniden baslat; 'pending' durdugu icin sonraki acilis geri doner.
        int wait = -1; char v[128];
        if (has("pending")) { prop("sys.boot_completed", v); if (strcmp(v, "1")) { if (uptime() > 360) { LOGF("acilis bitmedi, yeniden baslatiliyor"); reboot_now(); } wait = 10000; } }
        struct pollfd p = {s, POLLIN, 0}; int r = poll(&p, 1, wait);
        if (r < 0 && errno != EINTR) return 1;
        if (r <= 0) continue;
        int c = accept4(s, NULL, NULL, SOCK_CLOEXEC); if (c >= 0) { client(c); close(c); }
    }
}
int main(int n, char **a) {
#ifdef HOSTTEST
    snprintf(R, sizeof R, "%s", getenv("T_ROOT"));
#endif
    snprintf(D, sizeof D, "%s/data/klee_update", R); umask(077);
    if (n == 2 && !strcmp(a[1], "mount")) return cmd_mount();
    if (n == 2 && !strcmp(a[1], "booted")) return cmd_booted();
    if (n == 2 && !strcmp(a[1], "serve")) return cmd_serve();
    fprintf(stderr, "kleeupd mount|booted|serve\n"); return 2;
}
