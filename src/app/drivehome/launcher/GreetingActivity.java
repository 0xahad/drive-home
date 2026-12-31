package app.drivehome.launcher;

import android.app.Activity;
import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Full-screen hello when the car starts and goodbye when it stops. The voice is recorded in the app. Tap to skip. */
public class GreetingActivity extends Activity {
    static final String[] HELLO = {"Welcome back, boss", "Welcome back, sir. Your Corolla is ready", "Good morning, afternoon or evening, boss", "Welcome, Mr Bond (your clip)", "My own sound file"};
    static final int DEFAULT = 3, OWN = 4;
    static java.io.File ownSound(Context c) { return new java.io.File(c.getFilesDir(), "hello.snd"); }
    private final Handler h = new Handler(Looper.getMainLooper());
    private CarView car;
    private TextView big, small;
    private View line;
    private long t0;
    private boolean bye;
    private MediaPlayer voice;
    private AudioTrack track;
    private AudioManager audio;
    private final Runnable frame = this::step;
    /** Voice files still to play, first one next. */
    final ArrayDeque<String> queue = new ArrayDeque<>();

    static void show(Context c, boolean bye) {
        Ui.open(c, new Intent(c, GreetingActivity.class).putExtra("bye", bye).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        LinearLayout root = Ui.box(this, true);
        root.setBackgroundColor(0xFF000000);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setOnClickListener(v -> finish());
        car = new CarView(this);
        car.setLayerType(View.LAYER_TYPE_HARDWARE, null); // fading and sliding then cost nothing on slow screens
        root.addView(car, Ui.lp(this, -1, 0, 1, 40, 24, 40, 0));
        line = Ui.glow(this, Ui.accent(this), false, true);
        root.addView(line, Ui.lp(this, -1, 2, 0, 40, 0, 40, 0));
        big = Ui.thin(this, "", 54, Ui.TEXT);
        big.setGravity(Gravity.CENTER);
        small = Ui.line(this, "", 19, Ui.MUTED, false);
        small.setGravity(Gravity.CENTER);
        root.addView(big, Ui.lp(this, -1, -2, 0, 30, 26, 30, 0));
        root.addView(small, Ui.lp(this, -1, -2, 0, 30, 12, 30, 44));
        setContentView(root);
        Ui.immersive(this);
        begin(getIntent());
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); begin(i); }

    static String greeting(int hour) { return hour >= 4 && hour < 12 ? "Good morning" : hour >= 12 && hour < 17 ? "Good afternoon" : "Good evening"; }

    /** The recorded lines to play for a hello. */
    static List<String> lines(int choice, int hour, boolean more, float outside, float fuel) {
        List<String> l = new ArrayList<>();
        l.add(choice == 3 ? "bond" : choice == OWN ? "own" : choice == 1 ? "hello_1" : choice == 2 ? "hello_" + greeting(hour).substring(5) : "hello_0");
        if (more && !Float.isNaN(outside) && Math.round(outside) >= -10 && Math.round(outside) <= 55) l.add("temp_" + Math.round(outside));
        if (more && fuel < 12) l.add("fuel_low");
        return l;
    }

