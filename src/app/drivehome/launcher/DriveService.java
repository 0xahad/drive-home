package app.drivehome.launcher;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import java.util.*;

/** Stays running: watches ignition signals, GPS and the OBD adapter, and starts the greeting. */
public class DriveService extends Service implements LocationListener {
    static final Set<String> OFF = new HashSet<>(Arrays.asList("android.intent.action.ACC_OFF", "com.android.action.ACC_OFF",
            "xy.android.acc.off", "autochips.intent.action.QB_POWEROFF", "android.intent.action.QUICKBOOT_POWEROFF",
            "com.fyt.boot.ACCOFF", "com.glsx.boot.ACCOFF", "com.qf.action.ACC_OFF", "com.microntek.acc_off", "com.ts.car.acc_off",
            "android.intent.action.ACTION_SHUTDOWN_IPO", "com.xyauto.acc.off", "com.microntek.boot.ACCOFF"));
    static final Set<String> ON = new HashSet<>(Arrays.asList("android.intent.action.ACC_ON", "com.android.action.ACC_ON",
            "xy.android.acc.on", "autochips.intent.action.QB_POWERON", "com.mediatek.intent.action.QUICKBOOT_POWERON",
            "com.fyt.boot.ACCON", "com.glsx.boot.ACCON", "com.qf.action.ACC_ON",
            "android.intent.action.ACTION_BOOT_IPO", "com.mediatek.intent.action.BOOT_IPO", "android.intent.action.FAST_BOOT_START", "com.xyauto.acc.on"));

    static volatile Location fix;
    static volatile long fixAt;
    static volatile Obd obd;
    static double tripMeters;
    static long tripStart = SystemClock.elapsedRealtime();
    static final List<LocationListener> watchers = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static String obdAddress = "";

    private LocationManager lm;
    private boolean gps;
    private long offAt, greetedAt = -1;
    private Location last;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = String.valueOf(i.getAction());
            if (a.equals(Intent.ACTION_SCREEN_ON)) wake(false, 60_000);
            else if (a.equals(Intent.ACTION_SCREEN_OFF)) sleep(false);
            else if (ON.contains(a)) wake(false, 0);
            else if (OFF.contains(a)) sleep(true);
        }
    };

    /** Many car screens report a newer Android than they run, so look for the feature itself, not the version number. */
    static boolean CHANNELS = has("android.app.NotificationChannel");
    private static boolean has(String cls) { try { Class.forName(cls); return true; } catch (Throwable e) { return false; } }

    static void start(Context c, String why) {
        try {
            Intent i = new Intent(c, DriveService.class).putExtra("why", why);
            if (CHANNELS) c.startForegroundService(i); else c.startService(i);
        } catch (Exception e) { android.util.Log.w("DriveHome", "service", e); }
    }

    /** Speed in km/h from the car when connected, else GPS, else NaN. */
    static float speedKmh() {
        Obd o = obd;
        if (o != null && o.live) { float v = o.get(Obd.SPEED); if (!Float.isNaN(v)) return v; }
        Location f = fix;
        if (f == null || SystemClock.elapsedRealtime() - fixAt > 6000) return Float.NaN;
        float v = f.hasSpeed() ? f.getSpeed() * 3.6f : 0;
        return v < 1.5f ? 0 : v;
    }
    static boolean locationAllowed(Context c) {
        return Build.VERSION.SDK_INT < 23 || c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        IntentFilter f = new IntentFilter();
        for (String s : ON) f.addAction(s);
        for (String s : OFF) f.addAction(s);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(rx, f);
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        foreground();
        startGps();
        startObd();
        String why = i == null ? null : i.getStringExtra("why");
        // The home screen often starts before Android announces that it has booted.
        if ("boot".equals(why) || (why == null && greetedAt < 0 && SystemClock.elapsedRealtime() < 120_000)) wake(true, 0);
        else if ("acc".equals(why)) wake(false, 0);
        return START_STICKY;
    }

    private void foreground() {
        Notification.Builder b;
        if (CHANNELS) {
            NotificationChannel ch = new NotificationChannel("run", "Running", NotificationManager.IMPORTANCE_MIN);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
            b = new Notification.Builder(this, "run");
        } else b = new Notification.Builder(this).setPriority(Notification.PRIORITY_MIN);
        int fl = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        b.setSmallIcon(R.drawable.ic_nav).setContentTitle("Drive Home").setContentText("Ready for the ignition")
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, HomeActivity.class), fl));
        try { startForeground(1, b.build()); } catch (Exception e) { android.util.Log.w("DriveHome", "foreground", e); }
    }

    private void startGps() {
        if (gps || lm == null || !locationAllowed(this)) return;
        try {
            if (lm.getAllProviders().contains(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this, Looper.getMainLooper());
                gps = true;
                if (fix == null) {
                    Location l = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                    if (l != null) { fix = l; fixAt = -10000; }
                }
            }
            if (lm.getAllProviders().contains(LocationManager.NETWORK_PROVIDER) && fix == null) {
                Location l = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                if (l != null) { fix = l; fixAt = -10000; }
            }
        } catch (Exception e) { android.util.Log.w("DriveHome", "gps", e); }
    }

    private void startObd() {
        String a = Ui.prefs(this).getString("obd", "");
        if (a.equals(obdAddress)) return;
        obdAddress = a;
        if (obd != null) obd.close();
        obd = a.isEmpty() ? null : new Obd(a);
    }

    private void sleep(boolean ignition) {
        if (offAt == 0) offAt = SystemClock.elapsedRealtime();
        float v = speedKmh();
        if (ignition && Ui.prefs(this).getBoolean("bye", true) && !(v > 8)) GreetingActivity.show(this, true);
    }

    private void wake(boolean boot, long minOff) {
        long now = SystemClock.elapsedRealtime();
        long off = offAt == 0 ? 0 : now - offAt;
        offAt = 0;
        if (greetedAt >= 0 && now - greetedAt < 60_000) return;
        long gap = Math.max(minOff, Ui.prefs(this).getInt("greet_gap", 0) * 60_000L);
        boolean fresh = greetedAt < 0 && off == 0; // the screen closed the app while the car was off
        if (!boot && !(fresh && minOff == 0) && off < gap) return;
        greetedAt = now;
        tripMeters = 0;
        tripStart = now;
        last = null;
        if (Ui.prefs(this).getBoolean("greet", true)) h.postDelayed(() -> GreetingActivity.show(this, false), boot ? 1500 : 300);
    }

    @Override public void onLocationChanged(Location l) {
        fix = l;
        fixAt = SystemClock.elapsedRealtime();
        if (!l.hasAccuracy() || l.getAccuracy() < 40) {
            if (last != null && l.hasSpeed() && l.getSpeed() > 0.8f) {
                float d = last.distanceTo(l);
                if (d < 3000) tripMeters += d;
            }
            last = l;
        }
        for (LocationListener w : watchers) w.onLocationChanged(l);
    }
    @Override public void onStatusChanged(String p, int s, Bundle b) { }
    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { }

    @Override public void onDestroy() {
        unregisterReceiver(rx);
        if (lm != null) try { lm.removeUpdates(this); } catch (Exception e) { }
        if (obd != null) obd.close();
        obd = null;
        obdAddress = "";
        super.onDestroy();
    }
}
