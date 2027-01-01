package com.shell.padmini;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import java.util.Locale;

/**
 * 套壳合成核心：把截图放进透明屏壳，输出带留白底色的成品图。
 * 支持 6 种可选机型：0 = OPPO Pad mini（默认）、1 = Xiaomi 17、2 = Xiaomi 18 Pro、3 = Xiaomi 15 Ultra、4 = vivo S30 Pro mini、5 = Xiaomi Pad 7 Ultra；
 * 另有内部机型 6 = Xiaomi 18 Pro 背屏，不占菜单选项，按设备机型与截图比例自动识别切换。
 * MainActivity（手动选图/预览）与 ShareRelayActivity（外部分享静默套壳）共用，
 * 机型选择持久化在 SharedPreferences，外部分享时与 App 内选择保持一致。
 */
public class ShellComposer {

    public static final int MODEL_PAD = 0;
    public static final int MODEL_MI17 = 1;
    public static final int MODEL_MI18P = 2;
    public static final int MODEL_MI15U = 3;
    public static final int MODEL_VIVO = 4;
    public static final int MODEL_PAD7U = 5;
    /** 18 Pro 背屏为自动识别内部机型，不占用菜单选项：用户可选机型仍为 0~5。 */
    public static final int MODEL_MI18P_BACK = 6;
    public static final int MODEL_COUNT = 6;
    private static final int MODEL_TOTAL = 7;
    public static final String[] MODEL_NAMES = {"OPPO Pad mini", "Xiaomi 17", "Xiaomi 18 Pro", "Xiaomi 15 Ultra", "vivo S30 Pro mini", "Xiaomi Pad 7 Ultra"};
    /** 留白模式：自动取输入截图的边缘主色并做色彩延伸（默认）。 */
    public static final int BG_AUTO = 0;

    private static final String PREF = "shell_prefs";
    private static final String KEY_MODEL = "model";
    private static final String KEY_LAST_PHONE = "last_phone";
    private static final String KEY_QUICK_WECHAT = "quick_wechat_share";

    // 各机型屏幕显示区宽高比（长边/短边），用于按输入截屏比例自动匹配机型
    private static final double RATIO_PAD = 2520.0 / 1680.0;   // OPPO Pad mini = 1.5（真机 1680×2520，3:2）
    private static final double RATIO_MI17 = 2656.0 / 1220.0;  // Xiaomi 17 ≈ 2.177（真机 1220×2656）
    private static final double RATIO_MI18P = 2436.0 / 1120.0;  // Xiaomi 18 Pro = 2.175（真机 1120×2436）
    private static final double RATIO_MI15U = 3200.0 / 1440.0;   // Xiaomi 15 Ultra ≈ 2.222（1440×3200）
    private static final double RATIO_VIVO = 2640.0 / 1216.0;   // vivo S30 Pro mini ≈ 2.171（2640×1216）
    private static final double RATIO_MI18P_BACK = 909.0 / 596.0; // Xiaomi 18 Pro 背屏 ≈ 1.525（909×596，横向背屏）

    // OPPO Pad Mini：输出画布四周留白（像素）
    public static final int MARGIN = 205;
    // 竖屏壳 1400x2048，屏幕显示区 L,T,R,B（flood fill 精确提取，含圆角）
    // 屏幕孔 1296×1940（1.4969）相对真机 3:2 略宽；PAD 在合成时改用精确铺满屏幕孔的矩阵（见 padFitMatrix），
    // 不再 cover 居中裁剪，避免上下各裁 2 壳像素导致状态栏上移，也无需改动壳素材
    public static final int[] PORT = {52, 54, 1347, 1993};
    // 横屏壳 2048x1400（镜头在左侧），屏幕显示区 L,T,R,B
    public static final int[] LAND = {54, 52, 1993, 1347};

    // Xiaomi Pad 7 Ultra 新正面模板重制（1262x857 原图直出，不缩放不重采样）：
    // 横屏 1262x857（刘海在顶部居中）、竖屏 857x1262（刘海在右侧长边居中），屏幕透明孔 1230x824（3:2≈3200×2136）
    private static final int[] PAD7U_LAND = {16, 18, 1245, 841};
    private static final int[] PAD7U_PORT = {15, 16, 838, 1245};
    private static final int PAD7U_MARGIN = 130;

    // 小米17 新正面透明模板重制：1305x2730，屏幕显示区（含圆角 AA），留白 192
    private static final int[] MI17_RECT = {37, 36, 1256, 2692};
    private static final int MI17_MARGIN = 192;
    // Xiaomi 18 Pro 透明壳（新官方渲染图重制）：1424x2960，屏幕透明显示区（含圆角 AA），留白 209
    // 改用透明孔真实边界 1316×2862（0.45981≈真机 1120×2436 的 0.45977），cover 纵向仅约 0.3 壳像素、不再上移状态栏；
    // 原 {52,46,1370,2910} 为 1319×2865（0.46038），上下各多裁约 1.9 壳像素（约 1.6px 截图）
    private static final int[] MI18P_RECT = {53, 47, 1368, 2908};
    private static final int MI18P_MARGIN = 209;
    // Xiaomi 18 Pro 背屏透明壳（用户上传白色背面+背屏母图原样重制，1:1 正方形画幅、背屏+Logo 视觉区块居中、底部齐平、不补全）：1208x1251，
    // 背屏显示孔 909x596，两颗摄像头压在屏幕左侧（壳层保留为不透明模组，合成时屏幕蒙版整块铺满再叠壳）
    private static final int[] MI18P_BACK_RECT = {152, 120, 1060, 715};
    private static final float[] MI18P_BACK_SCR = {152.0f, 120.0f, 1061.0f, 716.0f, 86.0f};
    // 左右留白 180；顶部留白由 W - SH 推导（1x 时 1568 - 1251 = 317），底部 0：
    // 输出 1568×1568 正方形，底部齐平；母图 y=827（模组顶边）~1737（闪光灯底边）的视觉区块中心映射到画布正中（背屏整体较画布中心上提 49px，横向另偏移 -2px 校正素材中线）
    private static final int MI18P_BACK_MARGIN = 180;
    // Xiaomi 15 Ultra 新 1544x3301 透明底模板重制（黑/白留白共用同一张透明壳），屏幕显示区，留白 234
    // 透明孔 bbox 1438×3197（0.44980≈真机 1440×3200 的 0.45），cover 纵向零裁剪、仅横向裁约 0.3px
    private static final int[] MI15U_RECT = {47, 48, 1484, 3244};
    private static final int MI15U_MARGIN = 234;
    // vivo S30 Pro mini 薄荷青透明壳：1750x3542，屏幕显示区（含圆角 AA），留白 250
    // RECT 宽高比与真机 1216x2640 保持一致（1541x3346≈0.46055），避免 cover 居中裁剪把状态栏上移；
    // 原 {96,86,1651,3445} 为 1556x3360（0.4631），上下各多裁约 9px 壳像素导致套壳状态栏偏高
    private static final int[] VIVO_RECT = {104, 93, 1644, 3438};
    private static final int VIVO_MARGIN = 250;

