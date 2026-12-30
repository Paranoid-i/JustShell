package com.shell.padmini;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

/**
 * 3.0 柔光/折射玻璃 Drawable：
 * - API 33+ 且硬件加速画布：使用 Android 原生 AGSL RuntimeShader 在应用层逐像素渲染
 *   （模糊工作台底图 + 边缘折射 + 顶部柔光 + 底部内发光 + 受光边线 + 按压叠层），
 *   不依赖 ROM 的模糊/毛玻璃实现，跨机型一致；
 * - 低版本 / 无硬件加速 / 采样不可用：自动回退到软件缓存的近似磨砂玻璃，保证兼容。
 */
public class GlassDrawable extends Drawable {
    private final float radius;
    private final boolean dark;
    private final boolean selected;
    private final float density;
    private boolean accent = false;
    private boolean muted = false;
    private boolean panel = false;
    private boolean primary = false;
    private boolean pressed = false;
    private int alpha = 255;

    private View explicitHost;
    private AgslGlass agsl;
    private boolean agslFailed;
    private Bitmap backdropCrop;
    private Bitmap pendingRecycleCrop;
    private int cropW, cropH, cropPad, cropGen, cropLocX, cropLocY;
    private int lastW, lastH;
    private float lastRadius;

    // 回退渲染资源（API<33 或 AGSL 不可用）
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF inner = new RectF();
    private final Path rectPath = new Path();
    private final Path innerPath = new Path();
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint grainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static Bitmap frostTileDark, frostTileLight;
    private Bitmap cache;
    private int offsetX = 0, offsetY = 0;

    boolean isSameStyle(boolean d, float r) {
        return dark == d && radius == r;
    }

    public GlassDrawable(float radiusPx, float density, boolean dark, boolean selected) {
        this.radius = radiusPx;
        this.density = density;
        this.dark = dark;
        this.selected = selected;
        fill.setStyle(Paint.Style.FILL);
        glow.setStyle(Paint.Style.FILL);
        rim.setStyle(Paint.Style.STROKE);
        pressPaint.setStyle(Paint.Style.FILL);
        rim.setStrokeWidth(Math.max(0.75f, 0.75f * density));
    }

    /** 非背景 Drawable（按钮/自绘 View 手动 draw）时由宿主显式注入，用于取屏幕位置采样背景。 */
    public void setHostView(View v) {
        explicitHost = v;
    }

    public void setAccent(boolean a) {
        if (accent == a) return;
        accent = a;
        rebuild();
    }

    public void setPrimary(boolean p) {
        if (primary == p) return;
        primary = p;
        rebuild();
    }

    public void setMuted(boolean m) {
        if (muted == m) return;
        muted = m;
        rebuild();
    }

    /** 弹窗/浮层专用：微透磨砂面板（半透明底 + 细微霜面颗粒，配合窗口 blur-behind 透出模糊背景）。 */
    public void setPanel(boolean p) {
        if (panel == p) return;
        panel = p;
        rebuild();
    }

