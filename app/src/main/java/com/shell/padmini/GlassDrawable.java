package com.shell.padmini;

import android.graphics.Bitmap;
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
        rim.setStrokeWidth(Math.max(1f, density));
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

    /** 弹窗/浮层专用：接近不透明的底色面板，避免透出下方内容看不清。 */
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

    /** 回退：本地软件位图磨砂玻璃（与旧版观感一致）。 */
    private void drawFallback(Canvas canvas) {
        Rect b = getBounds();
        if (cache == null || cache.isRecycled()) buildCache();
        if (cache != null) canvas.drawBitmap(cache, offsetX, offsetY, bitmapPaint);
        if (pressed && !muted) {
            if (primary) pressPaint.setColor(dark ? 0x22000000 : 0x33FFFFFF);
            else pressPaint.setColor(dark ? 0x18FFFFFF : 0x12000000);
            canvas.save();
            canvas.translate(offsetX, offsetY);
            canvas.drawPath(rectPath, pressPaint);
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

        int fillColor;
        if (muted) {
            fillColor = dark ? 0x0AFFFFFF : 0x66FFFFFF;
        } else if (primary) {
            fillColor = dark ? 0x3D3B82F6 : 0xFF1E293B;
        } else if (panel) {
            if (selected) fillColor = dark ? 0x363B82F6 : 0x2E3B82F6;
            else fillColor = dark ? 0xE0161A24 : 0xE0F5F7FB;
        } else if (dark) {
            if (selected) fillColor = 0x3D3B82F6;
            else if (accent) fillColor = 0x1AFFFFFF;
            else fillColor = 0x0FFFFFFF;
        } else {
            if (selected) fillColor = 0x334A8DFF;
            else if (accent) fillColor = 0xE6FFFFFF;
            else fillColor = 0xF2FFFFFF;
        }

        cv.save();
        cv.clipPath(rectPath);
        fill.setShader(null);
        fill.setColor(fillColor);
        cv.drawRect(rect, fill);
        if (accent && !muted) {
            int blue = dark ? 0x333B82F6 : 0x263B82F6;
            glow.setShader(new LinearGradient(0, rect.bottom - rect.height() * 0.58f,
                    0, rect.bottom, 0x003B82F6, blue, Shader.TileMode.CLAMP));
            cv.drawRect(rect, glow);
        }
        cv.restore();

        if (!muted) {
            int topC, botC;
            if (primary) {
                topC = dark ? 0x7360A5FA : 0x40FFFFFF;
                botC = dark ? 0x2860A5FA : 0x14FFFFFF;
            } else if (panel) {
                if (selected) {
                    topC = dark ? 0xCC3B82F6 : 0x993B82F6;
                    botC = dark ? 0x443B82F6 : 0x223B82F6;
                } else {
                    topC = dark ? 0x66FFFFFF : 0x26000000;
                    botC = dark ? 0x1FFFFFFF : 0x0F000000;
                }
            } else if (selected) {
                topC = dark ? 0xAA3B82F6 : 0x993B82F6;
                botC = dark ? 0x223B82F6 : 0x22000000;
            } else if (dark) {
                topC = accent ? 0x52FFFFFF : 0x38FFFFFF;
                botC = accent ? 0x10FFFFFF : 0x0AFFFFFF;
            } else {
                topC = accent ? 0x333B82F6 : 0x12000000;
                botC = accent ? 0x143B82F6 : 0x0D000000;
            }
            rim.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    topC, botC, Shader.TileMode.CLAMP));
            cv.drawPath(innerPath, rim);
        }
        cache = bmp;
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
