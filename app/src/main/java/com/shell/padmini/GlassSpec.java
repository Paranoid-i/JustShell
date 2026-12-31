package com.shell.padmini;

/**
 * 3.0 极简光学玻璃材质参数：
 * - 低透明度基底（暗色 White 6%~10%，或极微弱冷灰蓝）；
 * - 0.75dp 对角线菲涅尔描边：左上 White 38% → 中段 White 4% → 右下 White 16%；
 * - 微弱底部蓝色环境光与按压高光；浅色模式使用适配亮底的版本，保持可读性。
 */
final class GlassSpec {
    final int tintColor;        // 直通 RGBA 低透明基底覆盖色
    final int rimColor;         // 菲涅尔描边颜色（暗色为白，浅色为黑/品牌蓝）
    final float rimAlphaStart;  // 左上角描边强度：0.38
    final float rimAlphaMid;    // 对角线中段：0.04
    final float rimAlphaEnd;    // 右下角：0.16
    final int glowColor;        // 底部/背后蓝色环境光
    final int pressColor;       // 按压叠层
    final float pressAmount;    // 按压提亮/描边增强 0~1
    final float blurPx;
    final float refractionPx;
    final float sheen;
    final float rimWidthPx;
    final float bevelPx;
    final int backdropPaddingPx;
    final float baseGradient;   // 极微弱冷灰蓝竖向渐变强度
    final boolean dark;         // 暗色模式（着色器据此启用亮度自适应压暗）

    private GlassSpec(int tint, int rimColor, float rimStart, float rimMid, float rimEnd,
                      int glow, int press, float pressAmount,
                      float blurPx, float refractionPx, float sheen,
                      float rimWidthPx, float bevelPx, int padPx, float baseGradient,
                      boolean dark) {
        this.tintColor = tint;
        this.rimColor = rimColor;
        this.rimAlphaStart = rimStart;
        this.rimAlphaMid = rimMid;
        this.rimAlphaEnd = rimEnd;
        this.glowColor = glow;
        this.pressColor = press;
        this.pressAmount = pressAmount;
        this.blurPx = blurPx;
        this.refractionPx = refractionPx;
        this.sheen = sheen;
        this.rimWidthPx = rimWidthPx;
        this.bevelPx = bevelPx;
        this.backdropPaddingPx = padPx;
        this.baseGradient = baseGradient;
        this.dark = dark;
    }

