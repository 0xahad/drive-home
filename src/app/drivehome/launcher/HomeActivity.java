package app.drivehome.launcher;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.location.Location;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.net.*;
import android.os.*;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.*;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.*;

public class HomeActivity extends Activity {
    static final String[] SLOTS = {"nav", "music", "phone"};
    static final String[] TILES = {"speed", "outside", "trip", "time", "rpm", "coolant", "battery", "fuel", "throttle", "load", "intake", "oil"};
    static final String[] TILE_NAMES = {"Speed", "Outside", "This drive", "Drive time", "Engine rpm", "Coolant", "Battery", "Fuel", "Throttle", "Engine load", "Intake air", "Oil"};
    private static final String[] TILE_DEFAULT = {"speed", "outside", "trip", "time"};

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private TextView clock, date, net, carName, song, artist, mapNote;
    private final TextView[] tileValue = new TextView[4], tileName = new TextView[4];
    private ImageView art, playIcon;
    private CarView car;
    private MapView map;
    private VolumeBar volume;
    private int rev = -1;
    private String shownSong = "";
    static float outside = Float.NaN;
    private static long weatherAt = -1;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        seed(this);
        build();
        DriveService.start(this, null);
        if (!Ui.prefs(this).getBoolean("setup", false)) startActivity(new Intent(this, SettingsActivity.class));
    }
    /** Fills in the owner's car once. Anything already entered in Settings is kept. */
    static void seed(Context c) {
        SharedPreferences p = Ui.prefs(c);
        SharedPreferences.Editor e = p.edit();
        e.remove("name"); // saved by early versions, no longer used
        if (!p.contains("car")) e.putString("car", "Toyota Corolla");
        if (!p.contains("variant")) e.putString("variant", "GLi 1.6 · 2014");
        if (!p.contains("body")) e.putInt("body", 1);
        e.apply();
    }
    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); build(); }
    @Override protected void onResume() {
        super.onResume();
        Ui.immersive(this);
        if (rev != Ui.prefs(this).getInt("rev", 0)) build();
        DriveService.start(this, null);
        h.removeCallbacks(tick);
        tick();
    }
    @Override protected void onPause() { h.removeCallbacks(tick); super.onPause(); }
    @Override public void onBackPressed() { }
    @Override public void onWindowFocusChanged(boolean f) { if (f) Ui.immersive(this); }

    private View hair() {
        View v = new View(this);
        v.setBackgroundColor(0xFF20262E);
        return v;
    }

    /** One readout in the strip across the top. */
    private LinearLayout readout(int i, float size) {
        LinearLayout t = Ui.box(this, true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setBackground(Ui.press(this, 0, 8));
        t.setFocusable(true);
        Ui.pad(t, 22, 0, 8, 0);
        tileValue[i] = Ui.thin(this, "–", size, Ui.TEXT);
        tileName[i] = Ui.line(this, "", 13, Ui.MUTED, false);
        if (i == 0) {
            LinearLayout r = Ui.box(this, false);
            r.setGravity(Gravity.BOTTOM);
            r.addView(tileValue[0], Ui.lp(this, -2, -2, 0, 0, 0, 8, 0));
            r.addView(tileName[0], Ui.lp(this, -2, -2, 0, 0, 0, 0, 13));
            t.addView(r, Ui.lp(this, -1, -2, 0, 0, 0, 0, 0));
        } else {
            t.addView(tileName[i], Ui.lp(this, -1, -2, 0, 0, 0, 0, 7));
            t.addView(tileValue[i], Ui.lp(this, -1, -2, 0, 0, 0, 0, 0));
        }
        t.setOnClickListener(v -> {
            String k = tileKey(i);
            if (k.equals("speed")) startActivity(new Intent(this, SportActivity.class));
            else if (Arrays.asList(TILES).indexOf(k) >= 4) startActivity(new Intent(this, EngineActivity.class));
            else chooseTile(i);
        });
        t.setOnLongClickListener(v -> { chooseTile(i); return true; });
        return t;
    }

    private void build() {
        rev = Ui.prefs(this).getInt("rev", 0);
        shownSong = "";
        boolean tall = Ui.portrait(this);
        int accent = Ui.accent(this);
        LinearLayout root = Ui.box(this, true);
        root.setBackgroundColor(0xFF000000);

        // strip across the full width
        LinearLayout time = Ui.box(this, true);
        time.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        Ui.pad(time, 0, 0, 26, 0);
        clock = Ui.thin(this, "", 46, Ui.TEXT);
        clock.setGravity(Gravity.END);
        LinearLayout under = Ui.box(this, false);
        under.setGravity(Gravity.END);
        date = Ui.line(this, "", 13, Ui.MUTED, false);
        net = Ui.line(this, "", 13, accent, false);
        under.addView(date, Ui.lp(this, -2, -2, 0, 0, 0, 10, 0));
        under.addView(net, Ui.lp(this, -2, -2, 0, 0, 0, 0, 0));
        time.addView(clock, Ui.lp(this, -1, -2, 0, 0, 0, 0, 3));
        time.addView(under, Ui.lp(this, -1, -2, 0, 0, 0, 0, 0));

        LinearLayout strip = Ui.box(this, false);
        LinearLayout second = tall ? Ui.box(this, false) : strip;
        strip.addView(readout(0, 76), Ui.lp(this, 0, -1, tall ? 1 : 1.25f, 8, 0, 0, 0));
        for (int i = 1; i < 4; i++) {
            if (!tall || i > 1) second.addView(hair(), Ui.lp(this, 1, -1, 0, 0, 28, 0, 28));
            second.addView(readout(i, 32), Ui.lp(this, 0, -1, 1, 0, 0, 0, 0));
        }
        if (!tall) strip.addView(hair(), Ui.lp(this, 1, -1, 0, 0, 28, 0, 28));
        strip.addView(time, Ui.lp(this, 0, -1, tall ? 1 : 1.55f, 0, 0, 0, 0));
        root.addView(strip, Ui.lp(this, -1, 112, 0, 0, 0, 0, 0));
        if (tall) root.addView(second, Ui.lp(this, -1, 88, 0, 0, 0, 0, 0));
        root.addView(Ui.glow(this, accent, false, true), Ui.lp(this, -1, 2, 0, 0, 0, 0, 0));

        // map
        Panel mapCard = new Panel(this, tall ? 0 : 70);
        map = new MapView(this);
        mapCard.addView(map, new FrameLayout.LayoutParams(-1, -1));
        mapNote = Ui.text(this, "", 16, Ui.MUTED, false);
        mapNote.setGravity(Gravity.CENTER);
        Ui.pad(mapNote, 24, 0, tall ? 24 : 84, 0);
        mapCard.addView(mapNote, new FrameLayout.LayoutParams(-1, -1));
        mapCard.setFocusable(true);
        mapCard.setOnClickListener(v -> {
            if (!DriveService.locationAllowed(this) && Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION}, 1);
            else dock(0);
        });
        mapCard.setOnLongClickListener(v -> { pick("nav"); return true; });

        // car
        LinearLayout stage = Ui.box(this, true);
        stage.setClipChildren(false);
        carName = Ui.thin(this, Ui.prefs(this).getString("car", ""), 30, Ui.TEXT);
        carName.setGravity(Gravity.CENTER);
        TextView variant = Ui.line(this, Ui.prefs(this).getString("variant", ""), 15, Ui.MUTED, false);
        variant.setGravity(Gravity.CENTER);
        car = new CarView(this);
        car.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        stage.addView(carName, Ui.lp(this, -1, -2, 0, 0, tall ? 14 : 22, 0, 6));
        stage.addView(variant, Ui.lp(this, -1, -2, 0, 0, 0, 0, 0));
        stage.addView(car, Ui.lp(this, -1, 0, 1, tall ? 60 : -30, 0, tall ? 60 : -30, 6));

        // music
        Panel play = new Panel(this, tall ? 0 : -70);
        play.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TR_BL, new int[]{0xFF141A22, 0xFF050709}));
        LinearLayout col = Ui.box(this, !tall);
        col.setGravity(tall ? Gravity.CENTER_VERTICAL : Gravity.CENTER);
        Ui.pad(col, tall ? 24 : 78, 14, 20, 14);
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        col.addView(art, tall ? Ui.lp(this, 104, 104, 0, 0, 0, 20, 0) : Ui.lp(this, 112, 112, 0, 0, 0, 0, 12));
        LinearLayout words = Ui.box(this, true);
        song = Ui.line(this, "", 20, Ui.TEXT, false);
        artist = Ui.line(this, "", 14, Ui.MUTED, false);
        if (!tall) { song.setGravity(Gravity.CENTER); artist.setGravity(Gravity.CENTER); }
        words.addView(song, Ui.lp(this, -1, -2, 0, 0, 0, 0, 6));
        words.addView(artist, Ui.lp(this, -1, -2, 0, 0, 0, 0, 0));
        col.addView(words, tall ? Ui.lp(this, 0, -2, 1, 0, 0, 0, 0) : Ui.lp(this, -1, -2, 0, 0, 0, 0, 12));
        play.setOnClickListener(v -> {
            if (!SongListener.allowed(this)) SettingsActivity.songAccess(this);
            else {
                MediaController m = SongListener.current(this);
                if (m == null || !launch(m.getPackageName())) dock(1);
            }
        });
        LinearLayout keys = Ui.box(this, false);
        keys.setGravity(Gravity.CENTER);
        int[] ki = {R.drawable.ic_prev, R.drawable.ic_play, R.drawable.ic_next};
        int[] kc = {KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT};
        String[] kd = {"Previous", "Play or pause", "Next"};
        for (int i = 0; i < 3; i++) {
            final int code = kc[i];
            ImageView k = Ui.icon(this, ki[i], Ui.TEXT, i == 1 ? 6 : 14);
            k.setBackground(Ui.press(this, 0, 30));
            k.setContentDescription(kd[i]);
            k.setFocusable(true);
            k.setOnClickListener(v -> media(code));
            if (i == 1) playIcon = k;
            keys.addView(k, Ui.lp(this, 60, 60, 0, 4, 0, 4, 0));
        }
        col.addView(keys, Ui.lp(this, -2, -2, 0, 0, 0, 0, 0));
        volume = new VolumeBar(this);
        if (tall) {
            LinearLayout two = Ui.box(this, true);
            two.addView(col, Ui.lp(this, -1, 0, 1, 0, 0, 0, 0));
            two.addView(volume, Ui.lp(this, -1, 52, 0, 16, 0, 16, 8));
            play.addView(two, new FrameLayout.LayoutParams(-1, -1));
        } else {
            col.addView(volume, Ui.lp(this, -1, 52, 0, 0, 6, 0, 0));
            play.addView(col, new FrameLayout.LayoutParams(-1, -1));
        }

        if (tall) {
            root.addView(stage, Ui.lp(this, -1, 0, 1.1f, 0, 0, 0, 0));
            root.addView(mapCard, Ui.lp(this, -1, 0, 1, 0, 0, 0, 0));
            root.addView(play, Ui.lp(this, -1, 190, 0, 0, 0, 0, 0));
        } else {
            LinearLayout mid = Ui.box(this, false);
            mid.setClipChildren(false);
            mid.addView(mapCard, Ui.lp(this, 0, -1, 1.05f, 0, 0, 0, 0));
            mid.addView(stage, Ui.lp(this, 0, -1, 1.25f, 0, 0, 0, 0));
            mid.addView(play, Ui.lp(this, 0, -1, .95f, 0, 0, 0, 0));
            stage.setTranslationZ(1);
            root.addView(mid, Ui.lp(this, -1, 0, 1, 0, 0, 0, 0));
        }

        // dock
        root.addView(hair(), Ui.lp(this, -1, 1, 0, 0, 0, 0, 0));
        LinearLayout dock = Ui.box(this, false);
        int[] ic = {R.drawable.ic_nav, R.drawable.ic_music, R.drawable.ic_phone, R.drawable.ic_apps, R.drawable.ic_engine, R.drawable.ic_settings};
        String[] nm = {"Maps", "Music", "Phone", "Apps", "Engine", "Settings"};
        for (int i = 0; i < 6; i++) {
            final int n = i;
            LinearLayout b = Ui.box(this, true);
            b.setGravity(Gravity.CENTER);
            b.setBackground(Ui.press(this, 0, 8));
            b.setFocusable(true);
            b.setContentDescription(nm[i]);
            b.addView(Ui.icon(this, ic[i], 0xFFDDE2E8, 0), Ui.lp(this, 30, 30, 0, 0, 0, 0, 6));
            b.addView(Ui.line(this, nm[i], 13, Ui.MUTED, false), Ui.lp(this, -2, -2, 0, 0, 0, 0, 0));
            b.setOnClickListener(v -> dock(n));
            if (i < 3) b.setOnLongClickListener(v -> { pick(SLOTS[n]); return true; });
            dock.addView(b, Ui.lp(this, 0, -1, 1, 0, 0, 0, 0));
        }
        root.addView(dock, Ui.lp(this, -1, 82, 0, 0, 0, 0, 0));
        setContentView(root);
        refresh();
    }

    private String tileKey(int i) { return Ui.prefs(this).getString("tile" + i, TILE_DEFAULT[i]); }
    private void chooseTile(int i) {
        new AlertDialog.Builder(this).setTitle("Show on this tile (engine readings need an OBD adapter)")
                .setItems(TILE_NAMES, (d, w) -> { Ui.prefs(this).edit().putString("tile" + i, TILES[w]).apply(); refresh(); }).show();
    }

    static boolean mph(Context c) { return Ui.prefs(c).getBoolean("mph", false); }
    static String distance(Context c, double m) {
        double v = mph(c) ? m / 1609.344 : m / 1000;
        return String.format(Locale.US, v < 100 ? "%.1f %s" : "%.0f %s", v, mph(c) ? "mi" : "km");
    }
    private String value(String k) {
        float v;
        Obd o = DriveService.obd;
        switch (k) {
            case "speed":
                v = DriveService.speedKmh();
                return Float.isNaN(v) ? "–" : String.valueOf(Math.round(mph(this) ? v / 1.609344f : v));
            case "outside": return Float.isNaN(outside) ? "–" : Math.round(outside) + "°C";
            case "trip": return distance(this, DriveService.tripMeters);
            case "time": {
                long m = Math.max(0, SystemClock.elapsedRealtime() - DriveService.tripStart) / 60000;
                return m < 60 ? m + " min" : m / 60 + " h " + m % 60;
            }
        }
        int pid;
        String unit = "";
        switch (k) {
            case "rpm": pid = Obd.RPM; break;
            case "coolant": pid = Obd.COOLANT; unit = "°C"; break;
            case "battery": pid = Obd.VOLT; unit = " V"; break;
            case "fuel": pid = Obd.FUEL; unit = "%"; break;
            case "throttle": pid = Obd.THROTTLE; unit = "%"; break;
            case "load": pid = Obd.LOAD; unit = "%"; break;
            case "intake": pid = Obd.INTAKE; unit = "°C"; break;
            default: pid = Obd.OIL; unit = "°C";
        }
        v = o == null ? Float.NaN : o.get(pid);
        return Float.isNaN(v) ? "–" : (pid == Obd.VOLT ? String.format(Locale.US, "%.1f", v) : String.valueOf(Math.round(v))) + unit;
    }

    private void tick() {
        refresh();
        h.postDelayed(tick, 1000 - System.currentTimeMillis() % 1000);
    }

    private void refresh() {
        Date now = new Date();
        clock.setText(DateFormat.getTimeFormat(this).format(now));
        date.setText(DateFormat.format("EEE d MMMM", now));
        for (int i = 0; i < 4; i++) {
            String k = tileKey(i);
            int n = Math.max(0, Arrays.asList(TILES).indexOf(k));
            tileValue[i].setText(value(k));
            tileName[i].setText(n == 0 ? (mph(this) ? "mph" : "km/h") : TILE_NAMES[n]);
        }
        NetworkInfo ni = null;
        try { ni = ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).getActiveNetworkInfo(); } catch (Exception e) { }
        boolean online = ni != null && ni.isConnected();
        net.setText(online ? (ni.getType() == ConnectivityManager.TYPE_WIFI ? "Wi-Fi" : "Online") : "Offline");
        Location f = DriveService.fix;
        mapNote.setText(f != null ? (map.hasTiles() ? "" : !online ? "No internet for the map. Use Wi-Fi or your phone's hotspot\n\n\n\n" : MapView.problem != null ? MapView.problem + "\n\n\n\n" : "") : !DriveService.locationAllowed(this) ? "Tap to allow location for the map and speed" : "Waiting for GPS.\nTap to open your maps app");
        map.invalidate();
        volume.sync();
        if (online && f != null) weather(f);
        music();
    }

    private void music() {
        MediaController m = SongListener.current(this);
        MediaMetadata d = m == null ? null : m.getMetadata();
        String t = d == null ? null : d.getString(MediaMetadata.METADATA_KEY_TITLE), a = d == null ? null : d.getString(MediaMetadata.METADATA_KEY_ARTIST);
        boolean on = m != null ? SongListener.playing(m) : ((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).isMusicActive();
        String key = t + "|" + a + "|" + on + "|" + (m == null) + SongListener.allowed(this);
        Bitmap b = d == null ? null : d.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null && d != null) b = d.getBitmap(MediaMetadata.METADATA_KEY_ART);
        key += b != null;
        if (key.equals(shownSong)) return;
        shownSong = key;
        song.setText(!TextUtils.isEmpty(t) ? t : on ? "Music is playing" : "Nothing playing");
        artist.setText(!TextUtils.isEmpty(a) ? a : !SongListener.allowed(this) ? "Tap to show song names" : "Tap to open your music");
        playIcon.setImageResource(on ? R.drawable.ic_pause : R.drawable.ic_play);
        int p = Ui.px(this, b == null ? 26 : 0);
        art.setPadding(p, p, p, p);
        if (b != null) { art.clearColorFilter(); art.setImageBitmap(b); }
        else { art.setImageResource(R.drawable.ic_music); art.setColorFilter(Ui.accent(this)); }
    }

    private void media(int code) {
        MediaController m = SongListener.current(this);
        if (m == null) SongListener.key(this, code);
        else {
            MediaController.TransportControls c = m.getTransportControls();
            if (code == KeyEvent.KEYCODE_MEDIA_NEXT) c.skipToNext();
            else if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) c.skipToPrevious();
            else if (SongListener.playing(m)) c.pause(); else c.play();
        }
        h.postDelayed(this::music, 300);
    }

    private void weather(Location f) {
        long now = SystemClock.elapsedRealtime();
        if (weatherAt >= 0 && now - weatherAt < (Float.isNaN(outside) ? 60_000 : 900_000)) return;
        weatherAt = now;
        // Two decimals is about a kilometre: enough for weather without sending the exact position.
        final String u = String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m", f.getLatitude(), f.getLongitude());
        new Thread(() -> {
            try { outside = (float) new org.json.JSONObject(new String(Net.get(getApplicationContext(), u), "UTF-8")).getJSONObject("current").getDouble("temperature_2m"); }
            catch (Exception e) { android.util.Log.w("DriveHome", "weather " + e); }
        }, "weather").start();
    }

    private void pick(String slot) { startActivity(new Intent(this, AppsActivity.class).putExtra("slot", slot)); }
    private boolean launch(String pkg) {
        Intent i = pkg == null || pkg.isEmpty() ? null : getPackageManager().getLaunchIntentForPackage(pkg);
        return i != null && Ui.open(this, i);
    }
    private void dock(int n) {
        if (n == 3) startActivity(new Intent(this, AppsActivity.class));
        else if (n == 4) startActivity(new Intent(this, EngineActivity.class));
        else if (n == 5) startActivity(new Intent(this, SettingsActivity.class));
        else {
            if (launch(Ui.prefs(this).getString("app_" + SLOTS[n], ""))) return;
            if (n == 0) for (String p : new String[]{"com.google.android.apps.maps", "com.waze", "com.google.android.apps.mapslite"}) if (launch(p)) return;
            if (n == 1 && Ui.open(this, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))) return;
            Ui.say(this, "Choose the app this button should open");
            pick(SLOTS[n]);
        }
    }
}
