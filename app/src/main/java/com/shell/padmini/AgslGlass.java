package com.shell.padmini;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

/**
 * Android 原生 AGSL RuntimeShader 玻璃渲染器（API 33+）。
 * 在应用层按像素采样模糊后的工作台背景，叠合边缘折射偏移、顶部柔光、底部内发光、
 * 受光边线与按压叠层；不依赖 ROM 的系统级模糊/毛玻璃实现，跨机型行为一致。
 */
final class AgslGlass {
    private static final String AGSL_SOURCE =
            "uniform shader backdrop;\n" +
            "uniform float2 viewSize;\n" +
            "uniform float2 cropOffset;\n" +
            "uniform float cornerRadius;\n" +
            "uniform float bevelWidth;\n" +
            "uniform float4 tintColor;\n" +
            "uniform float4 rimColor;\n" +
            "uniform float rimAlphaStart;\n" +
            "uniform float rimAlphaMid;\n" +
            "uniform float rimAlphaEnd;\n" +
            "uniform float4 glowColor;\n" +
            "uniform float4 pressColor;\n" +
            "uniform float pressAmount;\n" +
            "uniform float blurRadius;\n" +
            "uniform float refraction;\n" +
            "uniform float sheen;\n" +
            "uniform float rimWidth;\n" +
            "uniform float baseGradient;\n" +
            "uniform float darkMode;\n" +
            "\n" +
            "float sat(float x) { return clamp(x, 0.0, 1.0); }\n" +
            "float4 sampleAt(float2 c) { half4 h = backdrop.eval(c); return float4(h.r, h.g, h.b, h.a); }\n" +
            "\n" +
            "float4 ring8(float2 c, float r) {\n" +
            "    float4 s = float4(0.0, 0.0, 0.0, 0.0);\n" +
            "    s += sampleAt(c + float2(r, 0.0));\n" +
            "    s += sampleAt(c + float2(-r, 0.0));\n" +
            "    s += sampleAt(c + float2(0.0, r));\n" +
            "    s += sampleAt(c + float2(0.0, -r));\n" +
            "    float k = r * 0.70710678;\n" +
            "    s += sampleAt(c + float2(k, k));\n" +
            "    s += sampleAt(c + float2(-k, -k));\n" +
            "    s += sampleAt(c + float2(k, -k));\n" +
            "    s += sampleAt(c + float2(-k, k));\n" +
            "    return s;\n" +
            "}\n" +
            "\n" +
            "float4 blurredBackdrop(float2 c) {\n" +
            "    float4 s = sampleAt(c) * 0.20;\n" +
            "    s += ring8(c, blurRadius * 0.38) * 0.045;\n" +
            "    s += ring8(c, blurRadius * 0.72) * 0.035;\n" +
            "    s += ring8(c, blurRadius) * 0.020;\n" +
            "    return s;\n" +
            "}\n" +
            "\n" +
            "half4 main(float2 fragCoord) {\n" +
            "    float2 halfSize = viewSize * 0.5;\n" +
            "    float2 p = fragCoord - halfSize;\n" +
            "    float r = min(cornerRadius, min(halfSize.x, halfSize.y));\n" +
            "    float2 q = abs(p) - halfSize + float2(r, r);\n" +
            "    float d = length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;\n" +
            "    float cov = sat(0.5 - d);\n" +
            "    if (cov <= 0.001) return half4(0.0, 0.0, 0.0, 0.0);\n" +
            "\n" +
            "    float inside = sat(-d);\n" +
            "    float2 dir = p / max(length(p), 0.001);\n" +
            "    float bevel = max(bevelWidth, 1.0);\n" +
            "    float lens = 1.0 - sat(inside / bevel);\n" +
            "    float lensCurve = lens * lens;\n" +
            "    float2 samplePos = fragCoord + dir * (lensCurve * refraction);\n" +
            "    float4 bg = blurredBackdrop(samplePos + cropOffset);\n" +
            "    float bgA = max(bg.a, 0.001);\n" +
            "    float3 bgRgb = bg.rgb / bgA;\n" +
            "\n" +
            "    // low-opacity tint over the real blurred backdrop (liquid glass body)\n" +
            "    float3 col = mix(bgRgb, tintColor.rgb, tintColor.a);\n" +
            "    float2 uv = fragCoord / max(viewSize, float2(1.0, 1.0));\n" +
            "    // dark UI: gently smoke down bright backdrop so white labels stay legible\n" +
            "    float lum = dot(col, float3(0.2126, 0.7152, 0.0722));\n" +
            "    col *= mix(1.0, mix(1.0, 0.64, smoothstep(0.28, 0.72, lum)), darkMode);\n" +
            "    // subtle cool vertical gradient\n" +
            "    col += float3(0.58, 0.74, 1.0) * (baseGradient * (1.0 - uv.y));\n" +
            "    // faint blue ambient glow toward the bottom\n" +
            "    float bottomFall = sat((uv.y - 0.45) * 1.8);\n" +
            "    col += glowColor.rgb * (glowColor.a * bottomFall * bottomFall);\n" +
            "    // broad glossy top light + hairline top edge highlight\n" +
            "    float topGloss = sat(1.0 - uv.y * 1.55);\n" +
            "    col += float3(1.0, 1.0, 1.0) * (sheen * 0.22 * topGloss * topGloss);\n" +
            "    float topEdge = sat(1.0 - inside / max(bevel * 0.42, 1.0)) * sat(1.0 - uv.y * 2.4);\n" +
            "    col += float3(1.0, 1.0, 1.0) * (sheen * 1.0 * topEdge);\n" +
            "    // restrained luminous inner bottom edge (dark optical glass)\n" +
            "    float bottomBand = 1.0 - sat(inside / max(bevel * 0.28, 1.0));\n" +
            "    float bottomGlow = bottomBand * sat((uv.y - 0.58) * 2.8);\n" +
            "    col += float3(1.0, 1.0, 1.0) * (bottomGlow * (0.050 + pressAmount * 0.05));\n" +
            "    col += glowColor.rgb * (glowColor.a * bottomGlow * 0.45);\n" +
            "\n" +
            "    // 0.75dp fresnel rim: bright top-left, crisp sides, bright bottom edge\n" +
            "    float rimBand = 1.0 - sat(inside / max(rimWidth, 0.75));\n" +
            "    float diag = sat((uv.x + uv.y) * 0.5);\n" +
            "    float aStart = mix(rimAlphaStart, rimAlphaMid, sat(diag * 2.0));\n" +
            "    float aEnd = mix(rimAlphaMid, rimAlphaEnd, sat((diag - 0.5) * 2.0));\n" +
            "    float rimA = mix(aStart, aEnd, step(0.5, diag));\n" +
            "    rimA = max(rimA, rimAlphaEnd * sat((uv.y - 0.55) * 2.4));\n" +
            "    rimA = sat(rimA + pressAmount * 0.16) * rimBand;\n" +
            "    col = mix(col, rimColor.rgb, rimA);\n" +
            "\n" +
            "    // press: subtle brighten and cool highlight\n" +
            "    col = mix(col, pressColor.rgb, pressColor.a);\n" +
            "    col += float3(0.82, 0.90, 1.0) * (pressAmount * 0.030);\n" +
            "    float3 outRgb = col * cov;\n" +
            "    return half4(outRgb.x, outRgb.y, outRgb.z, cov);\n" +
            "}\n";