    private void begin(Intent i) {
        bye = i.getBooleanExtra("bye", false);
        SharedPreferences p = Ui.prefs(this);
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY), choice = p.getInt("hello_line", DEFAULT);
        if (choice == OWN && !ownSound(this).exists()) choice = DEFAULT;
        queue.clear();
        if (bye) {
            big.setText("Goodbye, boss");
            small.setText(String.format(Locale.US, "This drive  %s  ·  %d min", HomeActivity.distance(this, DriveService.tripMeters), Math.max(0, SystemClock.elapsedRealtime() - DriveService.tripStart) / 60000));
            queue.add("bye_0");
        } else {
            big.setText(choice == 3 ? "Welcome, Mr Bond" : choice == 2 ? greeting(hour) + ", boss" : choice == 1 ? "Welcome back, sir" : "Welcome back, boss");
            small.setText(p.getString("car", "") + "  " + p.getString("variant", ""));
            Obd o = DriveService.obd;
            queue.addAll(lines(choice, hour, p.getBoolean("hello_more", false), HomeActivity.outside, o == null ? Float.NaN : o.get(Obd.FUEL)));
        }
        t0 = SystemClock.uptimeMillis();
        h.removeCallbacksAndMessages(null);
        stopSound();
        int mode = p.getInt("sound", 0); // 0 voice and chime, 1 chime, 2 silent
        if (mode < 2) { duck(); chime(); }
        if (mode == 0) h.postDelayed(this::next, 1300); else queue.clear();
        step();
    }

    private void next() {
        final String name = queue.peek();
        if (name == null) return;
        if (voice != null) voice.release();
        voice = new MediaPlayer();
        try {
            voice.setAudioStreamType(AudioManager.STREAM_MUSIC);
            if (name.equals("own")) voice.setDataSource(ownSound(this).getPath());
            else {
                AssetFileDescriptor f = getAssets().openFd("voice/" + name + ".ogg");
                try { voice.setDataSource(f.getFileDescriptor(), f.getStartOffset(), f.getLength()); } finally { f.close(); }
            }
            voice.setOnCompletionListener(m -> { queue.poll(); h.postDelayed(this::next, 250); });
            voice.setOnErrorListener((m, a, b) -> { queue.clear(); return true; });
            voice.prepare();
            voice.start();
        } catch (Exception e) {
            android.util.Log.w("DriveHome", "voice " + name, e);
            queue.clear();
        }
    }

    private static float ramp(float t, float a, float b) { float x = Math.max(0, Math.min(1, (t - a) / (b - a))); return x * x * (3 - 2 * x); }

    private void step() {
        float t = (SystemClock.uptimeMillis() - t0) / 1000f;
        if (bye) {
            car.reveal(1 - ramp(t, 2.6f, 4.4f));
            car.lights(1 - ramp(t, 1.9f, 2.9f));
            line.setScaleX(1 - ramp(t, 2.6f, 4.2f));
            big.setAlpha(ramp(t, 0, .6f) * (1 - ramp(t, 3.8f, 4.6f))); small.setAlpha(ramp(t, .4f, 1f) * (1 - ramp(t, 3.8f, 4.6f)));
        } else {
            line.setScaleX(ramp(t, 0, 1.2f));
            car.lights(t < .3f ? 0 : t < .4f ? .8f : t < .5f ? .1f : ramp(t, .5f, 1.1f));
            car.reveal(ramp(t, .4f, 2.0f));
            car.setTranslationX(Ui.px(this, 60) * (1 - ramp(t, .4f, 2.2f)));
            big.setAlpha(ramp(t, 1.1f, 1.9f)); small.setAlpha(ramp(t, 1.6f, 2.4f));
        }
        if (t > 5 && queue.isEmpty() || t > 25) { finish(); overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out); return; }
        h.postDelayed(frame, 25);
    }

    /** Two low, soft notes, computed here so no recording is needed. */
    static short[] bells(boolean down) {
        int rate = 22050;
        float[] notes = down ? new float[]{587.33f, 440f} : new float[]{440f, 659.26f};
        float[] mix = new float[(int) (rate * 1.6f)];
        for (int n = 0; n < 2; n++) for (int i = (int) (n * .26f * rate), j = 0; i < mix.length; i++, j++) {
            double t = j / (double) rate, w = 2 * Math.PI * notes[n] * t;
            double env = Math.min(1, t / .02) * Math.exp(-t * 3.2);
            mix[i] += (float) (env * (Math.sin(w) + .4 * Math.sin(w / 2) + .12 * Math.sin(2 * w) * Math.exp(-t * 5)));
        }
        short[] out = new short[mix.length];
        for (int i = 0; i < out.length; i++) out[i] = (short) (mix[i] / 2.6f * .6f * Math.min(1, (out.length - i) / (rate * .2f)) * 32767);
        return out;
    }
    @SuppressWarnings("deprecation")
    private void chime() {
        try {
            short[] s = bells(bye);
            track = new AudioTrack(AudioManager.STREAM_MUSIC, 22050, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, s.length * 2, AudioTrack.MODE_STATIC);
            track.write(s, 0, s.length);
            track.play();
        } catch (Exception e) { android.util.Log.w("DriveHome", "chime", e); }
    }
    /** Turns the radio or music down while it speaks. */
    @SuppressWarnings("deprecation")
    private void duck() {
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
    }
    private void stopSound() {
        try { if (track != null) track.release(); } catch (Exception e) { }
        try { if (voice != null) voice.release(); } catch (Exception e) { }
        try { if (audio != null) audio.abandonAudioFocus(null); } catch (Exception e) { }
        track = null; voice = null; audio = null;
    }
    @Override protected void onDestroy() { h.removeCallbacksAndMessages(null); stopSound(); super.onDestroy(); }
}
