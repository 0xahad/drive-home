package app.drivehome.launcher;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Live readings and fault codes from the OBD adapter. */
public class EngineActivity extends Activity {
    private static final int[] IDS = {Obd.RPM, Obd.SPEED, Obd.COOLANT, Obd.VOLT, Obd.LOAD, Obd.THROTTLE, Obd.INTAKE, Obd.FUEL, Obd.OIL};
    private static final String[] NAMES = {"Engine rpm", "Speed", "Coolant", "Battery", "Engine load", "Throttle", "Intake air", "Fuel level", "Oil"};
    private static final String[] UNITS = {"rpm", "km/h", "°C", "V", "%", "%", "°C", "%", "°C"};
    private static final float[] MIN = {0, 0, 0, 10, 0, 0, -20, 0, 0}, MAX = {8000, 240, 130, 16, 100, 100, 80, 100, 150};

    private static final class Dial extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int i;
        float v = Float.NaN;
        Dial(Context c, int i) { super(c); this.i = i; }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), u = Ui.unit(getContext()), r = Math.min(w * .42f, h * .40f), cx = w / 2, cy = h * .52f;
            RectF o = new RectF(cx - r, cy - r, cx + r, cy + r);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(4 * u);
            p.setColor(Ui.CARD2); c.drawArc(o, 150, 240, false, p);
            boolean ok = !Float.isNaN(v);
            boolean bad = ok && (i == 2 && v >= 110 || i == 3 && v < 11.8f);
            if (ok) {
                p.setColor(bad ? Ui.BAD : Ui.accent(getContext()));
                float f = Math.max(.004f, Math.min(1, (v - MIN[i]) / (MAX[i] - MIN[i])));
                c.drawArc(o, 150, 240 * f, false, p);
            }
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            p.setColor(ok ? Ui.TEXT : Ui.MUTED); p.setTextSize(36 * u);
            c.drawText(ok ? (i == 3 ? String.format(Locale.US, "%.1f", v) : String.valueOf(Math.round(v))) : "–", cx, cy + 6 * u, p);
            p.setTypeface(Typeface.DEFAULT); p.setColor(Ui.MUTED); p.setTextSize(13 * u);
            c.drawText(UNITS[i], cx, cy + 24 * u, p);
            c.drawText(NAMES[i], cx, h - 9 * u, p);
        }
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Dial[] dials = new Dial[9];
    private TextView status, title, body;
    private boolean clearing;
    private final Runnable tick = this::tick;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = Ui.page(this, "Engine");
        boolean tall = Ui.portrait(this);
        LinearLayout main = Ui.box(this, tall);
        LinearLayout grid = Ui.box(this, true);
        for (int r = 0; r < 3; r++) {
            LinearLayout row = Ui.box(this, false);
            for (int c = 0; c < 3; c++) row.addView(dials[r * 3 + c] = new Dial(this, r * 3 + c), Ui.lp(this, 0, -1, 1, 0, 0, 10, 0));
            grid.addView(row, Ui.lp(this, -1, 0, 1, 0, 0, 0, 10));
        }
        LinearLayout side = Ui.box(this, true);
        side.setBackground(Ui.round(this, Ui.CARD, 20));
        Ui.pad(side, 20, 18, 20, 18);
        status = Ui.text(this, "", 15, Ui.accent(this), true);
        title = Ui.thin(this, "Fault codes", 28, Ui.TEXT);
        body = Ui.text(this, "", 16, Ui.MUTED, false);
        body.setLineSpacing(0, 1.25f);
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        side.addView(status, Ui.lp(this, -1, -2, 0, 0, 0, 0, 16));
        side.addView(title, Ui.lp(this, -1, -2, 0, 0, 0, 0, 10));
        side.addView(sv, Ui.lp(this, -1, 0, 1, 0, 0, 0, 12));
        side.addView(Ui.button(this, "Read codes", true, v -> {
            Obd o = DriveService.obd;
            if (o == null) startActivity(new Intent(this, SettingsActivity.class));
            else if (!o.live) Ui.say(this, o.status);
            else { o.requestCodes(); tick(); }
        }), Ui.lp(this, -1, 60, 0, 0, 0, 0, 10));
        side.addView(Ui.button(this, "Clear codes", false, v -> clear()), Ui.lp(this, -1, 60, 0, 0, 0, 0, 0));
        main.addView(grid, tall ? Ui.lp(this, -1, 0, 1.4f, 0, 0, 0, 0) : Ui.lp(this, 0, -1, 1.9f, 0, 0, 4, 0));
        main.addView(side, tall ? Ui.lp(this, -1, 0, 1, 0, 0, 0, 14) : Ui.lp(this, 0, -1, 1, 0, 0, 0, 10));
        root.addView(main, Ui.lp(this, -1, 0, 1, 0, 0, 0, 0));
    }
    private void clear() {
        Obd o = DriveService.obd;
        if (o == null || !o.live) { Ui.say(this, o == null ? "Set up an OBD adapter first" : o.status); return; }
        float rpm = o.get(Obd.RPM), speed = o.get(Obd.SPEED);
        if (rpm > 0 || speed > 0) { Ui.say(this, "Stop the engine first, and leave the ignition on"); return; }
        new AlertDialog.Builder(this).setTitle("Clear the fault codes?")
                .setMessage("This turns the check engine light off, but doesn't repair anything. The code comes back if the fault is still there. Write the codes down first.")
                .setPositiveButton("Clear codes", (d, w) -> { clearing = true; o.requestClear(); }).setNegativeButton("Keep them", null).show();
    }
    @Override protected void onResume() { super.onResume(); h.removeCallbacks(tick); tick(); }
    @Override protected void onPause() { h.removeCallbacks(tick); super.onPause(); }

    private void tick() {
        h.removeCallbacks(tick);
        Obd o = DriveService.obd;
        for (int i = 0; i < 9; i++) { dials[i].v = o == null ? Float.NaN : o.get(IDS[i]); dials[i].invalidate(); }
        status.setText(o == null ? "No OBD adapter set up" : o.status);
        if (clearing && o != null && o.clearResult != null) { clearing = false; Ui.say(this, o.clearResult); }
        Obd.Codes c = o == null ? null : o.codes;
        if (o == null) { title.setText("Connect your car"); body.setText("Plug an ELM327 adapter (Bluetooth or Wi-Fi) into the car's OBD port, usually under the steering wheel. Then choose it in Settings, under OBD adapter."); }
        else if (o.busyWithCodes()) { title.setText("Reading…"); body.setText(""); }
        else if (c == null) { title.setText("Fault codes"); body.setText("Tap Read codes to ask the engine computer what it has stored."); }
        else if (c.stored.isEmpty() && c.pending.isEmpty()) {
            boolean sure = c.answered && c.complete;
            title.setText(sure ? "No faults found" : "No clear answer");
            body.setText(sure ? "The engine computer reports nothing wrong. Airbags and ABS keep their own codes, which this can't read." : "This doesn't mean there are no faults. Check the ignition is on, then read again.");
        } else {
            title.setText(c.stored.size() + c.pending.size() == 1 ? "1 fault code" : c.stored.size() + c.pending.size() + " fault codes");
            StringBuilder s = new StringBuilder();
            for (String x : c.stored) s.append(x).append("  ").append(Obd.explain(x)).append("\n");
            for (String x : c.pending) s.append(x).append("  ").append(Obd.explain(x)).append(" (seen, not confirmed)\n");
            if (!c.complete) s.append("The answer was incomplete, so there may be more. Read again.\n");
            s.append("\nA code tells you where to look, not which part to buy.");
            body.setText(s);
        }
        h.postDelayed(tick, 250);
    }
}
