package app.drivehome.launcher;

import android.app.Activity;
import android.location.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Large speed display with a standstill-to-100 timer. */
public class SportActivity extends Activity implements LocationListener {
    /** Times a run from timestamped speeds. The target crossing is interpolated between two readings. */
    static final class Run {
        static final int STOP = 0, READY = 1, GO = 2, DONE = 3;
        final float target;
        int state = STOP;
        double start, time;
        private double lastT;
        private float lastV = -1;
        Run(float target) { this.target = target; }
        void feed(double t, float v) {
            if (state == DONE || lastV >= 0 && t <= lastT) return;
            if (state == GO && t - lastT > 3) { state = STOP; lastV = -1; }
            if (state == STOP && v < 1.5f) state = READY;
            else if (state == READY && v >= 1.5f) { state = GO; start = lastT + (t - lastT) * .5; }
            else if (state == GO && v < 1.5f) state = READY;
            if (state == GO && v >= target) {
                double cross = lastV >= target || v == lastV ? t : lastT + (t - lastT) * (target - lastV) / (v - lastV);
                time = Math.max(0, cross - start);
                state = DONE;
            }
            lastT = t; lastV = v;
        }
    }
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private TextView speed, clock, note, best;
    private Run run;
    private boolean saved;
    private float lastObd = -1;

    private boolean mph() { return HomeActivity.mph(this); }
    private void fresh() { run = new Run(mph() ? 96.56f : 100); saved = false; lastObd = -1; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        fresh();
        LinearLayout root = Ui.page(this, "Sport");
        LinearLayout main = Ui.box(this, Ui.portrait(this));
        LinearLayout l = Ui.box(this, true), r = Ui.box(this, true);
        l.setGravity(Gravity.CENTER);
        r.setGravity(Gravity.CENTER);
        speed = Ui.thin(this, "–", 210, Ui.TEXT);
        l.addView(speed, Ui.lp(this, -2, -2, 0, 0, 0, 0, 0));
        l.addView(Ui.line(this, mph() ? "mph" : "km/h", 24, Ui.MUTED, false), Ui.lp(this, -2, -2, 0, 0, 0, 0, 0));
        r.addView(Ui.line(this, mph() ? "0 to 60" : "0 to 100", 20, Ui.accent(this), true), Ui.lp(this, -2, -2, 0, 0, 0, 0, 12));
        clock = Ui.thin(this, "0.0", 84, Ui.TEXT);
        r.addView(clock, Ui.lp(this, -2, -2, 0, 0, 0, 0, 8));
        note = Ui.text(this, "", 17, Ui.MUTED, false);
        note.setGravity(Gravity.CENTER);
        r.addView(note, Ui.lp(this, -1, -2, 0, 20, 0, 20, 14));
        best = Ui.text(this, "", 17, Ui.TEXT, false);
        r.addView(best, Ui.lp(this, -2, -2, 0, 0, 0, 0, 16));
        r.addView(Ui.button(this, "Start again", false, v -> fresh()), Ui.lp(this, -2, 60, 0, 0, 0, 0, 0));
        boolean t = Ui.portrait(this);
        main.addView(l, t ? Ui.lp(this, -1, 0, 1, 0, 0, 0, 12) : Ui.lp(this, 0, -1, 1.3f, 0, 0, 12, 0));
        main.addView(r, t ? Ui.lp(this, -1, 0, 1, 0, 0, 0, 0) : Ui.lp(this, 0, -1, 1, 0, 0, 0, 0));
        root.addView(main, Ui.lp(this, -1, 0, 1, 0, 0, 0, 10));
        TextView w = Ui.text(this, "Use the timer only on a track or closed road.", 14, Ui.MUTED, false);
        w.setGravity(Gravity.CENTER);
        root.addView(w, Ui.lp(this, -1, -2, 0, 0, 0, 0, 12));
    }
    @Override protected void onResume() { super.onResume(); DriveService.watchers.add(this); h.removeCallbacks(tick); tick(); }
    @Override protected void onPause() { DriveService.watchers.remove(this); h.removeCallbacks(tick); super.onPause(); }
    private boolean car() { Obd o = DriveService.obd; return o != null && o.live && !Float.isNaN(o.get(Obd.SPEED)); }

    @Override public void onLocationChanged(Location l) { if (!car() && l.hasSpeed()) run.feed(l.getElapsedRealtimeNanos() / 1e9, l.getSpeed() * 3.6f); }
    @Override public void onStatusChanged(String p, int s, Bundle b) { }
    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { }

    private void tick() {
        double now = SystemClock.elapsedRealtimeNanos() / 1e9;
        float v = DriveService.speedKmh();
        if (car()) run.feed(now, v);
        speed.setText(Float.isNaN(v) ? "–" : String.valueOf(Math.round(mph() ? v / 1.609344f : v)));
        String key = mph() ? "best60mph" : "best100";
        float b = Ui.prefs(this).getFloat(key, 0);
        if (run.state == Run.DONE && !saved) {
            saved = true;
            if (b == 0 || run.time < b) { b = (float) run.time; Ui.prefs(this).edit().putFloat(key, b).apply(); }
        }
        clock.setText(String.format(Locale.US, "%.1f s", run.state == Run.DONE ? run.time : run.state == Run.GO ? Math.max(0, now - run.start) : 0));
        clock.setTextColor(run.state == Run.DONE ? Ui.GOOD : Ui.TEXT);
        note.setText(Float.isNaN(v) ? "Waiting for GPS" : run.state == Run.STOP ? "Stop the car to get ready" : run.state == Run.READY ? "Ready. The timer starts when you move" : run.state == Run.GO ? "Go" : car() ? "Measured from the car's own speed" : "Measured by GPS, which can be off by about half a second");
        best.setText(b == 0 ? "" : String.format(Locale.US, "Best: %.1f s", b));
        h.postDelayed(tick, 80);
    }
}
