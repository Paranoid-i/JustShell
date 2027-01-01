package com.shell.padmini;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * 空状态动态样机占位框：按当前机型绘制等比例、同圆角曲率的极简设备轮廓，
 * 叠加缓慢流动的虚线金属描边、中心蓝色微光与 + 图标 / “轻点导入截图”提示。
 * 整个占位框可点击选图。
 */
public class DevicePlaceholderView extends View {
    private int modelId = ShellComposer.MODEL_PAD;
    private boolean landscape = false;
    private boolean darkUi = true;
    private float animValue = 0f;
    private ValueAnimator animator;

    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint circleStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path rectPath = new Path();
    private final RectF rect = new RectF();

    public DevicePlaceholderView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setContentDescription("轻点导入截图");
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStyle(Paint.Style.FILL);
        circlePaint.setStyle(Paint.Style.FILL);
        circleStroke.setStyle(Paint.Style.STROKE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(android.graphics.Typeface.create("sans-serif-normal",
                android.graphics.Typeface.NORMAL));
    }

    public void setModel(int id, boolean land) {
        modelId = id;
        landscape = land;
        invalidate();
    }

    public void setDarkUi(boolean dark) {
        if (darkUi == dark) return;
        darkUi = dark;
        invalidate();
    }

    private float aspect() {
        float portrait;
        switch (modelId) {
            case ShellComposer.MODEL_PAD:
                portrait = 1296f / 1940f;
                break;
            case ShellComposer.MODEL_MI17:
                portrait = 1218.4f / 2655.4f;
                break;
            case ShellComposer.MODEL_MI18P:
                portrait = 1319f / 2865f;
                break;
            case ShellComposer.MODEL_MI15U:
                portrait = 1440f / 3200f;
                break;
            case ShellComposer.MODEL_VIVO:
                portrait = 1216f / 2640f;
                break;
            case ShellComposer.MODEL_PAD7U:
                portrait = 824f / 1230f;
                break;
            case ShellComposer.MODEL_MI18P_BACK:
                portrait = 1f;   // 18 Pro 背屏为 1:1 正方形展示画幅
                break;
            default:
                portrait = 1296f / 1940f;
                break;
        }
        // 所有机型（含手机）在横屏窗口下示意图都跟随转成横向，不再只有 Pad mini 会转
        return landscape ? (1f / portrait) : portrait;
    }

    private float cornerRatio() {
        switch (modelId) {
            case ShellComposer.MODEL_PAD: return 0.075f;
            case ShellComposer.MODEL_MI17: return 0.147f;
            case ShellComposer.MODEL_MI18P: return 0.157f;
            case ShellComposer.MODEL_MI15U: return 0.095f;
            case ShellComposer.MODEL_VIVO: return 0.124f;
            case ShellComposer.MODEL_PAD7U: return 0.057f;
            case ShellComposer.MODEL_MI18P_BACK: return 0.155f;
            default: return 0.10f;
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(3600);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    animValue = (Float) a.getAnimatedValue();
                    if (getVisibility() == VISIBLE) invalidate();
                }
            });
        }
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) animator.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float d = getResources().getDisplayMetrics().density;
        float ratio = aspect();
        float maxH = h * 0.68f;
        float maxW = w * 0.70f;
        float dh = Math.min(maxH, maxW / ratio);
        float dw = dh * ratio;
        float left = (w - dw) * 0.5f;
        float top = (h - dh) * 0.5f;
        rect.set(left, top, left + dw, top + dh);
        // 圆角按短边换算，横屏旋转后与竖屏保持一致的物理曲率
        float cr = Math.min(Math.min(Math.min(dw, dh) * cornerRatio(), dw * 0.5f), dh * 0.5f);
        rectPath.reset();
        rectPath.addRoundRect(rect, cr, cr, Path.Direction.CW);

        // 轮廓内部极淡底色，让占位框从点阵背景里轻轻浮出来
        fillPaint.setColor(darkUi ? 0x08FFFFFF : 0x08000000);
        c.drawPath(rectPath, fillPaint);

        // 缓慢流动的半透明虚线金属描边（顶部亮、底部暗）
        int topC = darkUi ? 0x55FFFFFF : 0x33000000;
        int botC = darkUi ? 0x14FFFFFF : 0x0D000000;
        strokePaint.setStrokeWidth(Math.max(1f, 1.2f * d));
        strokePaint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                topC, botC, Shader.TileMode.CLAMP));
        strokePaint.setPathEffect(new DashPathEffect(
                new float[]{7f * d, 6f * d}, animValue * 13f * d));
        c.drawPath(rectPath, strokePaint);

        // 中心蓝色微光 + 圆形加号按钮
        float cx = w * 0.5f, cy = h * 0.5f;
        float pulse = 0.72f + 0.28f * (float) (0.5 - 0.5 * Math.cos(animValue * Math.PI * 2));
        float plusCy = cy - dp(7);
        glowPaint.setShader(new RadialGradient(cx, plusCy, dp(62),
                darkUi ? new int[]{0x333B82F6, 0x003B82F6}
                        : new int[]{0x263B82F6, 0x003B82F6},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        glowPaint.setAlpha((int) (255 * pulse));
        c.drawCircle(cx, plusCy, dp(62), glowPaint);

        float circleR = dp(21);
        circlePaint.setColor(darkUi ? 0x1A3B82F6 : 0x1F3B82F6);
        c.drawCircle(cx, plusCy, circleR, circlePaint);
        circleStroke.setStrokeWidth(Math.max(1f, 1.2f * d));
        circleStroke.setColor(darkUi ? 0x663B82F6 : 0x773B82F6);
        c.drawCircle(cx, plusCy, circleR, circleStroke);
        LinearIcons.draw(c, LinearIcons.PLUS, cx, plusCy, dp(20), iconPaint,
                darkUi ? 0xFF60A5FA : 0xFF2563EB);

        // 淡灰色提示文案
        textPaint.setTextSize(dp(13));
        textPaint.setColor(darkUi ? 0x8CFFFFFF : 0x80000000);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float ty = plusCy + circleR + dp(22) - (fm.ascent + fm.descent) * 0.5f;
        c.drawText("轻点导入截图", cx, ty, textPaint);
    }
}
