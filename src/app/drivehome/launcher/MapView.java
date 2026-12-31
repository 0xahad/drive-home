package app.drivehome.launcher;

import android.content.Context;
import android.graphics.*;
import android.location.Location;
import android.os.*;
import android.util.LruCache;
import android.view.View;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Small live map from OpenStreetMap tiles, kept on disk so known roads show without internet. */
final class MapView extends View {
    static String server = "https://tile.openstreetmap.org/";
    private static final int Z = 16;
    private static final ExecutorService pool = Executors.newFixedThreadPool(2);
    private static final LruCache<String, Bitmap> mem = new LruCache<>(24);
    static final Map<String, Long> tried = new ConcurrentHashMap<>();
    private final Paint img = new Paint(Paint.FILTER_BITMAP_FLAG), p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final File dir;
    private float heading;

    MapView(Context c) {
        super(c);
        dir = new File(c.getCacheDir(), "tiles");
        // Inverted and softened so the map is dark at night.
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(.25f);
        sat.postConcat(new ColorMatrix(new float[]{-.80f, 0, 0, 0, 218, 0, -.78f, 0, 0, 222, 0, 0, -.74f, 0, 230, 0, 0, 0, 1, 0}));
        img.setColorFilter(new ColorMatrixColorFilter(sat));
        setBackgroundColor(0xFF090C10);
    }

    /** Why the last download failed, or null. */
    static volatile String problem;
    boolean hasTiles() { return mem.size() > 0; }
    static double tileX(double lon) { return (lon + 180) / 360 * (1 << Z); }
    static double tileY(double lat) {
        double r = Math.toRadians(Math.max(-85, Math.min(85, lat)));
        return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * (1 << Z);
    }

    @Override protected void onDraw(Canvas c) {
        Location l = DriveService.fix;
        int w = getWidth(), h = getHeight();
        if (l == null) return;
        float size = 256 * Math.max(1, Ui.unit(getContext()) * 1.15f);
        double cx = tileX(l.getLongitude()), cy = tileY(l.getLatitude());
        int x0 = (int) Math.floor(cx - w / 2f / size), x1 = (int) Math.floor(cx + w / 2f / size);
        int y0 = (int) Math.floor(cy - h / 2f / size), y1 = (int) Math.floor(cy + h / 2f / size);
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) {
            Bitmap b = tile(x, y);
            if (b == null) continue;
            float px = (float) ((x - cx) * size + w / 2f), py = (float) ((y - cy) * size + h / 2f);
            c.drawBitmap(b, null, new RectF(px, py, px + size + .6f, py + size + .6f), img);
        }
        if (l.hasBearing() && l.getSpeed() > 1) heading = l.getBearing();
        float u = Ui.unit(getContext());
        int a = Ui.accent(getContext());
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.fade(a, .22f));
        c.drawCircle(w / 2f, h / 2f, 24 * u, p);
        c.save();
        c.translate(w / 2f, h / 2f);
        c.rotate(heading);
        Path t = new Path();
        t.moveTo(0, -14 * u); t.lineTo(10 * u, 11 * u); t.lineTo(0, 5 * u); t.lineTo(-10 * u, 11 * u); t.close();
        p.setColor(-1); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4 * u); c.drawPath(t, p);
        p.setStyle(Paint.Style.FILL); p.setColor(a); c.drawPath(t, p);
        c.restore();
        p.setTextSize(10 * u); p.setTextAlign(Paint.Align.LEFT);
        String s = "© OpenStreetMap contributors";
        float tw = p.measureText(s);
        p.setColor(0xAA0B0F14); c.drawRect(0, h - 18 * u, tw + 16 * u, h, p);
        p.setColor(0xFFB8C2CC); c.drawText(s, 8 * u, h - 6 * u, p);
    }

    private Bitmap tile(final int x, final int y) {
        int n = 1 << Z;
        if (y < 0 || y >= n) return null;
        final int wx = ((x % n) + n) % n;
        final String key = Z + "_" + wx + "_" + y;
        Bitmap b = mem.get(key);
        if (b != null) return b;
        Long t = tried.get(key);
        long now = SystemClock.elapsedRealtime();
        if (t != null && now - t < 30_000) return null;
        tried.put(key, now);
        final String url = server + Z + "/" + wx + "/" + y + ".png";
        pool.execute(() -> {
            try {
                File f = new File(dir, key);
                Bitmap m = f.exists() ? BitmapFactory.decodeFile(f.getPath()) : null;
                if (m == null) {
                    byte[] d = Net.get(getContext().getApplicationContext(), url);
                    m = BitmapFactory.decodeByteArray(d, 0, d.length);
                    if (m == null) throw new IOException("not a picture");
                    trim();
                    File tmp = new File(dir, key + "." + Thread.currentThread().getId());
                    try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(d); }
                    tmp.renameTo(f);
                }
                mem.put(key, m);
                tried.remove(key);
                problem = null;
                ui.post(this::invalidate);
            } catch (Throwable e) { // tried again in 30 seconds
                android.util.Log.w("DriveHome", "map " + e);
                problem = Net.why(e, System.currentTimeMillis());
            }
        });
        return null;
    }
    private void trim() {
        dir.mkdirs();
        File[] f = dir.listFiles();
        if (f == null || f.length < 1500) return;
        Arrays.sort(f, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < 500; i++) f[i].delete();
    }
}
