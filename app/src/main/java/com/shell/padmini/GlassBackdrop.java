package com.shell.padmini;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.view.View;

/**
 * AGSL 玻璃的底层折射/模糊采样源：把工作台背景（含底部环境色晕）与中央舞台以 1/3 分辨率预渲染成静态底图，
 * 再按每个玻璃控件在根布局中的位置裁出带安全边距的小图，避免为每个按钮创建全屏大图。
 * 只包含工作台背景（渐变 + 径向光 + 点阵），不包含按钮/文字，避免折射截图把自己的内容叠进去。
 */
final class GlassBackdrop {
    private static final float BASE_SCALE = 1f / 3f;

    private static WorkbenchLayout root;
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
        base = b;
        baseW = rw;
        baseH = rh;
        baseDark = dark;
        version++;
        return base;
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