    private void rebuild() {
        if (cache != null) {
            cache.recycle();
            cache = null;
        }
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(Rect b) {
        super.onBoundsChange(b);
        offsetX = b.left;
        offsetY = b.top;
        lastW = b.width();
        lastH = b.height();
        rect.set(0, 0, b.width(), b.height());
        rectPath.reset();
        float rr = Math.min(radius, Math.min(rect.width(), rect.height()) * 0.5f);
        rectPath.addRoundRect(rect, rr, rr, Path.Direction.CW);
        float inset = 0.5f * Math.max(1f, density);
        inner.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
        float ri = Math.max(0f, rr - inset);
        innerPath.reset();
        innerPath.addRoundRect(inner, ri, ri, Path.Direction.CW);
        if (cache != null) {
            cache.recycle();
            cache = null;
        }
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        int w = b.width(), h = b.height();
        // 弹窗/浮层使用窗口级 blur-behind + 半透明底：不走 AGSL 静态底图合成，
        // 否则独立窗口里看不到真实窗后内容，会变成一块不透的平板色。
        if (panel) {
            drawFallback(canvas);
            return;
        }
        View host = explicitHost;
        if (host == null && getCallback() instanceof View) host = (View) getCallback();

        if (!agslFailed && Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated()
                && host != null && w > 0 && h > 0) {
            GlassSpec spec = GlassSpec.create(density, dark, selected, accent, muted, panel,
                    primary, pressed);
            float rr = Math.min(radius, Math.min(w, h) * 0.5f);
            Bitmap crop = ensureCrop(host, w, h, spec.backdropPaddingPx, rr);
            if (crop != null) {
                if (agsl == null) agsl = new AgslGlass();
                if (agsl.usable()) {
                    canvas.save();
                    canvas.translate(b.left, b.top);
                    boolean ok = agsl.draw(canvas, crop, cropPad, w, h, rr, spec, alpha);
                    canvas.restore();
                    if (ok) {
                        recyclePending();
                        return;
                    }
                }
                agslFailed = true;
                recyclePending();
            }
        }
        drawFallback(canvas);
    }

    private Bitmap ensureCrop(View host, int w, int h, int pad, float rr) {
        int[] loc = new int[2];
        host.getLocationOnScreen(loc);
        if (loc[0] == 0 && loc[1] == 0) return null;
        int gen = GlassBackdrop.version();
        if (backdropCrop != null && !backdropCrop.isRecycled()
                && cropW == w && cropH == h && cropPad == pad && cropGen == gen
                && cropLocX == loc[0] && cropLocY == loc[1]
                && Math.abs(lastRadius - rr) < 0.01f) {
            return backdropCrop;
        }
        Bitmap nb = GlassBackdrop.cropFor(host, w, h, pad);
        if (nb == null) return null;
        if (pendingRecycleCrop != null && pendingRecycleCrop != nb) {
            pendingRecycleCrop.recycle();
        }
        pendingRecycleCrop = backdropCrop;
        backdropCrop = nb;
        cropW = w; cropH = h; cropPad = pad; cropGen = GlassBackdrop.version();
        cropLocX = loc[0]; cropLocY = loc[1];
        lastRadius = rr;
        return nb;
    }

    private void recyclePending() {
        if (pendingRecycleCrop != null && pendingRecycleCrop != backdropCrop
                && !pendingRecycleCrop.isRecycled()) {
            pendingRecycleCrop.recycle();
        }
        pendingRecycleCrop = null;
    }

    /** 回退：本地软件位图光学玻璃（暗色同样使用低透明基底 + 0.75dp 对角菲涅尔描边）。 */
    private void drawFallback(Canvas canvas) {
        Rect b = getBounds();
        if (cache == null || cache.isRecycled()) buildCache();
        if (cache != null) canvas.drawBitmap(cache, offsetX, offsetY, bitmapPaint);
        if (pressed && !muted) {
            GlassSpec spec = GlassSpec.create(density, dark, selected, accent, muted,
                    panel, primary, true);
            pressPaint.setColor(spec.pressColor);
            canvas.save();
            canvas.translate(offsetX, offsetY);
            canvas.drawPath(rectPath, pressPaint);
            if (spec.rimWidthPx > 0) {
                rim.setStrokeWidth(spec.rimWidthPx);
                rim.setShader(null);
                rim.setColor(GlassSpec.argb(spec.rimColor, 0.20f));
                canvas.drawPath(innerPath, rim);
            }
            canvas.restore();
        }
    }

    private void buildCache() {
        if (cache != null) {
            cache.recycle();
            cache = null;
        }
        int w = Math.round(rect.width());
        int h = Math.round(rect.height());
        if (w <= 0 || h <= 0) return;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        GlassSpec spec = GlassSpec.create(density, dark, selected, accent, muted,
                panel, primary, false);

        cv.save();
        cv.clipPath(rectPath);
        fill.setShader(null);
        fill.setColor(spec.tintColor);
        cv.drawRect(rect, fill);
        // 极微弱冷灰蓝竖向渐变
        if (spec.baseGradient > 0f) {
            int cool = GlassSpec.argb(0x94BDFF, spec.baseGradient);
            glow.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    cool, 0x0094BDFF, Shader.TileMode.CLAMP));
            cv.drawRect(rect, glow);
        }
        // 底部微弱环境光
        int glowA = (spec.glowColor >>> 24) & 255;
        if (glowA > 0) {
            int g = spec.glowColor;
            int gClear = g & 0x00FFFFFF;
            glow.setShader(new LinearGradient(0, rect.top + rect.height() * 0.45f,
                    0, rect.bottom, gClear, g, Shader.TileMode.CLAMP));
            cv.drawRect(rect, glow);
        }
        if (panel) {
            // 微透磨砂：细微霜面颗粒 + 左上柔和磨砂高光，让透底不只是平涂
            grainPaint.setShader(new BitmapShader(frostTile(dark),
                    Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            cv.drawRect(rect, grainPaint);
            glow.setShader(new LinearGradient(rect.left, rect.top,
                    rect.right * 0.65f, rect.bottom * 0.65f,
                    0x14FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            cv.drawRect(rect, glow);
            // 下边缘内侧柔光，呼应液感玻璃按钮的亮底边
            glow.setShader(new LinearGradient(0, rect.bottom - rect.height() * 0.17f,
                    0, rect.bottom, 0x00FFFFFF, 0x36FFFFFF, Shader.TileMode.CLAMP));
            cv.drawRect(rect, glow);
        }
        cv.restore();

        if (!muted) {
            // 0.75dp 对角线菲涅尔描边：左上 → 中段 → 右下
            rim.setStrokeWidth(spec.rimWidthPx);
            int c0 = GlassSpec.argb(spec.rimColor, spec.rimAlphaStart);
            int c1 = GlassSpec.argb(spec.rimColor, spec.rimAlphaMid);
            int c2 = GlassSpec.argb(spec.rimColor, spec.rimAlphaEnd);
            rim.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    new int[]{c0, c1, c2}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            cv.drawPath(innerPath, rim);
        }
        cache = bmp;
    }

    /** 64px 可平铺霜面颗粒：极低透明度随机噪点，提供轻微磨砂手感且不干扰文字。 */
    private static Bitmap frostTile(boolean dark) {
        if (dark && frostTileDark != null && !frostTileDark.isRecycled()) return frostTileDark;
        if (!dark && frostTileLight != null && !frostTileLight.isRecycled()) return frostTileLight;
        int size = 64;
        int[] px = new int[size * size];
        java.util.Random rnd = new java.util.Random(dark ? 911 : 517);
        int rgb = dark ? 0xFFFFFF : 0x475569;
        int range = dark ? 7 : 4;
        for (int i = 0; i < px.length; i++) {
            int a = rnd.nextInt(range);
            px[i] = (a << 24) | rgb;
        }
        Bitmap tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        tile.setPixels(px, 0, size, 0, 0, size, size);
        if (dark) frostTileDark = tile; else frostTileLight = tile;
        return tile;
    }

    @Override
    public boolean setState(int[] stateSet) {
        boolean p = false;
        if (stateSet != null) {
            for (int st : stateSet) {
                if (st == android.R.attr.state_pressed) { p = true; break; }
            }
        }
        if (p != pressed) {
            pressed = p;
            invalidateSelf();
        }
        return super.setState(stateSet);
    }

    @Override
    public void getOutline(Outline outline) {
        float rr = Math.min(radius, Math.min(getBounds().width(), getBounds().height()) * 0.5f);
        outline.setRoundRect(getBounds(), rr);
    }

    @Override
    public void setAlpha(int a) {
        alpha = Math.max(0, Math.min(255, a));
        bitmapPaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        bitmapPaint.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