    // 手机壳屏幕透明显示区的精确圆角矩形（壳像素连续坐标：左、上、右、下、圆角半径），
    // 由 make_xiaomi_shells.py 生成壳时的同一套 SDF 几何（SCREEN_EXPAND=1.3，2x 放大）导出。
    // 用于在合成时额外做硬圆角裁剪兜底，保证直角截图的四角绝不会露出机身 R 角。
    private static final float[] MI17_SCR = {37.4f, 36.8f, 1255.8f, 2692.3f, 192.0f};
    private static final float[] MI18P_SCR = {53.0f, 47.0f, 1369.0f, 2909.0f, 206.6f};
    // Xiaomi 15 Ultra 屏幕解析圆角矩形（新模板按 50% 亮度边界拟合，与生成壳的 SDF 圆角一致）
    private static final float[] MI15U_SCR = {47.49f, 48.29f, 1484.44f, 3244.21f, 146.62f};
    // vivo S30 Pro mini 屏幕解析圆角矩形
    private static final float[] VIVO_SCR = {104.17f, 93.66f, 1644.13f, 3437.85f, 192.34f};
    // 18 Pro 背屏外接显示区（909×596，圆角按孔内缘拟合；合成时用略小圆角蒙版垫到黑边下方）
    private static final float[] MI18P_BACK_SCR_MASK = {152.0f, 120.0f, 1061.0f, 716.0f, 86.0f};

    /**
     * 启动时按当前设备自动识别机型：
     * 1) 优先匹配官方设备型号/产品代号（vivo V2465A、OPPO Pad Mini OPD2515/2516、Xiaomi 17/18 Pro/15 Ultra）；
     * 2) 再用物理屏幕分辨率兜底（vivo S30 Pro mini 与 Xiaomi 18 Pro 比例几乎相同，需靠分辨率区分）；
     * 3) 最后按屏幕长宽比兜底；无法判断时返回 -1，保持已保存的机型选择。
     */
    public static int detectDeviceModel(Context ctx) {
        String manu = String.valueOf(Build.MANUFACTURER).toLowerCase(Locale.US);
        String model = String.valueOf(Build.MODEL).toLowerCase(Locale.US);
        String device = String.valueOf(Build.DEVICE).toLowerCase(Locale.US);
        String product = String.valueOf(Build.PRODUCT).toLowerCase(Locale.US);
        String name = model + " " + device + " " + product;
        if (name.contains("v2465a") || name.contains("s30 pro mini") || name.contains("s30promini")
                || (manu.contains("vivo") && model.contains("v2465"))) {
            return MODEL_VIVO;
        }
        if (model.startsWith("opd2515") || model.startsWith("opd2516")
                || model.contains("oppo pad mini")) {
            return MODEL_PAD;
        }
        if (model.startsWith("25032rp42c") || model.contains("pad 7 ultra")
                || model.contains("pad7 ultra") || model.contains("pad7ultra")) {
            return MODEL_PAD7U;
        }
        if (model.startsWith("25113pn0") || device.contains("pudding")
                || model.contains("xiaomi 17")) {
            return MODEL_MI17;
        }
        if (model.startsWith("2609bpn61") || model.equals("m154ff") || model.equals("m610bb")
                || model.equals("m962fa") || model.contains("xiaomi 18 pro")) {
            return MODEL_MI18P;
        }
        if (model.startsWith("25010pn30") || model.startsWith("25019pnf3")
                || device.contains("xuanyuan") || model.contains("xiaomi 15 ultra")) {
            return MODEL_MI15U;
        }

        int w = 0, h = 0;
        try {
            DisplayMetrics dm = new DisplayMetrics();
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.getDefaultDisplay().getRealMetrics(dm);
            w = dm.widthPixels;
            h = dm.heightPixels;
        } catch (Throwable ignored) { }
        if (w <= 0 || h <= 0) {
            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            w = dm.widthPixels;
            h = dm.heightPixels;
        }
        int lo = Math.min(w, h), hi = Math.max(w, h);
        if (lo == 1680 && hi == 2520) return MODEL_PAD;
        if (lo == 2136 && hi == 3200) return MODEL_PAD7U;
        if (lo == 1220 && hi == 2656) return MODEL_MI17;
        if (lo == 1120 && hi == 2436) return MODEL_MI18P;
        if (lo == 1440 && hi == 3200) return MODEL_MI15U;
        if (lo == 1216 && hi == 2640) return MODEL_VIVO;

        if (lo <= 0) return -1;
        double r = (double) hi / (double) lo;
        if (r < 1.75) return MODEL_PAD;
        double[] ratios = {RATIO_MI17, RATIO_MI18P, RATIO_MI15U, RATIO_VIVO};
        int[] ids = {MODEL_MI17, MODEL_MI18P, MODEL_MI15U, MODEL_VIVO};
        int best = -1;
        double bestD = 1e9;
        for (int i = 0; i < ratios.length; i++) {
            double d = Math.abs(r - ratios[i]) / ratios[i];
            if (d < bestD) {
                bestD = d;
                best = ids[i];
            }
        }
        return bestD <= 0.035 ? best : -1;
    }

    /** 当前设备是否为 Xiaomi 18 Pro（用于背屏截图识别的机型加权，不改变正面壳的设备识别结果）。 */
    private static boolean isXiaomi18ProDevice() {
        String model = String.valueOf(Build.MODEL).toLowerCase(Locale.US);
        String device = String.valueOf(Build.DEVICE).toLowerCase(Locale.US);
        String product = String.valueOf(Build.PRODUCT).toLowerCase(Locale.US);
        String name = model + " " + device + " " + product;
        return model.startsWith("2609bpn61") || model.equals("m154ff") || model.equals("m610bb")
                || model.equals("m962fa") || name.contains("xiaomi 18 pro");
    }

