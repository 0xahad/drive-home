package app.drivehome.launcher;

import static org.junit.Assert.*;
import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.location.Location;
import android.os.*;
import android.view.View;
import java.io.*;
import java.net.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class AppTest {
    /** Answers like an ELM327 on a CAN car with one stored code. */
    static ServerSocket elm() throws Exception {
        ServerSocket s = new ServerSocket(0);
        Thread t = new Thread(() -> {
            try (Socket c = s.accept()) {
                InputStream in = c.getInputStream(); OutputStream o = c.getOutputStream();
                StringBuilder b = new StringBuilder();
                boolean cleared = false;
                for (int ch; (ch = in.read()) >= 0; ) {
                    if (ch != '\r') { b.append((char) ch); continue; }
                    String q = b.toString(), r; b.setLength(0);
                    switch (q) {
                        case "ATZ": r = "ATZ\r\rELM327 v1.5"; break;
                        case "ATDPN": r = "A6"; break;
                        case "ATRV": r = "14.2V"; break;
                        case "0100": r = "SEARCHING...\r4100183B8001"; break; // 04 05 0C 0D 0F 11 20
                        case "0120": r = "412000020001"; break; // 2F 40
                        case "0140": r = "414000000000"; break;
                        case "010C": r = "410C1F40"; break;
                        case "010D": r = "410D50"; break;
                        case "0105": r = "410582"; break;
                        case "0104": r = "410440"; break;
                        case "0111": r = "411133"; break;
                        case "010F": r = "410F41"; break;
                        case "012F": r = "412F99"; break;
                        case "03": r = cleared ? "4300" : "43020301" + "0420"; break;
                        case "07": r = "4700"; break;
                        case "04": r = "44"; cleared = true; break;
                        default: r = q.startsWith("AT") ? "OK" : "NO DATA";
                    }
                    o.write((r + "\r\r>").getBytes()); o.flush();
                }
            } catch (Exception e) { }
        });
        t.setDaemon(true); t.start();
        return s;
    }
    static void idle(long ms) { ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS); }
    static void shot(Activity a, String name) throws Exception {
        View v = a.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        new File(System.getProperty("shots")).mkdirs();
        try (FileOutputStream o = new FileOutputStream(System.getProperty("shots") + "/" + name + "_" + v.getWidth() + "x" + v.getHeight() + "_" + Build.VERSION.SDK_INT + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
    }
    static void demo(Context c) {
        Ui.prefs(c).edit().putBoolean("setup", true).putInt("paint", 1).commit();
        HomeActivity.seed(c);
        Shadows.shadowOf((android.app.Application) c.getApplicationContext()).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION);
        Location l = new Location("gps");
        l.setLatitude(51.5074); l.setLongitude(-0.1278); l.setSpeed(13); l.setBearing(40); l.setAccuracy(5);
        DriveService.fix = l; DriveService.fixAt = SystemClock.elapsedRealtime();
        DriveService.tripMeters = 12340;
        MapView.server = "http://127.0.0.1:1/";
    }
    <T extends Activity> void screens(String q) throws Exception {
        RuntimeEnvironment.setQualifiers(q);
        Context c = RuntimeEnvironment.getApplication();
        demo(c);
        ActivityController<HomeActivity> h = Robolectric.buildActivity(HomeActivity.class).setup();
        idle(50); shot(h.get(), "home");
        GreetingActivity g = Robolectric.buildActivity(GreetingActivity.class, new Intent().putExtra("bye", false)).setup().get();
        long end = SystemClock.uptimeMillis() + 3500;
        while (SystemClock.uptimeMillis() < end) idle(100);
        shot(g, "greeting");
        assertFalse(g.isFinishing());
        end = SystemClock.uptimeMillis() + 9000;
        while (SystemClock.uptimeMillis() < end) idle(100);
        assertTrue("greeting closes by itself", g.isFinishing());
        for (Class<? extends Activity> k : Arrays.asList(SettingsActivity.class, AppsActivity.class, SportActivity.class, EngineActivity.class)) {
            Activity a = Robolectric.buildActivity(k).setup().get();
            idle(200); shot(a, k.getSimpleName());
        }
    }
    @Test @Config(sdk = {28, 33}) public void landscape() throws Exception { screens("w1024dp-h600dp-land-mdpi"); }
    @Test @Config(sdk = 28) public void wide() throws Exception { screens("w1280dp-h480dp-land-mdpi"); }
    @Test @Config(sdk = 28) public void tall() throws Exception { screens("w768dp-h1024dp-port-mdpi"); }

    @Test @Config(sdk = {28, 33}) public void engineData() throws Exception {
        RuntimeEnvironment.setQualifiers("w1024dp-h600dp-land-mdpi");
        Context c = RuntimeEnvironment.getApplication();
        demo(c);
        ServerSocket s = elm();
        Obd o = new Obd("tcp:127.0.0.1:" + s.getLocalPort());
        DriveService.obd = o;
        try {
            for (int i = 0; i < 100 && Float.isNaN(o.get(Obd.FUEL)); i++) Thread.sleep(50);
            assertTrue(o.live);
            assertEquals(2000, o.get(Obd.RPM), .1); assertEquals(80, o.get(Obd.SPEED), .1);
            assertEquals(90, o.get(Obd.COOLANT), .1); assertEquals(60, o.get(Obd.FUEL), .1);
            assertEquals(80, DriveService.speedKmh(), .1);
            o.requestCodes();
            for (int i = 0; i < 100 && o.codes == null; i++) Thread.sleep(50);
            assertEquals(Arrays.asList("P0301", "P0420"), o.codes.stored);
            assertTrue(o.codes.complete);
            Activity a = Robolectric.buildActivity(EngineActivity.class).setup().get();
            idle(300); shot(a, "engine_live");
            o.requestClear();
            for (int i = 0; i < 100 && (o.codes == null || !o.codes.stored.isEmpty() || o.clearResult == null); i++) Thread.sleep(50);
            assertEquals("Codes cleared", o.clearResult);
        } finally { o.close(); DriveService.obd = null; s.close(); }
    }
    @Test @Config(sdk = 28) public void mapShowsTiles() throws Exception {
        RuntimeEnvironment.setQualifiers("w1024dp-h600dp-land-mdpi");
        Context c = RuntimeEnvironment.getApplication();
        demo(c);
        Ui.prefs(c).edit().putInt("body", 2).putInt("paint", 0).putInt("theme", 1).commit();
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(b); k.drawColor(0xFFF2EFE9);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setColor(0xFFFFFFFF); p.setStrokeWidth(14);
        k.drawLine(0, 90, 256, 90, p); k.drawLine(120, 0, 120, 256, p); p.setColor(0xFFF7C97F); k.drawLine(0, 200, 256, 200, p);
        ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.PNG, 90, o);
        com.sun.net.httpserver.HttpServer s = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        List<String> asked = Collections.synchronizedList(new ArrayList<>());
        s.createContext("/", x -> {
            String q = x.getRequestURI().getPath();
            asked.add(q);
            File real = new File("/tmp/tiles" + q.replaceFirst("/16/(\\d+)/", "/$1-")); // real tiles when they have been fetched
            byte[] z = real.exists() ? java.nio.file.Files.readAllBytes(real.toPath()) : o.toByteArray();
            x.sendResponseHeaders(200, z.length); x.getResponseBody().write(z); x.close();
        });
        s.start();
        MapView.server = "http://127.0.0.1:" + s.getAddress().getPort() + "/";
        MapView.tried.clear(); MapView.problem = null;
        try {
            HomeActivity a = Robolectric.buildActivity(HomeActivity.class).setup().get();
            shot(a, "home_map");
            for (int i = 0; i < 10; i++) { Thread.sleep(100); idle(100); }
            shot(a, "home_map");
            assertTrue(asked.toString(), asked.contains("/16/32744/21792.png"));
        } finally { s.stop(0); }
    }
    @Test @Config(sdk = 28) public void appsOpenAndCanBePicked() throws Exception {
        RuntimeEnvironment.setQualifiers("w1024dp-h600dp-land-mdpi");
        Context c = RuntimeEnvironment.getApplication();
        demo(c);
        ShadowPackageManager pm = Shadows.shadowOf(c.getPackageManager());
        for (String n : new String[]{"Maps", "Radio", "Bluetooth"}) {
            ComponentName k = new ComponentName("com.test." + n.toLowerCase(), "com.test.Main");
            android.content.pm.ActivityInfo i = pm.addActivityIfNotPresent(k);
            i.nonLocalizedLabel = n; pm.addOrUpdateActivity(i);
            IntentFilter f = new IntentFilter(Intent.ACTION_MAIN); f.addCategory(Intent.CATEGORY_LAUNCHER);
            pm.addIntentFilterForActivity(k, f);
        }
        AppsActivity a = Robolectric.buildActivity(AppsActivity.class).setup().get();
        for (int i = 0; i < 10; i++) { Thread.sleep(50); idle(50); }
        shot(a, "apps_list");
        android.widget.GridView g = (android.widget.GridView) ((android.view.ViewGroup) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0)).getChildAt(2);
        assertEquals(3, g.getCount());
        g.performItemClick(g, 1, 1);
        assertEquals("com.test.maps", Shadows.shadowOf(a).getNextStartedActivity().getComponent().getPackageName());
        a = Robolectric.buildActivity(AppsActivity.class, new Intent().putExtra("slot", "nav")).setup().get();
        for (int i = 0; i < 10; i++) { Thread.sleep(50); idle(50); }
        g = (android.widget.GridView) ((android.view.ViewGroup) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0)).getChildAt(2);
        g.performItemClick(g, 1, 1);
        assertEquals("com.test.maps", Ui.prefs(c).getString("app_nav", ""));
        assertTrue(a.isFinishing());
    }
    @Test @Config(sdk = {28, 33}) public void voiceIsBuiltIn() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        demo(c);
        List<String> all = new ArrayList<>(Arrays.asList("bye_0", "hello_1", "bond"));
        for (int h = 0; h < 24; h++) all.addAll(GreetingActivity.lines(2, h, false, 0, 0));
        for (int d = -12; d < 58; d++) all.addAll(GreetingActivity.lines(0, 9, true, d, 5));
        for (String n : all) try (android.content.res.AssetFileDescriptor f = c.getAssets().openFd("voice/" + n + ".ogg")) { assertTrue(f.getLength() > 2000); }
        assertEquals(Arrays.asList("hello_0"), GreetingActivity.lines(0, 9, false, 20, 5));
        assertEquals(Arrays.asList("hello_0", "temp_20"), GreetingActivity.lines(0, 9, true, 20.3f, Float.NaN));
        GreetingActivity g = Robolectric.buildActivity(GreetingActivity.class, new Intent()).setup().get();
        assertEquals("bond", g.queue.peek());
    }
    /** The car's screen is an 8227L that really runs Android 6; 7 is the oldest the simulator offers. */
    @Test @Config(sdk = 24) @GraphicsMode(GraphicsMode.Mode.LEGACY) public void oldAndroid() throws Exception {
        RuntimeEnvironment.setQualifiers("w1024dp-h600dp-land-mdpi");
        Context c = RuntimeEnvironment.getApplication();
        demo(c);
        DriveService.CHANNELS = false; // the simulator also carries newer classes, so set what a real old screen would find
        ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", 28); // these screens can claim to be newer
        try {
            for (Class<? extends Activity> k : Arrays.asList(HomeActivity.class, GreetingActivity.class, SettingsActivity.class, SportActivity.class, EngineActivity.class, AppsActivity.class)) {
                Activity a = Robolectric.buildActivity(k).create().start().resume().get();
                assertFalse(k.getSimpleName(), a.isFinishing());
            }
            next(c);
            DriveService.fix = null;
            Robolectric.buildService(DriveService.class, new Intent().putExtra("why", "acc")).create().startCommand(0, 1);
            idle(1000);
            assertEquals(".GreetingActivityfalse", next(c));
        } finally { ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", 24); }
    }
    @Test @Config(sdk = {28, 33}) public void volumeFollowsTouch() {
        Context c = RuntimeEnvironment.getApplication();
        android.media.AudioManager m = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int s = android.media.AudioManager.STREAM_MUSIC, max = m.getStreamMaxVolume(s);
        m.setStreamVolume(s, 5, 0);
        VolumeBar v = new VolumeBar(c);
        new android.widget.FrameLayout(c).addView(v);
        v.layout(0, 0, 250, 50);
        touch(v, 10); assertEquals(4, m.getStreamVolume(s));
        touch(v, 240); touch(v, 240); assertEquals(6, m.getStreamVolume(s));
        touch(v, 200); assertEquals(max, m.getStreamVolume(s));
        touch(v, 240); assertEquals(max, m.getStreamVolume(s));
        touch(v, 50); assertEquals(0, m.getStreamVolume(s));
    }
    private static void touch(View v, float x) {
        for (int a : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) v.onTouchEvent(android.view.MotionEvent.obtain(0, 0, a, x, 25, 0));
    }
    @Test @Config(sdk = {28, 33}) public void secureDownloads() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        javax.net.ssl.X509TrustManager t;
        try (InputStream in = c.getAssets().open("roots.pem")) { t = Net.trust(in); }
        boolean isrg = false;
        for (java.security.cert.X509Certificate x : t.getAcceptedIssuers()) isrg |= x.getSubjectDN().getName().contains("ISRG Root X1");
        assertTrue(isrg);
        String d = System.getProperty("certs");
        java.security.cert.X509Certificate good = cert(d + "/good.pem"), bad = cert(d + "/bad.pem");
        try (InputStream in = new FileInputStream(d + "/ca.pem")) { t = Net.trust(in); }
        t.checkServerTrusted(new java.security.cert.X509Certificate[]{good}, "RSA");
        try { t.checkServerTrusted(new java.security.cert.X509Certificate[]{bad}, "RSA"); fail("unknown authority accepted"); } catch (java.security.cert.CertificateException e) { }
        assertTrue(Net.why(new IOException("x"), 0).contains("date"));
        assertTrue(Net.why(new javax.net.ssl.SSLHandshakeException("x"), 1798700000000L).contains("secure"));
    }
    private static java.security.cert.X509Certificate cert(String f) throws Exception {
        try (InputStream in = new FileInputStream(f)) { return (java.security.cert.X509Certificate) java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(in); }
    }
    @Test @Config(sdk = 28) public void parsing() {
        List<String> l = new ArrayList<>();
        assertTrue(Obd.parseCodes("00A\r0:430401080118\r1:01710442000000\r", "43", true, l));
        assertEquals(Arrays.asList("P0108", "P0118", "P0171", "P0442"), l);
        l.clear();
        assertTrue(Obd.parseCodes("43013300000000\r", "43", false, l));
        assertEquals(Arrays.asList("P0133"), l);
        l.clear();
        assertFalse(Obd.parseCodes("00A\r0:430401080118\r", "43", true, l));
        assertNull(Obd.decode(Obd.RPM, "NO DATA"));
        l.clear(); Obd.parseCodes("4301C123", "43", true, l); assertEquals("U0123", l.get(0));
    }
    @Test @Config(sdk = 28) public void timer() {
        SportActivity.Run r = new SportActivity.Run(100);
        r.feed(0, 40); assertEquals(0, r.state);
        r.feed(1, 0); r.feed(2, 0); r.feed(3, 12); 
        for (int i = 4; i <= 12; i++) r.feed(i, (i - 2) * 12);
        assertEquals(SportActivity.Run.DONE, r.state);
        assertEquals(10.333 - 2.5, r.time, .01);
    }
    private String next(Context c) {
        Intent i = null, n;
        ShadowApplication a = Shadows.shadowOf((android.app.Application) c.getApplicationContext());
        while ((n = a.getNextStartedActivity()) != null) i = n;
        return i == null ? null : i.getComponent().getShortClassName() + i.getBooleanExtra("bye", false);
    }
    @Test @Config(sdk = {28, 34}) public void ignition() {
        Context c = RuntimeEnvironment.getApplication();
        demo(c);
        DriveService.fix = null;
        Robolectric.buildService(DriveService.class, new Intent().putExtra("why", "boot")).create().startCommand(0, 1);
        idle(2000); assertEquals(".GreetingActivityfalse", next(c));
        idle(120_000);
        c.sendBroadcast(new Intent("com.fyt.boot.ACCOFF")); idle(100); assertEquals(".GreetingActivitytrue", next(c));
        idle(5000);
        c.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON)); idle(500); assertNull("short blank screen: no greeting", next(c));
        idle(1000);
        c.sendBroadcast(new Intent("com.fyt.boot.ACCON")); idle(500); assertEquals(".GreetingActivityfalse", next(c));
        c.sendBroadcast(new Intent("android.intent.action.ACC_ON")); idle(500); assertNull("no double greeting", next(c));
    }
    @Test @Config(sdk = 28) public void firstRunOpensSetup() {
        Context c = RuntimeEnvironment.getApplication();
        Robolectric.buildActivity(HomeActivity.class).setup();
        assertEquals(".SettingsActivityfalse", next(c));
        assertEquals("Toyota Corolla", Ui.prefs(c).getString("car", ""));
        Ui.prefs(c).edit().putString("name", "Someone").commit();
        HomeActivity.seed(c);
        assertFalse(Ui.prefs(c).contains("name"));
        assertEquals(1, Ui.prefs(c).getInt("body", 0));
        Ui.prefs(c).edit().putString("car", "Mine").commit();
        HomeActivity.seed(c);
        assertEquals("Mine", Ui.prefs(c).getString("car", ""));
    }
}
