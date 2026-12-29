package com.shell.padmini;

/**
 * 3.0 AGSL 玻璃材质参数：按场景（深/浅、普通/主按钮/选中/浮层面板/禁用、圆角）生成一套
 * 统一的柔光、折射、冷调高光与按压叠层色，由 RuntimeShader 在应用层逐像素合成。
 */
final class GlassSpec {
    final int tintColor;       // 直通 RGBA：alpha 作为对模糊底图的上色覆盖强度
    final int rimTopColor;     // 顶部/受光侧玻璃边线
    final int rimBottomColor;  // 底部/背光侧玻璃边线
    final int glowColor;       // 底部内发光（品牌蓝或冷光）
    final int pressColor;      // 按压叠层
    final float blurPx;
    final float refractionPx;
    final float sheen;
    final float rimWidthPx;
    final float bevelPx;
    final int backdropPaddingPx;

    private GlassSpec(int tint, int rimTop, int rimBottom, int glow, int press,
                      float blurPx, float refractionPx, float sheen,
                      float rimWidthPx, float bevelPx, int padPx) {
        this.tintColor = tint;
        this.rimTopColor = rimTop;
        this.rimBottomColor = rimBottom;
        this.glowColor = glow;
        this.pressColor = press;
        this.blurPx = blurPx;
        this.refractionPx = refractionPx;
        this.sheen = sheen;
        this.rimWidthPx = rimWidthPx;
        this.bevelPx = bevelPx;
        this.backdropPaddingPx = padPx;
    }

    static int argb(int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    static GlassSpec create(float density, boolean dark, boolean selected,
                            boolean accent, boolean muted, boolean panel,
                            boolean primary, boolean pressed) {
        float d = Math.max(0.5f, density);
        int tint, rimTop, rimBottom, glow, press;
        float blurDp, refrDp, sheen, rimDp, bevelDp;
        if (muted) {
            tint = dark ? argb(0xFFFFFF, 0.025f) : argb(0xFFFFFF, 0.30f);
            rimTop = argb(0xFFFFFF, 0f);
            rimBottom = argb(0xFFFFFF, 0f);
            glow = argb(0x3B82F6, 0f);
            press = 0;
            blurDp = 6f; refrDp = 2f; sheen = 0f; rimDp = 0.75f; bevelDp = 6f;
        } else if (primary) {
            if (dark) {
                tint = argb(0x3B82F6, 0.44f);
                rimTop = argb(0x93C5FD, 0.58f);
                rimBottom = argb(0x60A5FA, 0.16f);
                glow = argb(0x60A5FA, 0.22f);
                press = argb(0x000000, 0.16f);
                blurDp = 11f; refrDp = 5.2f; sheen = 0.28f; rimDp = 1.15f; bevelDp = 8f;
            } else {
                tint = argb(0x1E293B, 0.93f);
                rimTop = argb(0xFFFFFF, 0.30f);
                rimBottom = argb(0xFFFFFF, 0.08f);
                glow = argb(0x3B82F6, 0.12f);
                press = argb(0xFFFFFF, 0.10f);
                blurDp = 10f; refrDp = 4.6f; sheen = 0.18f; rimDp = 1.1f; bevelDp = 8f;
            }
        } else if (panel) {
            if (dark) {
                if (selected) {
                    tint = argb(0x27518F, 0.58f);
                    rimTop = argb(0x60A5FA, 0.45f);
                    rimBottom = argb(0x3B82F6, 0.12f);
                    glow = argb(0x3B82F6, 0.12f);
                } else {
                    tint = argb(0x161A24, 0.86f);
                    rimTop = argb(0xFFFFFF, 0.26f);
                    rimBottom = argb(0xFFFFFF, 0.07f);
                    glow = argb(0x3B82F6, 0.06f);
                }
                press = argb(0xFFFFFF, 0.08f);
                sheen = selected ? 0.12f : 0.07f;
            } else {
                if (selected) {
                    tint = argb(0x7FB0FF, 0.34f);
                    rimTop = argb(0x3B82F6, 0.45f);
                    rimBottom = argb(0x3B82F6, 0.10f);
                    glow = argb(0x3B82F6, 0.10f);
                } else {
                    tint = argb(0xF5F7FB, 0.88f);
                    rimTop = argb(0x000000, 0.11f);
                    rimBottom = argb(0x000000, 0.04f);
                    glow = argb(0x3B82F6, 0.05f);
                }
                press = argb(0x000000, 0.07f);
                sheen = selected ? 0.26f : 0.20f;
            }
            blurDp = 15f; refrDp = 4f; rimDp = 1.1f; bevelDp = 9f;
        } else if (selected) {
            if (dark) {
                tint = argb(0x3B82F6, 0.32f);
                rimTop = argb(0x60A5FA, 0.55f);
                rimBottom = argb(0x3B82F6, 0.14f);
                glow = argb(0x3B82F6, 0.14f);
                press = argb(0x000000, 0.14f);
                sheen = 0.16f;
            } else {
                tint = argb(0x3B82F6, 0.17f);
                rimTop = argb(0x3B82F6, 0.42f);
                rimBottom = argb(0x3B82F6, 0.10f);
                glow = argb(0x3B82F6, 0.08f);
                press = argb(0x000000, 0.08f);
                sheen = 0.28f;
            }
            blurDp = 9f; refrDp = 3.8f; rimDp = 0.95f; bevelDp = 6f;
        } else {
            if (dark) {
                if (accent) {
                    tint = argb(0xFFFFFF, 0.135f);
                    rimTop = argb(0xFFFFFF, 0.44f);
                    rimBottom = argb(0xFFFFFF, 0.09f);
                    glow = argb(0x3B82F6, 0.15f);
                    sheen = 0.24f;
                } else {
                    tint = argb(0xFFFFFF, 0.085f);
                    rimTop = argb(0xFFFFFF, 0.28f);
                    rimBottom = argb(0xFFFFFF, 0.06f);
                    glow = argb(0x3B82F6, 0.06f);
                    sheen = 0.16f;
                }
                press = argb(0xFFFFFF, 0.09f);
            } else {
                if (accent) {
                    tint = argb(0xFFFFFF, 0.82f);
                    rimTop = argb(0x000000, 0.085f);
                    rimBottom = argb(0x000000, 0.045f);
                    glow = argb(0x3B82F6, 0.08f);
                    sheen = 0.36f;
                } else {
                    tint = argb(0xFFFFFF, 0.78f);
                    rimTop = argb(0x000000, 0.08f);
                    rimBottom = argb(0x000000, 0.05f);
                    glow = argb(0x3B82F6, 0.05f);
                    sheen = 0.30f;
                }
                press = argb(0x000000, 0.07f);
            }
            blurDp = 10f; refrDp = 4.6f; rimDp = 1.0f; bevelDp = 7f;
        }
        float blurPx = blurDp * d;
        float refrPx = refrDp * d;
        float rimPx = Math.max(1f, rimDp * d);
        float bevelPx = Math.max(4f * d, bevelDp * d);
        int pad = (int) Math.ceil(blurPx * 1.05f + refrPx + 3f * d + 3f);
        return new GlassSpec(tint, rimTop, rimBottom, glow, press,
                blurPx, refrPx, sheen, rimPx, bevelPx, pad);
    }
}
