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
            "uniform float4 rimTopColor;\n" +
            "uniform float4 rimBottomColor;\n" +
            "uniform float4 glowColor;\n" +
            "uniform float4 pressColor;\n" +
            "uniform float blurRadius;\n" +
            "uniform float refraction;\n" +
            "uniform float sheen;\n" +
            "uniform float rimWidth;\n" +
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
            "    float4 s = sampleAt(c) * 0.24;\n" +
            "    s += ring8(c, blurRadius * 0.55) * 0.055;\n" +
            "    s += ring8(c, blurRadius) * 0.04;\n" +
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
            "    float3 col = mix(bgRgb, tintColor.rgb, tintColor.a);\n" +
            "    float2 uv = fragCoord / max(viewSize, float2(1.0, 1.0));\n" +
            "    float topFall = pow(sat(1.0 - uv.y), 2.0);\n" +
            "    float leftFall = sat(1.0 - uv.x * 0.65 - uv.y * 0.65);\n" +
            "    col += float3(1.0, 1.0, 1.0) * (sheen * (0.55 * topFall + 0.18 * leftFall));\n" +
            "    float bottomFall = sat((uv.y - 0.5) * 2.0);\n" +
            "    col += glowColor.rgb * (glowColor.a * bottomFall * bottomFall);\n" +
            "\n" +
            "    float rimBand = 1.0 - sat(inside / max(rimWidth, 0.75));\n" +
            "    float grade = sat(0.58 - (uv.y - 0.5) * 0.95 + (0.5 - uv.x) * 0.25);\n" +
            "    float3 rimRgb = mix(rimBottomColor.rgb, rimTopColor.rgb, grade);\n" +
            "    float rimA = mix(rimBottomColor.a, rimTopColor.a, grade) * rimBand;\n" +
            "    col = mix(col, rimRgb, rimA);\n" +
            "    float spec = sat(1.0 - abs(inside - max(rimWidth, 0.9)) / 1.4) * grade;\n" +
            "    col += float3(1.0, 1.0, 1.0) * (spec * sheen * 0.45);\n" +
            "\n" +
            "    col = mix(col, pressColor.rgb, pressColor.a);\n" +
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
            setColor("tintColor", spec.tintColor);
            setColor("rimTopColor", spec.rimTopColor);
            setColor("rimBottomColor", spec.rimBottomColor);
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
