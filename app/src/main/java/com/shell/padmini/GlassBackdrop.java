package com.shell.padmini;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.view.View;

/**
 * AGSL 玻璃的底层折射/模糊采样源：把工作台背景以 1/3 分辨率预渲染成静态底图，
 * 再按每个玻璃控件在根布局中的位置裁出带安全边距的小图，避免为每个按钮创建全屏大图。
 * 只包含工作台背景（渐变 + 径向光 + 点阵），不包含按钮/文字，避免折射截图把自己的内容叠进去。
 */
final class GlassBackdrop {
    private static final float BASE_SCALE = 1f / 3f;

    private static WorkbenchLayout root;
    private static Bitmap colorSource;   // 当前预览成图（仅用于给底部玻璃取色，不直接显示）
    private static final Paint BLEED_FILTER = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static Bitmap base;
    private static int baseW, baseH;
    private static boolean baseDark;
    private static int version = 1;

    private GlassBackdrop() {}

    static void attach(WorkbenchLayout r) {
        root = r;
        recycleBase();
    }

    static void release() {
        recycleBase();
        root = null;
        colorSource = null;
    }

    /** 设置给玻璃提供色彩的环境色源（当前预览成图）；置 null 表示无图。 */
    static void setColorSource(Bitmap src) {
        colorSource = src;
        refresh();
    }

    /** 深浅色切换、配置变化时调用：丢弃旧底图，下次绘制重新生成。 */
    static void refresh() {
        recycleBase();
    }

    static int version() {
        return version;
    }

    private static void recycleBase() {
        if (base != null && !base.isRecycled()) base.recycle();
        base = null;
        baseW = baseH = 0;
        version++;
    }

    private static Bitmap ensureBase() {
        WorkbenchLayout r = root;
        if (r == null) return null;
        int rw = r.getWidth(), rh = r.getHeight();
        if (rw <= 0 || rh <= 0) return null;
        boolean dark = r.isDarkUi();
        if (base != null && !base.isRecycled() && baseW == rw && baseH == rh && baseDark == dark) {
            return base;
        }
        recycleBase();
        int bw = Math.max(1, Math.round(rw * BASE_SCALE));
        int bh = Math.max(1, Math.round(rh * BASE_SCALE));
        Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(bw / (float) rw, bh / (float) rh);
        r.drawBackground(c, rw, rh);
        // 采样真实的中央舞台（预览卡片 / 占位样机），按钮才会像悬浮在画面上的真玻璃
        r.drawScene(c);
        // 底部按钮位于预览下方：将预览画面下方的颜色化作一层柔和环境色晕垫在底部，
        // 供玻璃模糊折射出与截图同色系的透底色彩（只写入玻璃采样底图，不直接显示在界面上）
        drawColorBleed(c, rw, rh, dark);
        base = b;
        baseW = rw;
        baseH = rh;
        baseDark = dark;
        version++;
        return base;
    }

    private static void drawColorBleed(Canvas c, int rw, int rh, boolean dark) {
        Bitmap src = colorSource;
        if (src == null || src.isRecycled() || src.getWidth() < 8 || src.getHeight() < 8) return;
        Bitmap tiny = Bitmap.createBitmap(10, 6, Bitmap.Config.ARGB_8888);
        try {
            Canvas tc = new Canvas(tiny);
            tc.drawBitmap(src,
                    new Rect(0, src.getHeight() / 2, src.getWidth(), src.getHeight()),
                    new Rect(0, 0, 10, 6), BLEED_FILTER);
            float left = -rw * 0.05f, top = rh * 0.58f;
            float width = rw * 1.10f, height = rh * 0.47f;
            BitmapShader sh = new BitmapShader(tiny, Shader.TileMode.CLAMP,
                    Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(width / 10f, height / 6f);
            m.postTranslate(left, top);
            sh.setLocalMatrix(m);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(sh);
            p.setAlpha(dark ? 128 : 88);
            c.drawRect(left, top, left + width, top + height, p);
        } finally {
            tiny.recycle();
        }
    }

    /**
     * 以控件在屏幕上的实际位置，从工作台底图裁出 (w+2*pad, h+2*pad) 的采样图；
     * 返回 null 表示当前还没有有效尺寸（调用方退回本地软件玻璃缓存）。
     */
    static Bitmap cropFor(View host, int w, int h, int pad) {
        WorkbenchLayout r = root;
        if (host == null || r == null || w <= 0 || h <= 0 || pad < 0) return null;
        if (!host.isAttachedToWindow() || !r.isAttachedToWindow()) return null;
        Bitmap b = ensureBase();
        if (b == null || b.isRecycled()) return null;
        int[] hostLoc = new int[2];
        int[] rootLoc = new int[2];
        host.getLocationOnScreen(hostLoc);
        r.getLocationOnScreen(rootLoc);
        float vx = hostLoc[0] - rootLoc[0];
        float vy = hostLoc[1] - rootLoc[1];
        if (hostLoc[0] == 0 && hostLoc[1] == 0) return null;
        int rw = baseW, rh = baseH;
        int bw = b.getWidth(), bh = b.getHeight();
        int cw = w + pad * 2, ch = h + pad * 2;
        Bitmap crop = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(crop);
        c.drawColor(baseDark ? 0xFF0A0B0E : 0xFFF4F6FA);
        Matrix m = new Matrix();
        // base 像素 = root 像素 * BASE_SCALE；crop 像素 = root 像素 - 控件位置 + pad
        m.setScale(rw / (float) bw, rh / (float) bh);
        m.postTranslate(pad - vx, pad - vy);
        c.drawBitmap(b, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        return crop;
    }
}