    public static int getModel(Context ctx) {
        int id = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_MODEL, MODEL_PAD);
        return (id >= 0 && id < MODEL_TOTAL) ? id : MODEL_PAD;
    }

    /** 界面机型文案：18 Pro 背屏为自动识别内部机型，不新增菜单选项，界面仍显示 Xiaomi 18 Pro。 */
    public static String modelDisplayName(int id) {
        if (id == MODEL_MI18P_BACK) return MODEL_NAMES[MODEL_MI18P];
        return (id >= 0 && id < MODEL_NAMES.length) ? MODEL_NAMES[id] : MODEL_NAMES[0];
    }

    /** 接收到外部输入图片套壳后，是否直接拉起微信好友分享页；默认开启，关闭则走系统分享。 */
    public static boolean isQuickWeChatShare(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getBoolean(KEY_QUICK_WECHAT, false);   // 默认关闭；用户手动开启后写入偏好并保留
    }

    public static void setQuickWeChatShare(Context ctx, boolean enabled) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_QUICK_WECHAT, enabled).apply();
    }

    public static void setModel(Context ctx, int id) {
        if (id < 0 || id >= MODEL_TOTAL) return;
        android.content.SharedPreferences.Editor e = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit();
        e.putInt(KEY_MODEL, id);
        if (id != MODEL_PAD && id != MODEL_PAD7U && id != MODEL_MI18P_BACK) {
            e.putInt(KEY_LAST_PHONE, id);
        }
        e.apply();
    }

    /**
     * 根据输入截屏比例自动适配机型并写入选择（返回自动选中的机型）。
     * 截屏长宽比接近平板 3:2 → 按原生分辨率区分 OPPO Pad mini / Xiaomi Pad 7 Ultra；接近手机 19.5:9 → 手机壳。
     * 手机屏（≈2.17）再按比例相对差自动区分 Xiaomi 17（≈2.179）与 Xiaomi 18 Pro（≈2.172），
     * 并自动切换对应机型素材；比例偏离手机屏时沿用当前/上次手机机型兜底。
     */
    public static int autoPickModel(Context ctx, Bitmap shot) {
        if (shot == null || shot.getWidth() <= 0 || shot.getHeight() <= 0) return getModel(ctx);
        double w = shot.getWidth(), h = shot.getHeight();
        double r = Math.max(w, h) / Math.min(w, h);
        double dPad = Math.abs(r - RATIO_PAD) / RATIO_PAD;
        double d17 = Math.abs(r - RATIO_MI17) / RATIO_MI17;
        double d18 = Math.abs(r - RATIO_MI18P) / RATIO_MI18P;
        double d15 = Math.abs(r - RATIO_MI15U) / RATIO_MI15U;
        double dv = Math.abs(r - RATIO_VIVO) / RATIO_VIVO;
        double dBack = Math.abs(r - RATIO_MI18P_BACK) / RATIO_MI18P_BACK;
        double dPhone = Math.min(Math.min(d17, Math.min(d18, d15)), dv);
        int lo0 = (int) Math.min(w, h), hi0 = (int) Math.max(w, h);
        boolean exactPadRes = (lo0 == 2136 && hi0 == 3200) || (lo0 == 1680 && hi0 == 2520);
        // 背屏是横向大屏（≈1.525），会与 3:2 平板很接近：原生平板分辨率优先判平板；
        // 其余接近背屏比例的横向截图判 18 Pro 背屏；若当前设备本身是 18 Pro，则放宽到 1.33~1.72 便于识别裁切/分享图。
        boolean nearPadRatio = dPad <= 0.006;
        boolean backShot = (w >= h) && !exactPadRes
                && (dBack <= 0.007 || (isXiaomi18ProDevice() && !nearPadRatio
                && r >= 1.33 && r <= 1.72));
        int picked;
        if (backShot) {
            picked = MODEL_MI18P_BACK;
        } else if (dPad <= dPhone) {
            // 两款平板均为 3:2，仅能靠原生分辨率精确区分；非常规 3:2 截图沿用用户当前/已选的平板型号。
            int lo = (int) Math.min(w, h), hi = (int) Math.max(w, h);
            if (lo == 2136 && hi == 3200) {
                picked = MODEL_PAD7U;
            } else if (lo == 1680 && hi == 2520) {
                picked = MODEL_PAD;
            } else {
                int cur = getModel(ctx);
                picked = (cur == MODEL_PAD || cur == MODEL_PAD7U) ? cur : MODEL_PAD;
            }
        } else {
            // 手机屏：按截图长宽比与三款手机屏比例的相对差，自动识别 Xiaomi 17 / Xiaomi 18 Pro / Xiaomi 15 Ultra，
            // 自动切换对应的机型素材与角标；比例明显不属于手机屏时沿用当前/上次手机机型兜底。
            if (Math.min(Math.min(d15, Math.min(d17, d18)), dv) <= 0.035) {
                if (dv <= d17 && dv <= d18 && dv <= d15) picked = MODEL_VIVO;
                else if (d15 <= d17 && d15 <= d18) picked = MODEL_MI15U;
                else picked = d17 <= d18 ? MODEL_MI17 : MODEL_MI18P;
            } else {
                int cur = getModel(ctx);
                if (cur != MODEL_PAD && cur != MODEL_PAD7U && cur != MODEL_MI18P_BACK) {
                    picked = cur;
                } else {
                    int last = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                            .getInt(KEY_LAST_PHONE, MODEL_MI17);
                    picked = (last == MODEL_MI17 || last == MODEL_MI18P
                            || last == MODEL_MI15U || last == MODEL_VIVO)
                            ? last : MODEL_MI17;
                }
            }
        }
        if (picked != getModel(ctx)) setModel(ctx, picked);
        return picked;
    }

    /** 一次合成同时得到：带留白底色的导出成品图 + 透明底预览图（工作台悬浮显示用）。 */
    public static final class ComposeOutput {
        public final Bitmap export;
        public final Bitmap preview;

        ComposeOutput(Bitmap export, Bitmap preview) {
            this.export = export;
            this.preview = preview;
        }
    }

    public static Bitmap compose(Context ctx, Bitmap shot, int bgColor) {
        boolean auto = (bgColor == BG_AUTO);
        AmbientPalette palette = auto ? sampleAmbientPalette(shot) : null;
        boolean whiteShell = auto
                ? luminance(palette.base) >= 105f
                : bgColor == 0xFFFFFFFF;
        Bitmap device = renderDeviceLayer(ctx, shot, whiteShell);
        if (device == null) return null;
        Bitmap out = buryInBackground(device, auto, palette, bgColor, true);
        device.recycle();
        return out;
    }

    /**
     * App 内预览用：一次合成同时返回完整导出图（保留当前留白模式：彩色取色延伸/纯白/纯黑）
     * 和同画面缩小预览图，保证预览与最终保存/分享结果完全一致。
     * 预览舞台由 MockupPreviewView 以圆角卡片 + 细腻描边 + 投影呈现，不再是生硬直角白块。
     */
    public static ComposeOutput composeOutputs(Context ctx, Bitmap shot, int bgColor) {
        boolean auto = (bgColor == BG_AUTO);
        AmbientPalette palette = auto ? sampleAmbientPalette(shot) : null;
        boolean whiteShell = auto
                ? luminance(palette.base) >= 105f
                : bgColor == 0xFFFFFFFF;
        Bitmap device = renderDeviceLayer(ctx, shot, whiteShell);
        if (device == null) return null;
        Bitmap out = buryInBackground(device, auto, palette, bgColor, true);
        device.recycle();
        Bitmap preview = downscalePreview(out);
        return new ComposeOutput(out, preview);
    }

    private static Bitmap buryInBackground(Bitmap device, boolean auto,
                                           AmbientPalette palette, int bgColor,
                                           boolean deviceShadow) {
        int W = device.getWidth(), H = device.getHeight();
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        if (auto) drawAmbientBackdrop(c, W, H, palette);
        else c.drawColor(bgColor);
        // 全机型机身（OPPO Pad mini / 小米 / vivo）：由机身透明轮廓生成宽扩散环境投影，
        // 约 18% 黑、略向下偏移，拉开「底板 → 悬浮设备」两层纵深
        if (deviceShadow) {
            Bitmap shadow = makeDeviceShadow(device, 0.18f);
            if (shadow != null) {
                float dy = Math.max(6f, W * 0.0085f);
                Paint sp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
                c.drawBitmap(shadow, null, new RectF(0, dy, W, H + dy), sp);
                shadow.recycle();
            }
        }
        Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        c.drawBitmap(device, 0, 0, filter);
        return out;
    }

    /**
     * 由设备透明底图层的 alpha 轮廓生成柔和投影：缩到 1/4 分辨率后做 3 遍可分离盒式模糊
     * （近似高斯），再从轮廓边缘宽扩散衰减；返回带黑色阴影 alpha 的小尺寸遮罩位图。
     */
    private static Bitmap makeDeviceShadow(Bitmap device, float strength) {
        int W = device.getWidth(), H = device.getHeight();
        if (W < 16 || H < 16) return null;
        final int SS = 4;
        int sw = Math.max(2, Math.round(W / (float) SS));
        int sh = Math.max(2, Math.round(H / (float) SS));
        Bitmap small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(small);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        sc.drawBitmap(device, null, new Rect(0, 0, sw, sh), p);
        int n = sw * sh;
        int[] pix = new int[n];
        small.getPixels(pix, 0, sw, 0, 0, sw, sh);
        small.recycle();
        float[] a = new float[n], tmp = new float[n];
        for (int i = 0; i < n; i++) a[i] = ((pix[i] >>> 24) & 0xFF) / 255f;
        int radius = Math.max(3, Math.round(W / 300f));
        for (int pass = 0; pass < 3; pass++) {
            boxBlurH(a, tmp, sw, sh, radius);
            boxBlurV(tmp, a, sw, sh, radius);
        }
        int[] outPix = new int[n];
        for (int i = 0; i < n; i++) {
            int al = Math.min(255, Math.round(a[i] * strength * 255f));
            outPix[i] = al == 0 ? 0 : (al << 24);   // 纯黑投影，仅保留柔和 alpha
        }
        Bitmap shadow = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        shadow.setPixels(outPix, 0, sw, 0, 0, sw, sh);
        return shadow;
    }

    private static void boxBlurH(float[] src, float[] dst, int w, int h, int r) {
        float inv = 1f / (2 * r + 1);
        for (int y = 0; y < h; y++) {
            int row = y * w;
            float sum = 0f;
            for (int i = -r; i <= r; i++) {
                int x = i < 0 ? 0 : (i >= w ? w - 1 : i);
                sum += src[row + x];
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = sum * inv;
                int add = x + r + 1; if (add >= w) add = w - 1;
                int rem = x - r; if (rem < 0) rem = 0;
                sum += src[row + add] - src[row + rem];
            }
        }
    }

    private static void boxBlurV(float[] src, float[] dst, int w, int h, int r) {
        float inv = 1f / (2 * r + 1);
        for (int x = 0; x < w; x++) {
            float sum = 0f;
            for (int i = -r; i <= r; i++) {
                int y = i < 0 ? 0 : (i >= h ? h - 1 : i);
                sum += src[y * w + x];
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = sum * inv;
                int add = y + r + 1; if (add >= h) add = h - 1;
                int rem = y - r; if (rem < 0) rem = 0;
                sum += src[add * w + x] - src[rem * w + x];
            }
        }
    }

    /** 预览舞台显示尺寸够用即可，避免把整张 3000+ 像素成品图常驻内存。 */
    private static Bitmap downscalePreview(Bitmap full) {
        int w = full.getWidth(), h = full.getHeight();
        int max = Math.max(w, h);
        final int LIMIT = 2200;
        if (max <= LIMIT) return full;
        float s = (float) LIMIT / max;
        int nw = Math.max(1, Math.round(w * s));
        int nh = Math.max(1, Math.round(h * s));
        return Bitmap.createScaledBitmap(full, nw, nh, true);
    }

    /** 生成透明底的机身+截图合成层（机身外 alpha=0），供导出图垫背景和预览悬浮共用。 */
    private static Bitmap renderDeviceLayer(Context ctx, Bitmap shot, boolean whiteShell) {
        int model = getModel(ctx);
        boolean isBack = (model == MODEL_MI18P_BACK);
        // 背屏壳本身是竖置手机（屏幕横向长在机身上），无论截图横竖都不旋转机身
        boolean land = !isBack && shot.getWidth() >= shot.getHeight();

        boolean isPad = (model == MODEL_PAD || model == MODEL_PAD7U);
        int shellRes;
        int[] rect;
        int margin;
        if (model == MODEL_MI18P_BACK) {
            shellRes = R.drawable.shell_xiaomi18pro_back;
            rect = MI18P_BACK_RECT;
            margin = MI18P_BACK_MARGIN;
        } else if (model == MODEL_PAD) {
            shellRes = land ? R.drawable.shell_land : R.drawable.shell_portrait;
            rect = land ? LAND : PORT;
            margin = MARGIN;
        } else if (model == MODEL_PAD7U) {
            shellRes = land ? R.drawable.shell_xiaomi_pad7ultra_land
                    : R.drawable.shell_xiaomi_pad7ultra_portrait;
            rect = land ? PAD7U_LAND : PAD7U_PORT;
            margin = PAD7U_MARGIN;
        } else {
            boolean white = whiteShell;
            if (model == MODEL_MI17) {
                // Xiaomi 17 新透明模板黑/白留白共用同一张壳（透明外背景，两种底色下边缘都干净）
                shellRes = white
                        ? R.drawable.shell_xiaomi17_white : R.drawable.shell_xiaomi17;
                rect = MI17_RECT;
                margin = MI17_MARGIN;
            } else if (model == MODEL_MI15U) {
                // Xiaomi 15 Ultra 新透明底模板重制：黑/白留白共用同一张透明壳（同坐标系、位置大小一致）
                shellRes = white
                        ? R.drawable.shell_xiaomi15ultra_white : R.drawable.shell_xiaomi15ultra;
                rect = MI15U_RECT;
                margin = MI15U_MARGIN;
            } else if (model == MODEL_VIVO) {
                // vivo S30 Pro mini 薄荷青透明壳，黑/白留白共用同一张（半透明中框两种底色下都自然）
                shellRes = R.drawable.shell_vivo_s30promini;
                rect = VIVO_RECT;
                margin = VIVO_MARGIN;
            } else if (model == MODEL_MI18P) {
                // Xiaomi 18 Pro 区分黑色/白色留白专用壳（同一坐标系与屏幕矩形）：
                // 黑色留白用黑底官方渲染图重制的银框壳，白色留白继续使用白底渲染图壳
                shellRes = white
                        ? R.drawable.shell_xiaomi18pro_white : R.drawable.shell_xiaomi18pro;
                rect = MI18P_RECT;
                margin = MI18P_MARGIN;
            } else {
                shellRes = R.drawable.shell_xiaomi18pro;
                rect = MI18P_RECT;
                margin = MI18P_MARGIN;
            }
        }

        // 手机壳屏幕圆角矩形（连续坐标），横屏时随壳一起逆时针旋转 90°
        float[] scr = null;
        if (model == MODEL_MI17) scr = MI17_SCR.clone();
        else if (model == MODEL_MI18P) scr = MI18P_SCR.clone();
        else if (model == MODEL_MI15U) scr = MI15U_SCR.clone();
        else if (model == MODEL_VIVO) scr = VIVO_SCR.clone();
        else if (model == MODEL_MI18P_BACK) scr = MI18P_BACK_SCR_MASK.clone();

        Bitmap shell = BitmapFactory.decodeResource(ctx.getResources(), shellRes);
        if (shell == null) return null;
        if (!isPad && land) {
            // 手机壳只有竖屏素材：横屏截图时按 Pad mini 逻辑把壳逆时针转 90°（镜头在左，按键朝上）
            int oldW = shell.getWidth();
            Matrix rm = new Matrix();
            rm.postRotate(-90);
            Bitmap rot = Bitmap.createBitmap(shell, 0, 0, oldW, shell.getHeight(), rm, true);
            shell.recycle();
            shell = rot;
            // 逆时针旋转坐标映射：(x, y) -> (y, oldW-1-x)
            rect = new int[]{rect[1], oldW - 1 - rect[2], rect[3], oldW - 1 - rect[0]};
            float sL = scr[0], sT = scr[1], sR = scr[2], sB = scr[3];
            scr = new float[]{sT, oldW - sR, sB, oldW - sL, scr[4]};
        }

        // 导出按输入截图原始分辨率放大壳与画布：模板像素尺寸较小（如 Pad 7 Ultra 1262×857），
        // 若固定 1x 输出会把 3200×2136 截图缩到约一半再被系统放大，文字发虚。
        // 这里让屏幕区域至少达到输入截图像素尺寸（1:1 或轻度放大），壳与留白同步放大；
        // 最小 1x，最大 2.8x 防止超大图占用过多内存。
        int baseSw = rect[2] - rect[0] + 1;
        int baseSh = rect[3] - rect[1] + 1;
        float renderScale = Math.max(1f, Math.max(shot.getWidth() / (float) baseSw,
                shot.getHeight() / (float) baseSh));
        if (renderScale > 2.8f) renderScale = 2.8f;
        if (renderScale > 1.001f) {
            int SW0 = shell.getWidth(), SH0 = shell.getHeight();
            int SWs = Math.round(SW0 * renderScale);
            int SHs = Math.round(SH0 * renderScale);
            Bitmap hi = Bitmap.createScaledBitmap(shell, Math.max(1, SWs), Math.max(1, SHs), true);
            if (hi != null && hi != shell) {
                shell.recycle();
                shell = hi;
            }
            int newSw = shell.getWidth(), newSh = shell.getHeight();
            rect = new int[]{
                    Math.max(0, Math.round(rect[0] * renderScale)),
                    Math.max(0, Math.round(rect[1] * renderScale)),
                    Math.min(newSw - 1, Math.round(rect[2] * renderScale)),
                    Math.min(newSh - 1, Math.round(rect[3] * renderScale))};
            margin = Math.round(margin * renderScale);
            if (scr != null) {
                scr = new float[]{scr[0] * renderScale, scr[1] * renderScale,
                        scr[2] * renderScale, scr[3] * renderScale, scr[4] * renderScale};
            }
        }

        int SW = shell.getWidth();
        int SH = shell.getHeight();
        int left = rect[0], top = rect[1], right = rect[2], bottom = rect[3];
        int sw = right - left + 1, sh = bottom - top + 1;
        // Pad 7 Ultra 高倍放大后，壳屏幕孔边缘的抗锯齿过渡带会向矩形外扩约 3~5px；
        // 原来屏幕位图只铺到 rect 边界，外侧半透明黑边下方没有截图、只有透明画布，
        // 白留白导出时透出白底，形成黑边内侧的白边（横竖屏都有）。
        // 这里仅对 Pad 7 Ultra 将屏幕层与蒙版向四周外扩 pad，并用边缘钳位截图垫满机身黑边下方。
        int pad = (model == MODEL_PAD7U) ? Math.max(8, (int) Math.ceil(renderScale * 4f)) : 0;
        int maskW = sw + pad * 2, maskH = sh + pad * 2;

        // 透明底设备画布：机身四周保留与导出图相同的透明留白，便于预览留出呼吸感；
        // 18 Pro 背屏底部留白为 0，顶部留白由 W - SH 推导，保证 1:1 正方形、底部齐平且背屏中心居中
        int W = SW + margin * 2;
        int topMargin;
        int H;
        int shellDx;
        if (isBack) {
            topMargin = W - SH;
            H = W;
            shellDx = -Math.round(2f * (SW / 1208f));
        } else {
            topMargin = margin;
            H = SH + margin * 2;
            shellDx = 0;
        }
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);

        Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

        // 从壳透明通道提取屏幕蒙版（含抗锯齿），确保截图圆角与机身屏幕逐像素一致
        int[] sp = new int[SW * SH];
        shell.getPixels(sp, 0, SW, 0, 0, SW, SH);
        int[] mp = new int[maskW * maskH];
        if (isPad) {
            if (model == MODEL_PAD7U) {
                // Pad 7 Ultra：从屏幕中心对壳 alpha<255 区域做扫描线洪泛，
                // 只取「屏幕透明孔 + 内侧抗锯齿边缘」这一连通域作为不透明蒙版：
                // 1) 屏幕孔内与内侧 AA 全不透明，壳层自身 R 角/黑边叠在上面，不再透出白底；
                // 2) 外扩区里机身轮廓外的透明角与屏幕孔不连通，蒙版保持 0，
                //    不会把截图方角画到素材机身 R 角之外。
                byte[] hole = new byte[maskW * maskH];
                int[] stack = new int[4096];
                int topIdx = 0;
                int startLocalX = pad + sw / 2, startLocalY = pad + sh / 2;
                if (topIdx == stack.length) stack = java.util.Arrays.copyOf(stack, stack.length * 2);
                stack[topIdx++] = startLocalY * maskW + startLocalX;
                while (topIdx > 0) {
                    int idx = stack[--topIdx];
                    if (hole[idx] != 0) continue;
                    int y = idx / maskW, x = idx - y * maskW;
                    if (!pad7uHoleFree(sp, SW, SH, left - pad + x, top - pad + y)) continue;
                    int lx = x;
                    while (lx > 0 && hole[y * maskW + lx - 1] == 0
                            && pad7uHoleFree(sp, SW, SH, left - pad + lx - 1, top - pad + y)) lx--;
                    int rx = x;
                    while (rx < maskW - 1 && hole[y * maskW + rx + 1] == 0
                            && pad7uHoleFree(sp, SW, SH, left - pad + rx + 1, top - pad + y)) rx++;
                    for (int i = lx; i <= rx; i++) hole[y * maskW + i] = 1;
                    for (int dir = -1; dir <= 1; dir += 2) {
                        int ny = y + dir;
                        if (ny < 0 || ny >= maskH) continue;
                        int i = lx;
                        while (i <= rx) {
                            while (i <= rx && (hole[ny * maskW + i] != 0
                                    || !pad7uHoleFree(sp, SW, SH, left - pad + i, top - pad + ny))) i++;
                            if (i > rx) break;
                            if (topIdx == stack.length) {
                                stack = java.util.Arrays.copyOf(stack, stack.length * 2);
                            }
                            stack[topIdx++] = ny * maskW + i;
                            while (i <= rx && hole[ny * maskW + i] == 0
                                    && pad7uHoleFree(sp, SW, SH, left - pad + i, top - pad + ny)) i++;
                        }
                    }
                }
                for (int i = 0; i < hole.length; i++) {
                    mp[i] = hole[i] != 0 ? 0xFF000000 : 0;
                }
            } else {
                // 其他平板维持原逻辑：整块 rect 直接取 255-alpha
                for (int y = 0; y < maskH; y++) {
                    int sy = top - pad + y;
                    for (int x = 0; x < maskW; x++) {
                        int sx = left - pad + x;
                        int alpha = (sx >= 0 && sx < SW && sy >= 0 && sy < SH)
                                ? (sp[sy * SW + sx] >>> 24) : 255;
                        mp[y * maskW + x] = (255 - alpha) << 24;
                    }
                }
            }
        } else if ((land && scr != null) || isBack) {
            // 横屏手机壳（竖屏壳逆时针转 90°，前置摄像头贴近左侧黑边）；18 Pro 背屏同理：
            // 逐行透明段长度阈值会把「黑边到摄像头」之间的短透明段误当成机身外而丢弃，
            // 导致该处缺蒙版、底色黑/白块从黑边一直延伸到摄像头。
            // 横屏直接按解析屏幕圆角矩形光栅化整块蒙版（摄像头区域也铺满截图，
            // 壳层自身的摄像头会完整盖在上面），彻底消除缺口与色块。
        } else {
            // 手机壳圆角大：屏幕外接矩形的四角落在机身轮廓之外（alpha=0），
            // 若整块 rect 取 255-alpha 会把截图漏出机身外。逐行只取足够长的透明连续段
            // （屏幕本身；挖孔镜头那一行会被分成左右两段，都保留），四角透明留空不画。
            int minRun = sw / 4;
            for (int y = 0; y < sh; y++) {
                int row = (top + y) * SW + left;
                int x = 0;
                while (x < sw) {
                    int alpha = sp[row + x] >>> 24;
                    if (alpha >= 255) { x++; continue; }
                    int start = x;
                    while (x < sw && (sp[row + x] >>> 24) < 255) x++;
                    if (x - start >= minRun) {
                        // 屏幕区（含挖孔镜头外圈 AA 过渡带）蒙版恒为不透明：
                        // 若按 255-shellAlpha 衰减，镜头/屏幕边缘半透明像素会把留白底色透出来，
                        // 白底时镜头边缘发灰变“小”、黑底时融入黑底变“大”。
                        // 改为不衰减后，壳层自身 alpha 与截图做标准叠合，黑白底色下镜头大小完全一致。
                        for (int k = start; k < x; k++) {
                            mp[y * sw + k] = 0xFF000000;
                        }
                    }
                }
            }
        }
        // Pad 7 Ultra（及所有手机）用标准 ARGB_8888 蒙版：ALPHA_8 位图在部分小米/HyperOS ROM 上
        // setPixels/DST_IN 行为异常，蒙版不生效会让截图按直角矩形铺满（Pad 7 Ultra 四角露出图片方角）。
        // OPPO Pad mini 仍维持原有 ALPHA_8 配置，不扩大改动范围。
        Bitmap mask = Bitmap.createBitmap(maskW, maskH,
                (isPad && model != MODEL_PAD7U) ? Bitmap.Config.ALPHA_8 : Bitmap.Config.ARGB_8888);
        if ((!isPad && land && scr != null) || isBack) {
            Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            mPaint.setColor(0xFFFFFFFF);
            Canvas mc = new Canvas(mask);
            mc.drawRoundRect(new RectF(scr[0] - left, scr[1] - top,
                    scr[2] - left, scr[3] - top), scr[4], scr[4], mPaint);
        } else {
            mask.setPixels(mp, 0, maskW, 0, 0, maskW, maskH);
        }

        // 底层：截图 cover 铺满屏幕区，再用蒙版裁成机身屏幕 R 角（截图自身即圆角，无直角残留）
        Bitmap screen = Bitmap.createBitmap(maskW, maskH, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(screen);
        // 平板壳屏幕孔自身为 1296×1940（与真机 3:2 差 0.2%），用精确铺满矩阵保留整张截图并贴合孔的四边；
        // 其余机型屏幕矩形已与真机比例对齐，继续用等比 cover。
        Matrix shotMatrix = isPad ? padFitMatrix(shot, sw, sh) : coverMatrix(shot, sw, sh);
        if (pad > 0) {
            // 截图映射仍严格对齐原 rect；向四周 pad 区域用 CLAMP 延展边缘像素，
            // 垫在壳半透明黑边下方，避免白留白从屏幕孔外侧的 AA 带透出来。
            Matrix sm = new Matrix(shotMatrix);
            sm.postTranslate(pad, pad);
            BitmapShader shader = new BitmapShader(shot, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shader.setLocalMatrix(sm);
            Paint shaderPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            shaderPaint.setShader(shader);
            sc.drawRect(0, 0, maskW, maskH, shaderPaint);
        } else if (scr != null) {
            // 二次保险：先用解析圆角矩形对截图做硬裁剪（外扩 0.8px，不侵入壳透明区，仅兜底四角），
            // 再用壳透明通道蒙版做逐像素抗锯齿裁切，两层叠加确保直角截图的四角不会露出。
            // 注意：Path 坐标是 screen 位图的局部坐标（壳坐标 - left/top），
            // 不能直接用壳像素坐标，否则左侧/顶部会被误裁出一条露底色的白边。
            Path p = new Path();
            RectF rf = new RectF(scr[0] - left - 0.8f, scr[1] - top - 0.8f,
                    scr[2] - left + 0.8f, scr[3] - top + 0.8f);
            p.addRoundRect(rf, scr[4] + 0.8f, scr[4] + 0.8f, Path.Direction.CW);
            sc.save();
            sc.clipPath(p);
            sc.drawBitmap(shot, shotMatrix, filter);
            sc.restore();
        } else {
            sc.drawBitmap(shot, shotMatrix, filter);
        }
        Paint clip = new Paint(Paint.ANTI_ALIAS_FLAG);
        clip.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        sc.drawBitmap(mask, 0, 0, clip);
        c.drawBitmap(screen, margin + shellDx + left - pad, topMargin + top - pad, filter);

        // 上层：透明屏壳（屏幕透明区露出底层图片；机身外保持透明 alpha=0）
        c.drawBitmap(shell, margin + shellDx, topMargin, filter);
        if (model == MODEL_PAD7U) {
            drawPad7UNotchOverlay(c, shell, ctx, land, margin);
        }
        return out;
    }

    private static boolean pad7uHoleFree(int[] sp, int SW, int SH, int sx, int sy) {
        if (sx < 0 || sx >= SW || sy < 0 || sy >= SH) return false;
        return (sp[sy * SW + sx] >>> 24) < 255;
    }

    /**
     * Pad 7 Ultra 刘海去锯齿（不改细节）：按原模板 alpha=0.5 实测轮廓拟合平滑曲线，
     * 仅向外扩 1.3px 以覆盖低分辨率放大后的毛边，用高分辨率抗锯齿路径重绘黑色边界；
     * 随后把原模板刘海内部的镜头、传感器等细节原样贴回（像素级不变）。
     */
    private static void drawPad7UNotchOverlay(Canvas c, Bitmap shell, Context ctx,
                                               boolean land, int margin) {
        float[] pts = {
                554.68f, 10.00f,
                571.38f, 19.05f, 572.46f, 19.70f, 573.42f, 20.42f,
                573.98f, 20.94f, 574.47f, 21.52f, 574.83f, 22.08f,
                575.11f, 22.65f, 575.45f, 23.76f, 575.88f, 26.18f,
                576.18f, 27.35f, 576.61f, 28.46f, 577.25f, 29.58f,
                577.72f, 30.19f, 578.28f, 30.80f, 579.51f, 31.86f,
                581.06f, 32.87f, 582.75f, 33.75f, 584.23f, 34.39f,
                585.61f, 34.92f, 586.90f, 35.37f, 588.01f, 35.65f,
                589.49f, 35.72f, 610.00f, 35.73f, 671.21f, 35.72f,
                672.95f, 35.65f, 674.34f, 35.39f, 675.68f, 34.92f,
                677.31f, 34.28f, 678.52f, 33.75f, 679.81f, 33.09f,
                680.75f, 32.53f, 681.73f, 31.85f, 682.58f, 31.15f,
                683.29f, 30.43f, 683.78f, 29.82f, 684.20f, 29.20f,
                684.60f, 28.45f, 684.90f, 27.71f, 685.27f, 26.41f,
                685.78f, 23.67f, 686.18f, 22.49f, 686.48f, 21.93f,
                686.88f, 21.36f, 687.42f, 20.77f, 688.02f, 20.25f,
                688.91f, 19.61f, 689.86f, 19.05f, 706.62f, 10.00f,
        };
        Path p = new Path();
        p.moveTo(pts[0], pts[1]);
        for (int i = 2; i < pts.length; i += 2) p.lineTo(pts[i], pts[i + 1]);
        p.close();

        Matrix m = new Matrix();
        if (land) {
            m.postScale(shell.getWidth() / 1262f, shell.getHeight() / 857f);
        } else {
            Matrix rot = new Matrix();
            rot.setRotate(90f);
            rot.postTranslate(857f, 0f);
            rot.postScale(shell.getWidth() / 857f, shell.getHeight() / 1262f);
            m.set(rot);
        }
        m.postTranslate(margin, margin);

        c.save();
        c.concat(m);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFF0C0C0C);
        c.drawPath(p, fill);

        // 从原始未缩放横屏壳取刘海内部细节（镜头/传感器），按同一矩阵贴回，保证细节不变
        Bitmap src = BitmapFactory.decodeResource(ctx.getResources(),
                R.drawable.shell_xiaomi_pad7ultra_land);
        if (src != null) {
            Rect sr = new Rect(584, 9, 670, 31);
            RectF dr = new RectF(584, 9, 670, 31);
            c.drawBitmap(src, sr, dr, new Paint(Paint.FILTER_BITMAP_FLAG));
            src.recycle();
        }
        c.restore();
    }

