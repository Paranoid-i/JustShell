package com.shell.padmini;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** 极简线性图标：统一圆头圆角描边（20dp 图标线宽约 1.75dp），避免依赖系统图标字体与位图资源。 */
public final class LinearIcons {
    public static final int NONE = 0;
    public static final int PHOTO = 1;
    public static final int DOWNLOAD = 2;
    public static final int SHARE = 3;
    public static final int PLUS = 4;
    public static final int CHEVRON_DOWN = 5;
    public static final int SUN = 6;
    public static final int MOON = 7;
    public static final int COLOR = 8;

    private LinearIcons() { }

    public static void draw(Canvas c, int type, float cx, float cy, float size,
                            Paint p, int color) {
        if (type == NONE) return;
        int keepAlpha = p.getAlpha();
        p.setShader(null);
        p.setColor(color);
        p.setAlpha(keepAlpha);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(size * 0.0875f);
        float s = size;
        switch (type) {
            case PHOTO: {
                RectF r = new RectF(cx - s * 0.44f, cy - s * 0.36f,
                        cx + s * 0.44f, cy + s * 0.36f);
                c.drawRoundRect(r, s * 0.19f, s * 0.19f, p);
                c.drawCircle(cx - s * 0.18f, cy - s * 0.13f, s * 0.07f, p);
                Path m = new Path();
                m.moveTo(cx - s * 0.34f, cy + s * 0.27f);
                m.lineTo(cx - s * 0.10f, cy + s * 0.04f);
                m.lineTo(cx + s * 0.06f, cy + s * 0.20f);
                m.lineTo(cx + s * 0.17f, cy + s * 0.09f);
                m.lineTo(cx + s * 0.35f, cy + s * 0.27f);
                c.drawPath(m, p);
                break;
            }
            case DOWNLOAD: {
                c.drawLine(cx, cy - s * 0.36f, cx, cy + s * 0.12f, p);
                Path a = new Path();
                a.moveTo(cx - s * 0.19f, cy - s * 0.05f);
                a.lineTo(cx, cy + s * 0.15f);
                a.lineTo(cx + s * 0.19f, cy - s * 0.05f);
                c.drawPath(a, p);
                Path t = new Path();
                t.moveTo(cx - s * 0.38f, cy + s * 0.22f);
                t.lineTo(cx - s * 0.38f, cy + s * 0.38f);
                t.lineTo(cx + s * 0.38f, cy + s * 0.38f);
                t.lineTo(cx + s * 0.38f, cy + s * 0.22f);
                c.drawPath(t, p);
                break;
            }
            case SHARE: {
                // 与下载/更换图片同一套线性笔触：托盘 + 向上箭头，纯描边无实心块
                Path tray = new Path();
                tray.moveTo(cx - s * 0.36f, cy - s * 0.02f);
                tray.lineTo(cx - s * 0.36f, cy + s * 0.36f);
                tray.lineTo(cx + s * 0.36f, cy + s * 0.36f);
                tray.lineTo(cx + s * 0.36f, cy - s * 0.02f);
                c.drawPath(tray, p);
                c.drawLine(cx, cy + s * 0.08f, cx, cy - s * 0.40f, p);
                Path head = new Path();
                head.moveTo(cx - s * 0.19f, cy - s * 0.21f);
                head.lineTo(cx, cy - s * 0.40f);
                head.lineTo(cx + s * 0.19f, cy - s * 0.21f);
                c.drawPath(head, p);
                break;
            }
            case PLUS: {
                p.setStrokeWidth(size * 0.115f);
                c.drawLine(cx - s * 0.32f, cy, cx + s * 0.32f, cy, p);
                c.drawLine(cx, cy - s * 0.32f, cx, cy + s * 0.32f, p);
                break;
            }
            case CHEVRON_DOWN: {
                p.setStrokeWidth(size * 0.14f);
                Path a = new Path();
                a.moveTo(cx - s * 0.30f, cy - s * 0.13f);
                a.lineTo(cx, cy + s * 0.16f);
                a.lineTo(cx + s * 0.30f, cy - s * 0.13f);
                c.drawPath(a, p);
                break;
            }
            case SUN: {
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, s * 0.20f, p);
                p.setStyle(Paint.Style.STROKE);
                for (int i = 0; i < 8; i++) {
                    double a = Math.toRadians(i * 45);
                    float x1 = cx + (float) Math.cos(a) * s * 0.32f;
                    float y1 = cy + (float) Math.sin(a) * s * 0.32f;
                    float x2 = cx + (float) Math.cos(a) * s * 0.44f;
                    float y2 = cy + (float) Math.sin(a) * s * 0.44f;
                    c.drawLine(x1, y1, x2, y2, p);
                }
                break;
            }
            case MOON: {
                Path moon = new Path();
                moon.addCircle(cx, cy, s * 0.39f, Path.Direction.CW);
                Path cut = new Path();
                cut.addCircle(cx + s * 0.20f, cy - s * 0.14f, s * 0.33f, Path.Direction.CW);
                moon.op(cut, Path.Op.DIFFERENCE);
                p.setStyle(Paint.Style.FILL);
                c.drawPath(moon, p);
                break;
            }
            case COLOR: {
                // 彩色模式：三原色小圆点，直观表示“依据截图取色延伸”
                int a = p.getAlpha();
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFF5A5F); p.setAlpha(a);
                c.drawCircle(cx, cy - s * 0.20f, s * 0.17f, p);
                p.setColor(0xFF3B82F6); p.setAlpha(a);
                c.drawCircle(cx - s * 0.22f, cy + s * 0.18f, s * 0.17f, p);
                p.setColor(0xFFFBBF24); p.setAlpha(a);
                c.drawCircle(cx + s * 0.22f, cy + s * 0.18f, s * 0.17f, p);
                break;
            }
            default:
                break;
        }
        p.setStyle(Paint.Style.FILL);
    }
}
