package fr.melodie.audio;
import android.app.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

abstract class Glass extends Activity {
    static final int PAPER = 0xfff6fbff, MINT = 0xff90ffe0, SOFT = 0xffb7cbd4, INK = 0xff082539;
    static final int FULL = -1, AUTO = -2;
    int dp(float p) {
        return Math.round(p * getResources().getDisplayMetrics().density);
    }
    LinearLayout page, dock;
    ScrollView scroll;
    void layout() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xff080f1a);
        root.addView(new View(this) {
            Paint p = new Paint(3);
            protected void onDraw(Canvas c) {
                int w = getWidth(), h = getHeight();
                float r = Math.max(1, Math.max(w, h) * .82f);
                p.setShader(new RadialGradient(0, 0, r, new int[] {0xff155055, 0xff0f2735, 0xff080f1a},
                    new float[] {0, .53f, 1}, Shader.TileMode.CLAMP));
                c.drawPaint(p);
                p.setShader(new RadialGradient(
                    w, .25f * h, r * .63f, new int[] {0x7d5552bb, 0x00474a9c}, null, Shader.TileMode.CLAMP));
                c.drawPaint(p);
            }
        });
        LinearLayout stack = col();
        root.addView(stack,
            new FrameLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels, dp(580)),
                FULL, Gravity.CENTER_HORIZONTAL));
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        stack.addView(scroll, new LinearLayout.LayoutParams(FULL, 0, 1));
        page = col();
        pad(page, 18, 14, 18, 22);
        scroll.addView(page, new FrameLayout.LayoutParams(FULL, AUTO));
        dock = line(stack, col(), AUTO, 0);
        dock.setVisibility(View.GONE);
        dock.setBackground(shape(22, 4));
        pad(dock, 16, 10, 16, 12);
        if (Build.VERSION.SDK_INT >= 35)
            root.setOnApplyWindowInsetsListener((v, in) -> {
                Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            });
        setContentView(root);
    }
    void pad(View v, int l, int t, int r, int b) {
        v.setPadding(dp(l), dp(t), dp(r), dp(b));
    }
    LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        return l;
    }
    LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    <V extends View> V add(LinearLayout p, V v, int w, int h, int top, int left) {
        LinearLayout.LayoutParams a =
            new LinearLayout.LayoutParams(w > 0 ? dp(w) : w, h > 0 ? dp(h) : h, w == 0 ? 1 : 0);
        a.topMargin = dp(top);
        a.leftMargin = dp(left);
        p.addView(v, a);
        return v;
    }
    <V extends View> V line(LinearLayout p, V v, int h, int top) {
        return add(p, v, FULL, h, top, 0);
    }
    <V extends View> V part(LinearLayout p, V v, int w, int h, int left) {
        return add(p, v, w, h, 0, left);
    }
    TextView text(String t, float size, int color, boolean bold) {
        TextView a = new TextView(this);
        a.setText(t);
        a.setTextSize(size);
        a.setTextColor(color);
        a.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        a.setIncludeFontPadding(false);
        a.setLetterSpacing(size > 22 ? -.035f : 0);
        if (bold)
            a.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return a;
    }
    TextView center(String t, float size, int color, boolean bold) {
        TextView v = text(t, size, color, bold);
        v.setGravity(Gravity.CENTER);
        return v;
    }
    TextView single(String t, float size, int color, boolean bold) {
        TextView v = text(t, size, color, bold);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }
    GradientDrawable shape(int radius, int type) {
        int[] colors = type == 1 ? new int[] {0xffb0ffdb, 0xff69ead9, 0xff82ddfa}
            : type == 2          ? new int[] {0x9906111d, 0x9904101a}
            : type == 3          ? new int[] {0x89396976, 0x70344860, 0x7739385c}
            : type == 4          ? new int[] {0xff173342, 0xff181f38}
                                 : new int[] {0x35ffffff, 0x0affffff, 0x18ffffff};
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        g.setCornerRadius(dp(radius));
        g.setStroke(Math.max(1, dp(.8f)), type == 1 ? 0xb7ffffff : type == 2 ? 0x24ffffff : 0x42dbffff);
        return g;
    }
    void click(View v, Runnable r) {
        v.setOnClickListener(t -> r.run());
        v.setFocusable(true);
    }
    TextView btn(String s, int kind, Runnable r) {
        TextView t = center(s, kind == 1 ? 16 : 14, kind == 1 ? INK : PAPER, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        pad(t, 4, 0, 4, 0);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x49a0ffee), shape(25, kind), null));
        click(t, r);
        return t;
    }
    TextView circle(LinearLayout row, String glyph, String label, int w, int gap, Runnable r) {
        TextView b = part(row, btn(glyph, 0, r), w, w, gap);
        b.setTextSize(20);
        b.setContentDescription(label);
        return b;
    }
    void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
    class Record extends View {
        final Paint p = new Paint(3);
        Record() {
            super(Glass.this);
        }
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth() / 260f, getHeight() / 152f);
            c.translate((getWidth() - 260 * s) / 2, 0);
            c.scale(s, s);
            c.save();
            c.rotate(8, 165, 73);
            p.setShader(new SweepGradient(165, 73,
                new int[] {0xff0d1226, 0xff202842, 0xff38445d, 0xff14182a, 0xff070b17, 0xff1a2038, 0xff4b5068,
                    0xff0d1226},
                null));
            c.drawCircle(165, 73, 68, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(.8f);
            for (int r = 30; r <= 67; r += 3) {
                p.setColor(0x3791acd4);
                c.drawCircle(165, 73, r, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xff8fffe1);
            c.drawCircle(165, 73, 27, p);
            p.setColor(0xff137583);
            c.drawCircle(165, 73, 8, p);
            p.setColor(0xff05121d);
            c.drawCircle(165, 73, 4, p);
            c.restore();
            c.save();
            c.rotate(-9, 100, 77);
            p.setShader(new LinearGradient(58, 15, 144, 139,
                new int[] {0xffc7ffe8, 0xff43cfc4, 0xff168aab, 0xff5151cb}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(38, 15, 162, 139, 22, 22, p);
            p.setShader(null);
            Path clip = new Path();
            clip.addRoundRect(38, 15, 162, 139, 22, 22, Path.Direction.CW);
            c.clipPath(clip);
            p.setColor(0x44ffffff);
            c.drawCircle(45, -38, 130, p);
            p.setColor(0x30292b78);
            c.drawCircle(160, 172, 99, p);
            p.setColor(0x770cfef1);
            c.drawCircle(177, 190, 88, p);
            p.setColor(0xbaffffff);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.5f);
            c.drawPath(clip, p);
            p.setStyle(Paint.Style.FILL);
            Drawable v = getDrawable(getResources().getIdentifier("note", "drawable", getPackageName()));
            v.setBounds(30, 7, 170, 147);
            v.draw(c);
            c.restore();
            p.setColor(0xffa3ffdf);
            for (float[] pair : new float[][] {{230, 21, 11}, {244, 41, 5}, {20, 110, 6}}) {
                float x = pair[0], y = pair[1], r = pair[2];
                Path k = new Path();
                k.moveTo(x, y - r);
                k.quadTo(x, y, x + r, y);
                k.quadTo(x, y, x, y + r);
                k.quadTo(x, y, x - r, y);
                k.quadTo(x, y, x, y - r);
                c.drawPath(k, p);
            }
        }
    }
}
