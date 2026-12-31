package app.drivehome.launcher;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.security.KeyStore;
import java.security.cert.*;
import java.util.Collection;
import javax.net.ssl.*;

/** Downloads over HTTPS. Old car screens lack the certificates today's sites use, so current ones come with the app. */
final class Net {
    private static SSLSocketFactory secure;

    /** Accepts what the screen itself trusts, or what the given list of certificate authorities vouches for. Anything else is refused. */
    static X509TrustManager trust(InputStream pem) throws Exception {
        KeyStore k = KeyStore.getInstance(KeyStore.getDefaultType());
        k.load(null, null);
        Collection<? extends Certificate> all = CertificateFactory.getInstance("X.509").generateCertificates(new BufferedInputStream(pem));
        int n = 0;
        for (Certificate c : all) k.setCertificateEntry("r" + n++, c);
        final X509TrustManager system = manager(null), ours = manager(k);
        return new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] c, String t) throws CertificateException { system.checkClientTrusted(c, t); }
            @Override public void checkServerTrusted(X509Certificate[] c, String t) throws CertificateException {
                try { system.checkServerTrusted(c, t); } catch (CertificateException e) { ours.checkServerTrusted(c, t); }
            }
            @Override public X509Certificate[] getAcceptedIssuers() { return ours.getAcceptedIssuers(); }
        };
    }
    private static X509TrustManager manager(KeyStore k) throws Exception {
        TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        f.init(k);
        for (TrustManager t : f.getTrustManagers()) if (t instanceof X509TrustManager) return (X509TrustManager) t;
        throw new IllegalStateException("no trust manager");
    }
    private static synchronized SSLSocketFactory secure(Context c) {
        if (secure == null) try (InputStream in = c.getAssets().open("roots.pem")) {
            SSLContext s = SSLContext.getInstance("TLS");
            s.init(null, new TrustManager[]{trust(in)}, null);
            secure = s.getSocketFactory();
        } catch (Exception e) {
            android.util.Log.w("DriveHome", "certificates", e);
            secure = HttpsURLConnection.getDefaultSSLSocketFactory();
        }
        return secure;
    }

    static byte[] get(Context x, String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        if (c instanceof HttpsURLConnection) ((HttpsURLConnection) c).setSSLSocketFactory(secure(x));
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        c.setRequestProperty("User-Agent", "DriveHomeLauncher/2.4 (Android)");
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            InputStream in = c.getInputStream();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        } finally { c.disconnect(); }
    }

    /** A failure in words the driver can act on. */
    static String why(Throwable e, long now) {
        if (now < 1767225600000L) return "Set the date and time on this screen, then the map can load"; // before 2026
        if (e instanceof SSLException) return "The map couldn't make a secure connection";
        if (e instanceof IOException && String.valueOf(e.getMessage()).startsWith("HTTP ")) return "The map service refused (" + e.getMessage() + ")";
        return "No internet for the map. Use Wi-Fi or your phone's hotspot";
    }
}
