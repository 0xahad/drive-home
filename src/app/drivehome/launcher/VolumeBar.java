package app.drivehome.launcher;

import android.content.Context;
import android.graphics.*;
import android.media.AudioManager;
import android.view.*;

/** Music volume: tap minus or plus for one step, or slide along the line. */
final class VolumeBar extends View {
    private final AudioManager audio;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int max;
    private int now = -1;
    private boolean sliding;

    VolumeBar(Context c) {
        super(c);
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        max = Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        setFocusable(true);
        setContentDescription("Music volume");
        sync();
    }
    /** Picks up changes made with the car's own buttons. */
    void sync() {
        int v = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (v != now) { now = v; invalidate(); }
    }
    private void set(int v) {
        v = Math.max(0, Math.min(max, v));
        if (v == now) return;
        try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0); } catch (SecurityException e) { /* blocked by do not disturb */ }
        sync();
    }
    private float end() { return getHeight(); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), a = end(), b = getWidth() - end();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                sliding = x >= a && x <= b;
                if (x < a) set(now - 1); else if (x > b) set(now + 1);
                // fall through
            case MotionEvent.ACTION_MOVE:
                if (sliding) set(Math.round((x - a) / Math.max(1, b - a) * max));
                return true;
            default:
                sliding = false;
                return true;
        }
    }
    @Override public boolean onKeyDown(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_DPAD_LEFT) { set(now - 1); return true; }
        if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { set(now + 1); return true; }
        return super.onKeyDown(k, e);
    }
    @Override protected void onDraw(Canvas c) {
        float u = Ui.unit(getContext()), y = getHeight() / 2f, a = end(), b = getWidth() - end(), m = a / 2, r = 8 * u;
        float x = a + (b - a) * now / max;
        p.setStrokeWidth(2 * u);
        p.setColor(Ui.TEXT);
        c.drawLine(m - r, y, m + r, y, p);
        c.drawLine(getWidth() - m - r, y, getWidth() - m + r, y, p);
        c.drawLine(getWidth() - m, y - r, getWidth() - m, y + r, p);
        p.setStrokeWidth(3 * u);
        p.setColor(0xFF343C46);
        c.drawLine(a, y, b, y, p);
        p.setColor(Ui.accent(getContext()));
        c.drawLine(a, y, x, y, p);
        p.setColor(Ui.TEXT);
        c.drawRect(x - 2 * u, y - 10 * u, x + 2 * u, y + 10 * u, p);
    }
}
