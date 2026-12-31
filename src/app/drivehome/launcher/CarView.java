package app.drivehome.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.view.View;
import java.io.File;

/** The car on the home screen: the owner's Corolla, another photo, or a drawing. */
final class CarView extends View {
    static final String[] BODY = {"Hatchback", "Sedan", "SUV"};
    static final String[] PAINT_NAMES = {"White", "Silver", "Grey", "Black", "Red", "Blue", "Green", "Orange", "Bronze"};
    static final int[] PAINTS = {0xFFE9EDF0, 0xFFAEB6BD, 0xFF5C656E, 0xFF23272C, 0xFFB3202A, 0xFF1F5FA8, 0xFF2F6B4C, 0xFFD9662B, 0xFF7A5A3E};
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private Bitmap photo;
    private int paint, body;
    private String plate = "";
    private boolean mine;
    private float lights = 1;

    CarView(Context c) { super(c); reload(); }

    static File photoFile(Context c) { return new File(c.getFilesDir(), "car.img"); }

    void reload() {
        SharedPreferences s = Ui.prefs(getContext());
        paint = PAINTS[Math.min(PAINTS.length - 1, Math.max(0, s.getInt("paint", 1)))];
        body = s.getInt("body", 0);
        plate = s.getString("plate", "");
        photo = null;
        File f = photoFile(getContext());
        int pic = s.getInt("pic", 0);
        mine = pic == 0 || pic == 1 && !f.exists();
        if (mine) photo = BitmapFactory.decodeResource(getResources(), R.drawable.my_car);
        else if (pic == 1) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            o.inSampleSize = 1;
            while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 1600) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            try { photo = BitmapFactory.decodeFile(f.getPath(), o); } catch (OutOfMemoryError e) { photo = null; }
        }
        invalidate();
    }
    void lights(float v) { if (v != lights) { lights = v; invalidate(); } }
    void reveal(float v) { setAlpha(v); }

    private float ox, oy, k;
    private float x(float v) { return ox + v * k; }
    private float y(float v) { return oy + v * k; }
    private void flat(int color) { p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(color); }
    private void down(float y0, float y1, int... c) {
        p.setStyle(Paint.Style.FILL); p.setColor(-1);
        p.setShader(new LinearGradient(0, y(y0), 0, y(y1), c, null, Shader.TileMode.CLAMP));
    }
    private void rr(Canvas c, float l, float t, float r, float b, float rad) { c.drawRoundRect(new RectF(x(l), y(t), x(r), y(b)), rad * k, rad * k, p); }
    /** Symmetric closed outline from right-hand points going top to bottom: {x,y, controlX,controlY, ...}. */
    private void sym(float... v) {
        path.reset();
        path.moveTo(x(0), y(v[1]));
        path.lineTo(x(v[0]), y(v[1]));
        for (int i = 2; i < v.length; i += 4) path.quadTo(x(v[i]), y(v[i + 1]), x(v[i + 2]), y(v[i + 3]));
        path.lineTo(x(-v[v.length - 2]), y(v[v.length - 1]));
        for (int i = v.length - 4; i >= 2; i -= 4) path.quadTo(x(-v[i]), y(v[i + 1]), x(-v[i - 2]), y(v[i - 1]));
        path.close();
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        int save = c.save();
        if (mine && photo != null) mine(c, w, h);
        else if (photo != null) {
            float s = Math.min(w / (float) photo.getWidth(), h / (float) photo.getHeight());
            float pw = photo.getWidth() * s, ph = photo.getHeight() * s;
            RectF r = new RectF((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2);
            path.reset();
            path.addRoundRect(r, w * .03f, w * .03f, Path.Direction.CW);
            c.clipPath(path);
            p.setShader(null); p.setColor(-1);
            c.drawBitmap(photo, null, r, p);
        } else draw(c, w, h);
        c.restoreToCount(save);
    }

    private void mine(Canvas c, int w, int h) {
        float bw = photo.getWidth(), bh = photo.getHeight(), s = Math.min(w * .97f / bw, h * .86f / bh);
        float x0 = (w - bw * s) / 2, y0 = (h - bh * s * 1.14f) / 2, floor = y0 + bh * s * .93f;
        RectF r = new RectF(x0, y0, x0 + bw * s, y0 + bh * s);
        // light on the floor, then the shadow under the car
        p.setStyle(Paint.Style.FILL); p.setColor(-1);
        c.save();
        c.scale(1, .13f, w / 2f, floor);
        float g = bw * s * .60f;
        p.setShader(new RadialGradient(w / 2f, floor, g, new int[]{0xA08A9AB0, 0x4A66727F, 0}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(w / 2f, floor, g, p);
        p.setShader(new RadialGradient(w / 2f, floor, g * .84f, new int[]{0xF0000000, 0xC0000000, 0}, new float[]{0, .72f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(w / 2f, floor, g * .84f, p);
        c.restore();
        p.setShader(null); p.setColor(-1);
        c.drawBitmap(photo, null, r, p);
        if (lights < .02f) return;
        float[][] lamp = {{516, 334, .15f}, {72, 292, .10f}};
        for (float[] l : lamp) {
            float cx = x0 + l[0] * s, cy = y0 + l[1] * s, q = bw * s * l[2];
            p.setShader(new RadialGradient(cx, cy, q, new int[]{Ui.fade(0xFFFFFFFF, .95f * lights), Ui.fade(0xFFDCEBFF, .42f * lights), Ui.fade(0xFFB9D6FF, .10f * lights), 0x00B9D6FF}, new float[]{0, .16f, .5f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, q, p);
        }
        p.setShader(null);
    }

    private void draw(Canvas c, int w, int h) {
        boolean suv = body == 2, sedan = body == 1;
        float roof = suv ? -.80f : sedan ? -.60f : -.70f;
        float rw = suv ? .60f : sedan ? .50f : .53f;
        float ground = .62f, total = ground - roof + .16f;
        k = Math.min(w / 2.5f, h / total);
        ox = w / 2f;
        oy = (h - total * k) / 2f - (roof - .04f) * k;
        int hi = Ui.mix(paint, 0xFFFFFFFF, .45f), lo = Ui.mix(paint, 0xFF000000, .5f), dk = Ui.mix(paint, 0xFF000000, .74f);

        p.setStyle(Paint.Style.FILL); p.setColor(-1);
        c.save();
        c.scale(1, .09f, x(0), y(ground));
        p.setShader(new RadialGradient(x(0), y(ground), 1.2f * k, new int[]{0xE0000000, 0x90000000, 0}, new float[]{0, .7f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(x(0), y(ground), 1.2f * k, p);
        c.restore();

        flat(0xFF0A0C0F);
        for (int s = -1; s <= 1; s += 2) rr(c, s > 0 ? .56f : -.86f, .2f, s > 0 ? .86f : -.56f, ground, .07f);

        // cabin
        sym(rw - .12f, roof, rw, roof + .01f, rw + .04f, roof + .12f, .74f, -.2f, .80f, -.1f);
        down(roof, -.1f, hi, paint, lo);
        c.drawPath(path, p);
        if (suv) { flat(0xFF14181D); rr(c, -rw + .02f, roof - .035f, -rw + .10f, roof + .05f, .02f); rr(c, rw - .10f, roof - .035f, rw - .02f, roof + .05f, .02f); }
        // windscreen
        sym(rw - .14f, roof + .07f, rw - .04f, roof + .07f, rw - .01f, roof + .14f, .66f, -.2f, .69f, -.13f);
        down(roof, -.1f, 0xFF35424F, 0xFF161D25, 0xFF0B0F14);
        c.drawPath(path, p);
        c.save();
        c.clipPath(path);
        flat(0x16FFFFFF);
        Path g = new Path();
        g.moveTo(x(-.42f), y(roof)); g.lineTo(x(-.12f), y(roof)); g.lineTo(x(-.42f), y(0)); g.lineTo(x(-.78f), y(0)); g.close();
        c.drawPath(g, p);
        c.restore();
        // mirrors
        for (int s = -1; s <= 1; s += 2) {
            flat(0xFF14181D);
            Path m = new Path();
            m.moveTo(x(s * .66f), y(-.22f)); m.lineTo(x(s * .82f), y(-.21f)); m.lineTo(x(s * .82f), y(-.16f)); m.lineTo(x(s * .72f), y(-.13f)); m.close();
            c.drawPath(m, p);
            down(-.27f, -.1f, hi, lo);
            rr(c, s > 0 ? .78f : -1.0f, -.27f, s > 0 ? 1.0f : -.78f, -.13f, .06f);
        }
        // body
        sym(.70f, -.15f, .86f, -.13f, .92f, .02f, .97f, .12f, .96f, .30f, .95f, .46f, .84f, .49f);
        down(-.15f, .49f, hi, paint, paint, lo, dk);
        c.drawPath(path, p);
        // bonnet
        sym(.66f, -.14f, .78f, -.1f, .74f, .07f, .5f, .1f, .3f, .1f);
        down(-.14f, .1f, Ui.mix(paint, -1, .28f), Ui.mix(paint, -1, .58f), paint);
        c.drawPath(path, p);
        p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(.008f * k); p.setColor(Ui.fade(dk, .5f));
        c.drawLine(x(-.36f), y(-.12f), x(-.27f), y(.08f), p);
        c.drawLine(x(.36f), y(-.12f), x(.27f), y(.08f), p);
        // grille
        flat(0xFF0C0F13);
        rr(c, -.50f, .125f, .50f, .235f, .04f);
        flat(0xFF39424C);
        rr(c, -.48f, .172f, .48f, .184f, .006f);
        flat(0xFF0C0F13);
        sym(.52f, .33f, .62f, .33f, .56f, .44f, .55f, .455f, .5f, .455f);
        c.drawPath(path, p);
        // lamps
        for (int s = -1; s <= 1; s += 2) {
            Path l = new Path();
            l.moveTo(x(s * .53f), y(.12f)); l.quadTo(x(s * .72f), y(.045f), x(s * .90f), y(.03f));
            l.quadTo(x(s * .945f), y(.10f), x(s * .92f), y(.17f)); l.quadTo(x(s * .74f), y(.23f), x(s * .54f), y(.21f)); l.close();
            flat(0xFF10151B);
            c.drawPath(l, p);
            flat(Ui.mix(0xFF4A5561, 0xFFFFFFFF, lights));
            c.drawCircle(x(s * .66f), y(.145f), .036f * k, p);
            c.drawCircle(x(s * .79f), y(.125f), .036f * k, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(.016f * k);
            Path e = new Path();
            e.moveTo(x(s * .56f), y(.195f)); e.quadTo(x(s * .76f), y(.205f), x(s * .895f), y(.155f));
            c.drawPath(e, p);
            flat(Ui.mix(0xFF2A323B, 0xFFFFF3D6, lights * .8f));
            c.drawCircle(x(s * .73f), y(.385f), .034f * k, p);
        }
        // plate
        flat(0xFFF4F4EE);
        rr(c, -.21f, .255f, .21f, .335f, .012f);
        if (!plate.isEmpty()) {
            flat(0xFF14181D);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(.066f * k);
            float tw = p.measureText(plate);
            if (tw > .38f * k) p.setTextSize(.066f * k * .38f * k / tw);
            c.drawText(plate, x(0), y(.295f) - (p.ascent() + p.descent()) / 2, p);
        }
        // beams
        if (lights > .02f) for (int s = -1; s <= 1; s += 2) {
            p.setStyle(Paint.Style.FILL); p.setColor(-1);
            float cx = x(s * .73f), cy = y(.135f), r = .42f * k;
            p.setShader(new RadialGradient(cx, cy, r, new int[]{Ui.fade(0xFFEAF5FF, .75f * lights), Ui.fade(0xFFBFE1FF, .2f * lights), 0x00BFE1FF}, new float[]{0, .35f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, p);
        }
        p.setShader(null);
    }
}