/**
     * 预览画布圆角与对应机型屏幕 R 角保持一致：
     * 返回屏幕圆角半径占成品图宽度的比例（横屏按旋转后的壳宽计算），
     * MockupPreviewView 按该比例对圆角卡片裁切，不再是固定 20dp。
     */
    public static float previewCornerRatio(int model, boolean land) {
        float rPx, exportW;
        if (model == MODEL_MI18P_BACK) {
            // 背屏壳输出始终是竖置手机（即使截图本身是横向），预览卡片圆角按机身轮廓圆角 189px 计算
            return 189f / (1208f + MI18P_BACK_MARGIN * 2f);
        }
        if (model == MODEL_PAD) {
            rPx = 90f;                       // OPPO Pad mini 屏幕圆角（壳像素）
            exportW = (land ? 2048f : 1400f) + MARGIN * 2f;
        } else if (model == MODEL_PAD7U) {
            rPx = 28.0f;                     // Xiaomi Pad 7 Ultra 屏幕圆角（新模板壳像素）
            exportW = (land ? 1262f : 857f) + PAD7U_MARGIN * 2f;
        } else if (model == MODEL_MI17) {
            rPx = MI17_SCR[4];
            exportW = (land ? 2730f : 1305f) + MI17_MARGIN * 2f;
        } else if (model == MODEL_MI15U) {
            rPx = MI15U_SCR[4];
            exportW = (land ? 3301f : 1544f) + MI15U_MARGIN * 2f;
        } else if (model == MODEL_VIVO) {
            rPx = VIVO_SCR[4];
            exportW = (land ? 3542f : 1750f) + VIVO_MARGIN * 2f;
        } else { // Xiaomi 18 Pro 及其他兜底
            rPx = MI18P_SCR[4];
            exportW = (land ? 2960f : 1424f) + MI18P_MARGIN * 2f;
        }
        return rPx / exportW;
    }

    /** 未选图时首页展示用：按机型与当前留白底色选取对应壳素材（与 compose 的选择规则完全一致）。 */
    public static int shellResourceFor(int model, boolean padLandscape, int bgColor) {
        if (model == MODEL_MI18P_BACK) {
            return R.drawable.shell_xiaomi18pro_back;
        }
        if (model == MODEL_PAD) {
            return padLandscape ? R.drawable.shell_land : R.drawable.shell_portrait;
        }
        if (model == MODEL_PAD7U) {
            return padLandscape ? R.drawable.shell_xiaomi_pad7ultra_land
                    : R.drawable.shell_xiaomi_pad7ultra_portrait;
        }
        boolean white = bgColor == 0xFFFFFFFF;
        if (model == MODEL_MI17) {
            return white ? R.drawable.shell_xiaomi17_white : R.drawable.shell_xiaomi17;
        } else if (model == MODEL_MI15U) {
            return white ? R.drawable.shell_xiaomi15ultra_white : R.drawable.shell_xiaomi15ultra;
        } else if (model == MODEL_VIVO) {
            return R.drawable.shell_vivo_s30promini;
        } else if (model == MODEL_MI18P) {
            return white ? R.drawable.shell_xiaomi18pro_white : R.drawable.shell_xiaomi18pro;
        }
        return R.drawable.shell_xiaomi18pro;
    }

    /** 未选图时的空壳预览：对应机型素材 + 同一留白底色及同比例留白，缩小到适合预览的内存尺寸。 */
    public static Bitmap renderShellPreview(Context ctx, int model, int bgColor, boolean padLandscape) {
        int res = shellResourceFor(model, padLandscape, bgColor);
        int margin = model == MODEL_MI18P_BACK ? MI18P_BACK_MARGIN
                : (model == MODEL_PAD ? MARGIN
                : (model == MODEL_PAD7U ? PAD7U_MARGIN
                : (model == MODEL_MI17 ? MI17_MARGIN
                : (model == MODEL_MI15U ? MI15U_MARGIN
                : (model == MODEL_VIVO ? VIVO_MARGIN : MI18P_MARGIN)))));
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeResource(ctx.getResources(), res, bounds);
        int ow = Math.max(1, bounds.outWidth), oh = Math.max(1, bounds.outHeight);
        int sample = 1;
        while (Math.max(ow / sample, oh / sample) > 1800) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap shell = BitmapFactory.decodeResource(ctx.getResources(), res, opts);
        if (shell == null) return null;
        int sw = shell.getWidth(), sh = shell.getHeight();
        int m = Math.max(1, Math.round(margin * (float) sw / ow));
        int outW = sw + m * 2;
        int outH = (model == MODEL_MI18P_BACK) ? outW : sh + m * 2;
        int topM = (model == MODEL_MI18P_BACK) ? (outH - sh) : m;
        int dx = (model == MODEL_MI18P_BACK) ? -Math.round(2f * sw / ow) : 0;
        Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(bgColor);
        c.drawBitmap(shell, m + dx, topM, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        shell.recycle();
        return out;
    }

    /** 输入截图边缘取色的环境色板：整体主色 + 四边颜色，用作留白色彩延伸。 */
    public static final class AmbientPalette {
        public final int base;
        public final int top;
        public final int bottom;
        public final int left;
        public final int right;

        AmbientPalette(int base, int top, int bottom, int left, int right) {
            this.base = base;
            this.top = top;
            this.bottom = bottom;
            this.left = left;
            this.right = right;
        }
    }

    private static float luminance(int color) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    private static int blendColor(int c1, int c2, float t) {
        int a = (int) (((c1 >>> 24) & 0xFF) + (((c2 >>> 24) & 0xFF) - ((c1 >>> 24) & 0xFF)) * t);
        int r = (int) (((c1 >> 16) & 0xFF) + (((c2 >> 16) & 0xFF) - ((c1 >> 16) & 0xFF)) * t);
        int g = (int) (((c1 >> 8) & 0xFF) + (((c2 >> 8) & 0xFF) - ((c1 >> 8) & 0xFF)) * t);
        int b = (int) ((c1 & 0xFF) + ((c2 & 0xFF) - (c1 & 0xFF)) * t);
        return (clamp8(a) << 24) | (clamp8(r) << 16) | (clamp8(g) << 8) | clamp8(b);
    }

    private static int clamp8(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static int withAlpha(int color, int alpha) {
        return (clamp8(alpha) << 24) | (color & 0x00FFFFFF);
    }

    /**
     * 依据输入截图取色：缩成小图后分别统计上/下/左/右四条边缘带的平均色，
     * 作为留白背景的色彩延伸来源；若截图带透明区域则跳过透明像素。
     */
    public static AmbientPalette sampleAmbientPalette(Bitmap shot) {
        final int SW = 32, SH = 48;
        Bitmap small;
        try {
            small = Bitmap.createScaledBitmap(shot, SW, SH, true);
        } catch (Throwable t) {
            return new AmbientPalette(0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF);
        }
        int[] px = new int[SW * SH];
        small.getPixels(px, 0, SW, 0, 0, SW, SH);
        if (small != shot) small.recycle();

        long[] top = new long[4], bottom = new long[4], left = new long[4], right = new long[4];
        // 采样带：上下取 y=1..2 / 45..46，左右取 x=1..2 / 29..30，避开四角圆弧区域
        for (int y = 1; y <= 2; y++) {
            for (int x = 2; x <= 29; x++) addColor(px[y * SW + x], top);
        }
        for (int y = 45; y <= 46; y++) {
            for (int x = 2; x <= 29; x++) addColor(px[y * SW + x], bottom);
        }
        for (int x = 1; x <= 2; x++) {
            for (int y = 4; y <= 43; y++) addColor(px[y * SW + x], left);
        }
        for (int x = 29; x <= 30; x++) {
            for (int y = 4; y <= 43; y++) addColor(px[y * SW + x], right);
        }
        // 四边共同得到整体底色；某一边全透明时直接用整体底色兜底
        long[] all = new long[]{top[0] + bottom[0] + left[0] + right[0],
                top[1] + bottom[1] + left[1] + right[1],
                top[2] + bottom[2] + left[2] + right[2],
                top[3] + bottom[3] + left[3] + right[3]};
        if (all[3] <= 0) {
            return new AmbientPalette(0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF);
        }
        int base = avgColor(all, 0xFFFFFFFF);
        int cTop = top[3] > 0 ? avgColor(top, base) : base;
        int cBottom = bottom[3] > 0 ? avgColor(bottom, base) : base;
        int cLeft = left[3] > 0 ? avgColor(left, base) : base;
        int cRight = right[3] > 0 ? avgColor(right, base) : base;
        // 各边再向整体底色收 30%，避免局部图标影响产生突兀色块
        int t = blendColor(cTop, base, 0.30f);
        int b = blendColor(cBottom, base, 0.30f);
        int l = blendColor(cLeft, base, 0.30f);
        int r = blendColor(cRight, base, 0.30f);
        return new AmbientPalette(base, t, b, l, r);
    }

    private static void addColor(int c, long[] sum) {
        if (((c >>> 24) & 0xFF) < 128) return;
        sum[0] += (c >> 16) & 0xFF;
        sum[1] += (c >> 8) & 0xFF;
        sum[2] += c & 0xFF;
        sum[3] += 1;
    }

    private static int avgColor(long[] sum, int fallback) {
        if (sum[3] <= 0) return fallback;
        int r = (int) (sum[0] / sum[3]);
        int g = (int) (sum[1] / sum[3]);
        int b = (int) (sum[2] / sum[3]);
        return 0xFF000000 | (clamp8(r) << 16) | (clamp8(g) << 8) | clamp8(b);
    }

    /** 在输出画布上绘制截图边缘色彩的柔和延伸：纵向主渐变 + 左右边缘轻微色彩融合。 */
    private static void drawAmbientBackdrop(Canvas c, int W, int H, AmbientPalette p) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, H,
                new int[]{p.top, p.base, p.bottom},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, paint);
        // 左右边缘各带一点对应侧的环境色，让背景不只是单一竖渐变色
        paint.setShader(new LinearGradient(0, 0, W, 0,
                new int[]{withAlpha(p.left, 0x30), withAlpha(p.base, 0x00), withAlpha(p.right, 0x30)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, paint);
    }

    /**
     * OPPO Pad mini / Xiaomi Pad 7 Ultra 专用：原生 3:2 截图（横竖）按屏幕孔宽高精确铺满，整张保留不裁剪；
     * 屏幕孔与真机比例仅差约 0.2%，非等比伸缩量在 4px 壳像素以内，肉眼不可见。
     * 非 3:2 的非常规截图仍回退等比 cover，避免明显变形。
     */
    private static Matrix padFitMatrix(Bitmap src, int dw, int dh) {
        double r = Math.max(src.getWidth(), src.getHeight())
                / (double) Math.min(src.getWidth(), src.getHeight());
        if (Math.abs(r - RATIO_PAD) / RATIO_PAD <= 0.004) {
            Matrix m = new Matrix();
            m.setScale((float) dw / src.getWidth(), (float) dh / src.getHeight());
            return m;
        }
        return coverMatrix(src, dw, dh);
    }

    private static Matrix coverMatrix(Bitmap src, int dw, int dh) {
        float s = Math.max((float) dw / src.getWidth(),
                (float) dh / src.getHeight());
        Matrix m = new Matrix();
        m.setScale(s, s);
        float dx = (dw - src.getWidth() * s) / 2f;
        float dy = (dh - src.getHeight() * s) / 2f;
        m.postTranslate(dx, dy);
        return m;
    }
}