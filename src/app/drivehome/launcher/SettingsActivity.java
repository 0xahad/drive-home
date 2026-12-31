package app.drivehome.launcher;

import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class SettingsActivity extends Activity {
    private LinearLayout list;
    private ScrollView scroll;
    private SharedPreferences p;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Ui.prefs(this);
        boolean first = !p.getBoolean("setup", false);
        LinearLayout root = Ui.page(this, first ? "Set up Drive Home" : "Settings");
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        list = Ui.box(this, true);
        scroll.addView(list);
        root.addView(scroll, Ui.lp(this, -1, 0, 1, 0, 0, 0, 0));
        if (first) root.addView(Ui.button(this, "Finish", true, v -> finish()), Ui.lp(this, -1, 62, 0, 0, 10, 0, 14));
        p.edit().putBoolean("setup", true).apply();
    }
    @Override protected void onResume() { super.onResume(); show(); }

    private void head(String s) { list.addView(Ui.text(this, s, 15, Ui.accent(this), true), Ui.lp(this, -1, -2, 0, 6, 16, 0, 8)); }
    private void row(String title, String value, int color, Runnable go) {
        LinearLayout r = Ui.box(this, false);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(Ui.press(this, 0, 16));
        r.setFocusable(true);
        Ui.pad(r, 20, 12, 20, 12);
        r.setMinimumHeight(Ui.px(this, 64));
        r.addView(Ui.text(this, title, 19, Ui.TEXT, false), Ui.lp(this, 0, -2, 1.2f, 0, 0, 14, 0));
        TextView v = Ui.text(this, value, 17, color, false);
        v.setGravity(Gravity.END);
        r.addView(v, Ui.lp(this, 0, -2, 1, 0, 0, 0, 0));
        r.setOnClickListener(x -> go.run());
        list.addView(r, Ui.lp(this, -1, -2, 0, 0, 0, 0, 0));
        View hair = new View(this);
        hair.setBackgroundColor(0xFF1A2028);
        list.addView(hair, Ui.lp(this, -1, 1, 0, 20, 0, 20, 0));
    }
    private void changed() { p.edit().putInt("rev", p.getInt("rev", 0) + 1).apply(); show(); }
    private void ask(String title, String key, String hint, int max) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint(hint);
        e.setText(p.getString(key, ""));
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)});
        e.setInputType(InputType.TYPE_CLASS_TEXT | (key.equals("plate") ? InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS : InputType.TYPE_TEXT_FLAG_CAP_WORDS));
        new AlertDialog.Builder(this).setTitle(title).setView(e)
                .setPositiveButton("Save", (d, w) -> { p.edit().putString(key, e.getText().toString().trim()).apply(); changed(); })
                .setNegativeButton("Cancel", null).show();
    }
    private void choose(String title, String[] items, int now, java.util.List<Integer> values, String key) {
        new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(items, now, (d, w) -> {
            p.edit().putInt(key, values == null ? w : values.get(w)).apply();
            d.dismiss();
            changed();
        }).show();
    }
    private void toggle(String title, String key, boolean def, String on, String off) {
        boolean v = p.getBoolean(key, def);
        row(title, v ? on : off, Ui.MUTED, () -> { p.edit().putBoolean(key, !v).apply(); changed(); });
    }
    private static String or(String s, String d) { return s.trim().isEmpty() ? d : s; }

    private boolean isHome() {
        ResolveInfo r = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }
    private boolean overlay() { return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this); }
    static void songAccess(Context c) {
        if (!Ui.open(c, new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")))
            Ui.say(c, "This screen has no page for song access. Music buttons still work, without song names");
    }

    private void show() {
        int y = scroll.getScrollY();
        list.removeAllViews();
        head("Allow these first");
        perm("Use as the home screen", isHome(), () -> {
            if (!Ui.open(this, new Intent(Settings.ACTION_HOME_SETTINGS)))
                Ui.open(this, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
        });
        perm("Location, for speed, map and temperature", DriveService.locationAllowed(this), () -> {
            if (Build.VERSION.SDK_INT < 23) return;
            if (p.getBoolean("asked_loc", false) && !shouldShowRequestPermissionRationale(android.Manifest.permission.ACCESS_FINE_LOCATION))
                Ui.open(this, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            else { p.edit().putBoolean("asked_loc", true).apply(); requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION}, 1); }
        });
        perm("Song names on the music card", SongListener.allowed(this), () -> songAccess(this));
        perm("Show the greeting over other apps", overlay(), () -> {
            if (Build.VERSION.SDK_INT >= 23 && !Ui.open(this, new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))))
                Ui.say(this, "This screen has no page for it. The greeting still shows on the home screen");
        });

        head("Your car");
        row("Car name", or(p.getString("car", ""), "Not set"), Ui.MUTED, () -> ask("Car name", "car", "For example Corolla 2017", 30));
        row("Variant", or(p.getString("variant", ""), "Not set"), Ui.MUTED, () -> ask("Variant", "variant", "For example GLi 1.6 · 2014", 30));
        String[] pic = {"Your Corolla", "Another photo", "Drawing"};
        int now = p.getInt("pic", 0);
        row("Car picture", pic[now], Ui.MUTED, () -> new AlertDialog.Builder(this).setTitle("Car picture").setSingleChoiceItems(pic, now, (d, w) -> {
            d.dismiss();
            if (w != 1) { p.edit().putInt("pic", w).apply(); changed(); return; }
            try { startActivityForResult(Intent.createChooser(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), "Choose a photo"), 7); }
            catch (Exception e) { Ui.say(this, "This screen has no app for choosing photos"); }
        }).show());
        if (now == 2) {
            row("Number plate", or(p.getString("plate", ""), "Blank"), Ui.MUTED, () -> ask("Number plate", "plate", "Shown on the drawing", 12));
            row("Body shape", CarView.BODY[p.getInt("body", 0)], Ui.MUTED, () -> choose("Body shape", CarView.BODY, p.getInt("body", 0), null, "body"));
            row("Colour", CarView.PAINT_NAMES[p.getInt("paint", 1)], Ui.MUTED, () -> choose("Colour", CarView.PAINT_NAMES, p.getInt("paint", 1), null, "paint"));
        }

        head("Start and stop");
        toggle("Greeting when the car starts", "greet", true, "On", "Off");
        toggle("Goodbye when the car stops", "bye", true, "On", "Off");
        String[] snd = {"Voice and chime", "Chime only", "Silent"};
        row("Greeting sound", snd[p.getInt("sound", 0)], Ui.MUTED, () -> choose("Greeting sound", snd, p.getInt("sound", 0), null, "sound"));
        int say = Math.max(0, Math.min(GreetingActivity.HELLO.length - 1, p.getInt("hello_line", GreetingActivity.DEFAULT)));
        row("What it says", GreetingActivity.HELLO[say], Ui.MUTED, () -> new AlertDialog.Builder(this).setTitle("What it says when you start the car").setSingleChoiceItems(GreetingActivity.HELLO, say, (d, w) -> {
            d.dismiss();
            if (w != GreetingActivity.OWN) { p.edit().putInt("hello_line", w).apply(); changed(); return; }
            try { startActivityForResult(Intent.createChooser(new Intent(Intent.ACTION_GET_CONTENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE), "Choose a sound file"), 8); }
            catch (Exception e) { Ui.say(this, "This screen has no app for choosing files"); }
        }).show());
        toggle("Also say the temperature, and if fuel is low", "hello_more", false, "On", "Off");
        List<Integer> gap = Arrays.asList(0, 5, 30, 60, 180);
        String[] gapN = {"Every start", "After 5 min off", "After 30 min off", "After 1 hour off", "After 3 hours off"};
        int gi = Math.max(0, gap.indexOf(p.getInt("greet_gap", 0)));
        row("Greet me", gapN[gi], Ui.MUTED, () -> choose("Greet me", gapN, gi, gap, "greet_gap"));
        row("Try the greeting", "Play", Ui.accent(this), () -> GreetingActivity.show(this, false));

        head("Screen");
        row("Colour theme", Ui.THEME_NAMES[p.getInt("theme", 0)], Ui.accent(this), () -> choose("Colour theme", Ui.THEME_NAMES, p.getInt("theme", 0), null, "theme"));
        toggle("Speed and distance", "mph", false, "mph and miles", "km/h and km");

        head("Engine data");
        String o = p.getString("obd", "");
        row("OBD adapter", o.isEmpty() ? "Not set up" : or(p.getString("obd_name", ""), o), Ui.MUTED, this::adapter);

        head("About");
        String ver = "";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { }
        row("Drive Home " + ver, Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE, Ui.MUTED, () ->
                Ui.open(this, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        row("Android settings", "Open", Ui.accent(this), () -> Ui.open(this, new Intent(Settings.ACTION_SETTINGS)));
        list.addView(new View(this), Ui.lp(this, -1, 16, 0, 0, 0, 0, 0));
        scroll.post(() -> scroll.scrollTo(0, y));
    }
    private void perm(String t, boolean ok, Runnable go) { row(t, ok ? "Done ✓" : "Tap to allow", ok ? Ui.GOOD : Ui.WARN, go); }

    private void adapter() {
        final List<String> names = new ArrayList<>(), addr = new ArrayList<>();
        try {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a != null) for (BluetoothDevice d : a.getBondedDevices()) {
                addr.add(d.getAddress());
                names.add((d.getName() == null ? d.getAddress() : d.getName()) + " (Bluetooth)");
            }
        } catch (SecurityException e) {
            if (Build.VERSION.SDK_INT >= 31) requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 2);
        }
        names.add("Wi-Fi adapter"); addr.add("wifi");
        names.add("Pair a Bluetooth adapter"); addr.add("pair");
        names.add("None"); addr.add("");
        new AlertDialog.Builder(this).setTitle("OBD adapter").setItems(names.toArray(new String[0]), (d, w) -> {
            String a = addr.get(w);
            if (a.equals("pair")) { Ui.say(this, "Pair it here (the PIN is usually 1234), then come back and choose it"); Ui.open(this, new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); }
            else if (a.equals("wifi")) wifi();
            else setObd(a, a.isEmpty() ? "" : names.get(w));
        }).show();
    }
    private void setObd(String a, String name) {
        p.edit().putString("obd", a).putString("obd_name", name).apply();
        DriveService.start(this, null);
        changed();
    }
    private void wifi() {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText("192.168.0.10:35000");
        new AlertDialog.Builder(this).setTitle("Join the adapter's Wi-Fi first. Most use this address")
                .setView(e).setPositiveButton("Connect", (d, w) -> {
                    String s = e.getText().toString().trim();
                    if (s.matches("[A-Za-z0-9.\\-]+:\\d{1,5}")) setObd("tcp:" + s, "Wi-Fi " + s); else Ui.say(this, "Use the form 192.168.0.10:35000");
                }).setNegativeButton("Cancel", null).show();
    }

    @Override public void onRequestPermissionsResult(int c, String[] s, int[] r) { DriveService.start(this, null); show(); }
    @Override protected void onActivityResult(int c, int r, Intent d) {
        if (c != 7 && c != 8 || r != RESULT_OK || d == null || d.getData() == null) return;
        File tmp = new File(getFilesDir(), "car.tmp");
        try (InputStream in = getContentResolver().openInputStream(d.getData()); FileOutputStream o = new FileOutputStream(tmp)) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        } catch (Exception e) { Ui.say(this, c == 7 ? "Couldn't read that photo" : "Couldn't read that sound"); return; }
        if (c == 8) {
            android.media.MediaPlayer m = new android.media.MediaPlayer();
            try { m.setDataSource(tmp.getPath()); m.prepare(); }
            catch (Exception e) { Ui.say(this, "This screen can't play that file. Try an MP3"); return; }
            finally { m.release(); }
            if (!tmp.renameTo(GreetingActivity.ownSound(this))) { Ui.say(this, "Couldn't save that sound"); return; }
            p.edit().putInt("hello_line", GreetingActivity.OWN).apply();
            changed();
            return;
        }
        android.graphics.BitmapFactory.Options q = new android.graphics.BitmapFactory.Options();
        q.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(tmp.getPath(), q);
        if (q.outWidth <= 0 || !tmp.renameTo(CarView.photoFile(this))) { Ui.say(this, "That file isn't a photo this screen can show"); return; }
        p.edit().putInt("pic", 1).apply();
        changed();
    }
}