    private final RuntimeShader shader;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private BitmapShader bitmapShader;
    private Bitmap lastCrop;
    private boolean failed;

    AgslGlass() {
        RuntimeShader s = null;
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                s = new RuntimeShader(AGSL_SOURCE);
            } catch (Throwable t) {
                failed = true;
            }
        } else {
            failed = true;
        }
        shader = s;
    }

    boolean usable() {
        return !failed && shader != null;
    }

    private void setColor(String name, int c) {
        shader.setFloatUniform(name,
                ((c >>> 16) & 0xFF) / 255f,
                ((c >>> 8) & 0xFF) / 255f,
                (c & 0xFF) / 255f,
                ((c >>> 24) & 0xFF) / 255f);
    }

    /**
     * 绘制玻璃表面。crop 需为 (w+2*pad, h+2*pad) 的工作台背景裁图；
     * 绘制前调用方已将画布原点平移到控件左上角。
     */
    boolean draw(Canvas canvas, Bitmap crop, int pad, float w, float h,
                 float radius, GlassSpec spec, int alpha) {
        if (!usable() || crop == null || crop.isRecycled() || w <= 0 || h <= 0) return false;
        try {
            if (lastCrop != crop) {
                bitmapShader = new BitmapShader(crop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                lastCrop = crop;
                shader.setInputShader("backdrop", bitmapShader);
            }
            shader.setFloatUniform("viewSize", w, h);
            shader.setFloatUniform("cropOffset", (float) pad, (float) pad);
            shader.setFloatUniform("cornerRadius", Math.min(radius, Math.min(w, h) * 0.5f));
            shader.setFloatUniform("bevelWidth", spec.bevelPx);
            shader.setFloatUniform("blurRadius", Math.max(1f, spec.blurPx));
            shader.setFloatUniform("refraction", spec.refractionPx);
            shader.setFloatUniform("sheen", spec.sheen);
            shader.setFloatUniform("rimWidth", spec.rimWidthPx);
            shader.setFloatUniform("rimAlphaStart", spec.rimAlphaStart);
            shader.setFloatUniform("rimAlphaMid", spec.rimAlphaMid);
            shader.setFloatUniform("rimAlphaEnd", spec.rimAlphaEnd);
            shader.setFloatUniform("pressAmount", spec.pressAmount);
            shader.setFloatUniform("baseGradient", spec.baseGradient);
            shader.setFloatUniform("darkMode", spec.dark ? 1f : 0f);
            setColor("tintColor", spec.tintColor);
            setColor("rimColor", spec.rimColor);
            setColor("glowColor", spec.glowColor);
            setColor("pressColor", spec.pressColor);
            paint.setShader(shader);
            paint.setAlpha(Math.max(0, Math.min(255, alpha)));
            canvas.drawRect(0, 0, w, h, paint);
            return true;
        } catch (Throwable t) {
            failed = true;
            return false;
        }
    }
}
