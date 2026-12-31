package app.drivehome.launcher;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.widget.FrameLayout;

/** A panel with one slanted side and a line of light along it. slant is in units: positive slants the right side, negative the left. */
final class Panel extends FrameLayout {
    private final Path shape = new Path();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float slant;
    Panel(Context c, float slant) { super(c); this.slant = slant; setWillNotDraw(false); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float s = Ui.px(getContext(), Math.abs(slant));
        shape.reset();
        if (slant > 0) { shape.moveTo(0, 0); shape.lineTo(w, 0); shape.lineTo(w - s, h); shape.lineTo(0, h); }
        else if (slant < 0) { shape.moveTo(0, 0); shape.lineTo(w, 0); shape.lineTo(w, h); shape.lineTo(s, h); }
        else shape.addRect(0, 0, w, h, Path.Direction.CW);
        shape.close();
    }
    @Override public void draw(Canvas c) {
        int save = c.save();
        c.clipPath(shape);
        super.draw(c);
        c.restoreToCount(save);
        if (slant == 0) return;
        float w = getWidth(), h = getHeight(), s = Ui.px(getContext(), Math.abs(slant)), u = Ui.unit(getContext());
        int a = Ui.accent(getContext());
        float x0 = slant > 0 ? w : 0, x1 = slant > 0 ? w - s : s;
        p.setStyle(Paint.Style.STROKE);
        p.setShader(new LinearGradient(0, 0, 0, h, new int[]{a, Ui.fade(a, .55f), a & 0xFFFFFF}, null, Shader.TileMode.CLAMP));
        p.setStrokeWidth(2.5f * u);
        c.drawLine(x0, 0, x1, h, p);
        p.setShader(null);
    }
}