    static int argb(int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    static int withAlpha(int color, float mul) {
        int a = (color >>> 24) & 255;
        int na = Math.max(0, Math.min(255, Math.round(a * mul)));
        return (na << 24) | (color & 0xFFFFFF);
    }

    static GlassSpec create(float density, boolean dark, boolean selected,
                            boolean accent, boolean muted, boolean panel,
                            boolean primary, boolean pressed) {
        float d = Math.max(0.5f, density);
        int tint, rimColor, glow, press;
        float rimStart, rimMid, rimEnd;
        float blurDp, refrDp, sheen, rimDp = 0.75f, bevelDp = 7f;
        float baseGradient = 0f;
        float pressAmount;

        if (muted) {
            tint = dark ? argb(0xFFFFFF, 0.025f) : argb(0xFFFFFF, 0.30f);
            rimColor = 0xFFFFFF;
            rimStart = rimMid = rimEnd = 0f;
            glow = argb(0x3B82F6, 0f);
            press = 0;
            blurDp = 6f; refrDp = 2f; sheen = 0f; bevelDp = 6f;
        } else if (dark) {
            // 统一 Dark Optical Glass：极细对角菲涅尔描边 35%/5%/15%，亮感靠边光而不是白灰渐变
            rimColor = 0xFFFFFF;
            rimStart = 0.35f;
            rimMid = 0.05f;
            rimEnd = 0.15f;
            baseGradient = 0f;
            if (primary) {
                // 主操作胶囊：偏蓝深透底，保持唯一高权重操作
                tint = argb(0x18243A, 0.78f);
                glow = argb(0x3B82F6, 0.18f);
                press = argb(0xFFFFFF, 0.08f);
                sheen = 0.025f;
                blurDp = 20f; refrDp = 4.2f; bevelDp = 7f;
            } else if (panel) {
                // 下拉菜单：深灰蓝半透底 + 0.75dp 白色 14% 均匀细边
                rimStart = 0.14f;
                rimMid = 0.14f;
                rimEnd = 0.14f;
                if (selected) {
                    tint = argb(0x1E3F73, 0.68f);
                    glow = argb(0x3B82F6, 0.12f);
                } else {
                    tint = argb(0x1A2230, 0.74f);
                    glow = argb(0x3B82F6, 0.05f);
                }
                sheen = 0f;
                press = argb(0xFFFFFF, 0.06f);
                blurDp = 20f; refrDp = 3.2f; bevelDp = 8f;
            } else if (selected) {
                tint = argb(0x1E3F73, 0.58f);
                glow = argb(0x3B82F6, 0.14f);
                press = argb(0xFFFFFF, 0.08f);
                sheen = 0.020f;
                blurDp = 20f; refrDp = 3.4f; bevelDp = 6f;
            } else if (accent) {
                // 底部「选择截图」胶囊：纯暗透 #161B24 68%
                tint = argb(0x161B24, 0.68f);
                glow = argb(0x3B82F6, 0.12f);
                press = argb(0xFFFFFF, 0.08f);
                sheen = 0.020f;
                blurDp = 20f; refrDp = 4.0f; bevelDp = 7f;
            } else {
                // 圆形辅助键与右上角机型胶囊：#161B24 透明度 55%
                tint = argb(0x161B24, 0.55f);
                glow = argb(0x3B82F6, 0.10f);
                press = argb(0xFFFFFF, 0.08f);
                sheen = 0.020f;
                blurDp = 20f; refrDp = 4.0f; bevelDp = 7f;
            }
        } else {
            // 浅色模式：轻透冷玻璃，压低白色填充、减细冷灰描边，去掉厚白灰塑料感
            if (primary) {
                // 深色主操作胶囊保留高权重
                tint = argb(0x16243B, 0.86f);
                rimColor = 0xFFFFFF;
                rimStart = 0.28f; rimMid = 0.05f; rimEnd = 0.12f;
                glow = argb(0x3B82F6, 0.10f);
                press = argb(0xFFFFFF, 0.08f);
                sheen = 0.030f;
                blurDp = 20f; refrDp = 4.4f; bevelDp = 8f;
            } else if (panel) {
                // 冷灰蓝半透明面板 + 0.75dp 白色 14% 均匀细边
                rimColor = 0xFFFFFF;
                rimStart = 0.14f; rimMid = 0.14f; rimEnd = 0.14f;
                if (selected) {
                    tint = argb(0x3B82F6, 0.15f);
                    glow = argb(0x3B82F6, 0.08f);
                } else {
                    tint = argb(0xE3EAF6, 0.66f);
                    glow = argb(0x3B82F6, 0.03f);
                }
                sheen = 0f;
                press = argb(0x000000, 0.05f);
                blurDp = 20f; refrDp = 3.2f; bevelDp = 8f;
            } else if (selected) {
                tint = argb(0x3B82F6, 0.16f);
                rimColor = 0x3B82F6;
                rimStart = 0.35f; rimMid = 0.08f; rimEnd = 0.18f;
                glow = argb(0x3B82F6, 0.08f);
                press = argb(0x000000, 0.05f);
                sheen = 0.030f;
                blurDp = 20f; refrDp = 3.4f; bevelDp = 6f;
            } else if (accent) {
                // 浅色「选择截图」胶囊：极低白色填充，透出背景模糊与环境色晕
                tint = argb(0xFFFFFF, 0.30f);
                rimColor = 0x64748B;
                rimStart = 0.22f; rimMid = 0.05f; rimEnd = 0.12f;
                glow = argb(0x3B82F6, 0.10f);
                press = argb(0x000000, 0.05f);
                sheen = 0.025f;
                blurDp = 20f; refrDp = 4.0f; bevelDp = 7f;
            } else {
                // 浅色圆形辅助键与机型胶囊：轻透冷白玻璃，不再厚重发灰
                tint = argb(0xFFFFFF, 0.22f);
                rimColor = 0x64748B;
                rimStart = 0.17f; rimMid = 0.04f; rimEnd = 0.09f;
                glow = argb(0x3B82F6, 0.08f);
                press = argb(0x000000, 0.05f);
                sheen = 0.020f;
                blurDp = 20f; refrDp = 4.0f; bevelDp = 7f;
            }
        }

        pressAmount = (pressed && !muted) ? 1f : 0f;
        float blurPx = blurDp * d;
        float refrPx = refrDp * d;
        float rimPx = Math.max(0.75f, rimDp * d);
        float bevelPx = Math.max(4f * d, bevelDp * d);
        int pad = (int) Math.ceil(blurPx * 1.05f + refrPx + 3f * d + 3f);
        return new GlassSpec(tint, rimColor, rimStart, rimMid, rimEnd,
                glow, press, pressAmount,
                blurPx, refrPx, sheen, rimPx, bevelPx, pad, baseGradient, dark);
    }
}
