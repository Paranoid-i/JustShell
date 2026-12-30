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
            // 极简暗色光学玻璃：全表面统一低透明冷白基底 + 白色对角菲涅尔边
            rimColor = 0xFFFFFF;
            rimStart = 0.72f;
            rimMid = 0.20f;
            rimEnd = 0.52f;
            baseGradient = 0.015f;
            if (primary) {
                tint = argb(0xE8F1FF, 0.090f);
                glow = argb(0x3B82F6, 0.26f);
                press = argb(0xFFFFFF, 0.10f);
                sheen = 0.080f;
                blurDp = 16f; refrDp = 5.0f; bevelDp = 8f;
            } else if (panel) {
                // 机型弹窗：微透磨砂面板（约 66% 暗底 + 窗后模糊），透出模糊底色又保持文字清晰
                if (selected) {
                    tint = argb(0x1E3F73, 0.60f);
                    glow = argb(0x3B82F6, 0.16f);
                    sheen = 0.045f;
                    baseGradient = 0.030f;
                } else {
                    tint = argb(0x0F141D, 0.66f);
                    glow = argb(0x3B82F6, 0.090f);
                    sheen = 0.030f;
                    baseGradient = 0.042f;
                }
                press = argb(0xFFFFFF, 0.075f);
                blurDp = 16f; refrDp = 4.0f; bevelDp = 9f;
            } else if (selected) {
                tint = argb(0x60A5FA, 0.090f);
                glow = argb(0x3B82F6, 0.20f);
                press = argb(0xFFFFFF, 0.085f);
                sheen = 0.060f;
                blurDp = 14f; refrDp = 3.6f; bevelDp = 6f;
            } else if (accent) {
                tint = argb(0xFFFFFF, 0.080f);
                glow = argb(0x3B82F6, 0.14f);
                press = argb(0xFFFFFF, 0.095f);
                sheen = 0.065f;
                blurDp = 15f; refrDp = 4.6f; bevelDp = 7f;
            } else {
                tint = argb(0xFFFFFF, 0.060f);
                glow = argb(0x3B82F6, 0.10f);
                press = argb(0xFFFFFF, 0.095f);
                sheen = 0.060f;
                blurDp = 15f; refrDp = 4.6f; bevelDp = 7f;
            }
        } else {
            // 浅色模式：保留通透白玻璃观感，描边改用低透明深色/品牌蓝，避免白边在亮底消失
            if (primary) {
                tint = argb(0x1E293B, 0.920f);
                rimColor = 0xFFFFFF;
                rimStart = 0.30f; rimMid = 0.06f; rimEnd = 0.12f;
                glow = argb(0x3B82F6, 0.10f);
                press = argb(0xFFFFFF, 0.10f);
                sheen = 0.10f;
                blurDp = 10f; refrDp = 4.4f; bevelDp = 8f;
            } else if (panel) {
                // 浅色弹窗：约 74% 冷白微透磨砂底，透出少量模糊背景且不发灰
                if (selected) {
                    tint = argb(0x3B82F6, 0.160f);
                    rimColor = 0x3B82F6;
                    rimStart = 0.42f; rimMid = 0.10f; rimEnd = 0.22f;
                    glow = argb(0x3B82F6, 0.10f);
                    sheen = 0.085f;
                } else {
                    tint = argb(0xF8FAFD, 0.74f);
                    rimColor = 0x000000;
                    rimStart = 0.18f; rimMid = 0.05f; rimEnd = 0.12f;
                    glow = argb(0x3B82F6, 0.045f);
                    sheen = 0.060f;
                }
                press = argb(0x000000, 0.06f);
                blurDp = 16f; refrDp = 4.0f; bevelDp = 9f;
            } else if (selected) {
                tint = argb(0x3B82F6, 0.150f);
                rimColor = 0x3B82F6;
                rimStart = 0.42f; rimMid = 0.10f; rimEnd = 0.22f;
                glow = argb(0x3B82F6, 0.10f);
                press = argb(0x000000, 0.06f);
                sheen = 0.075f;
                blurDp = 14f; refrDp = 3.6f; bevelDp = 6f;
            } else if (accent) {
                tint = argb(0xFFFFFF, 0.700f);
                rimColor = 0x000000;
                rimStart = 0.20f; rimMid = 0.055f; rimEnd = 0.12f;
                glow = argb(0x3B82F6, 0.085f);
                press = argb(0x000000, 0.06f);
                sheen = 0.095f;
                blurDp = 15f; refrDp = 4.4f; bevelDp = 7f;
            } else {
                tint = argb(0xFFFFFF, 0.620f);
                rimColor = 0x000000;
                rimStart = 0.17f; rimMid = 0.045f; rimEnd = 0.10f;
                glow = argb(0x3B82F6, 0.060f);
                press = argb(0x000000, 0.06f);
                sheen = 0.075f;
                blurDp = 15f; refrDp = 4.4f; bevelDp = 7f;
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
