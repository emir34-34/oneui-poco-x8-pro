package com.klee.updater;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.ParcelFileDescriptor;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.FileDescriptor;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** kleeupd soketi. Imza, taban ve sira denetimi yalniz orada yapilir; uygulama sonucuna uyar. */
final class Daemon {
    /** Hata kodu (kleeupd'deki adlar); null = tamam. */
    static String call(String cmd, byte[] body, File img) {
        Map<String, String> r = ask(cmd, body, img);
        return r.containsKey("err") ? r.get("err") : r.containsKey("ok") ? null : "no-service";
    }

    static Map<String, String> status() { return ask("status", null, null); }

    private static Map<String, String> ask(String cmd, byte[] body, File img) {
        Map<String, String> r = new HashMap<>();
        try (LocalSocket s = new LocalSocket(); ParcelFileDescriptor f = img == null ? null : ParcelFileDescriptor.open(img, ParcelFileDescriptor.MODE_READ_ONLY)) {
            s.connect(new LocalSocketAddress("kleeupd", LocalSocketAddress.Namespace.RESERVED));
            s.setSoTimeout(120_000);
            if (f != null) s.setFileDescriptorsForSend(new FileDescriptor[]{f.getFileDescriptor()});
            int n = body == null ? 0 : body.length;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            o.write((cmd + " " + n + "\n").getBytes(StandardCharsets.US_ASCII));
            if (n > 0) o.write(body);
            s.getOutputStream().write(o.toByteArray());
            s.getOutputStream().flush();
            for (String l : new String(readAll(s.getInputStream(), 1 << 16), StandardCharsets.UTF_8).split("\n")) {
                int e = l.indexOf('=');
                if (e > 0) r.put(l.substring(0, e), l.substring(e + 1)); else if (!l.isEmpty()) r.put(l, "");
            }
        } catch (IOException e) { android.util.Log.w("KleeUpdater", "kleeupd: " + e); }
        return r;
    }

    static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) { o.write(b, 0, n); if (o.size() > max) throw new IOException("cok buyuk"); }
        return o.toByteArray();
    }
}
