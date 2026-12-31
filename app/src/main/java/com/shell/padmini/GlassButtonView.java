package com.shell.padmini;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * 工业风磨砂玻璃按钮：支持「图标 + 文字」胶囊主按钮、纯图标圆形按钮。
 * 全部在软件层自绘，避免 MIUI 文字/背景色块；禁用态整体 opacity 0.35 且去掉高光描边。
 */
public class GlassButtonView extends View {
    private String label = "";
    private int iconType = LinearIcons.NONE;
    private boolean accent = false;
    private boolean primary = false;
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private GlassDrawable glass;
    private boolean darkGlass = true;
    private float glassRadius = 0f;
    private float glassDensity = 1f;
    private int enabledColor = 0xFFFFFFFF;
    private int disabledColor = 0x66FFFFFF;

    public GlassButtonView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(false);
        setClipToOutline(false);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                if (v.getWidth() <= 0 || v.getHeight() <= 0) return;
                float r = Math.min(glassRadius, Math.min(v.getWidth(), v.getHeight()) * 0.5f);
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
            }
        });
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    public void setLabel(String text) {
        label = text == null ? "" : text;
        invalidate();
    }

    public void setIcon(int type) {
        iconType = type;
        invalidate();
    }

    public void setAccent(boolean a) {
        accent = a;
        if (glass != null) glass.setAccent(a);
        invalidate();
    }

    public void setPrimary(boolean p) {
        primary = p;
        if (glass != null) glass.setPrimary(p);
        updateElevation();
        invalidate();
    }

    /** 浅色模式下给白色控件与深色主胶囊补一层克制的短距投影，深色用蓝灰而不是脏黑。 */
    private void updateElevation() {
        float d = getResources().getDisplayMetrics().density;
        boolean light = !darkGlass;
        float e = light ? (primary ? 2.0f : 1.2f) * d : 0f;
        setElevation(e);
        if (Build.VERSION.SDK_INT >= 28) {
            int c = primary ? 0xFF1E293B : 0xFF5B6B82;
            setOutlineSpotShadowColor(light ? c : 0x00000000);
            setOutlineAmbientShadowColor(light ? c : 0x00000000);
        }
        invalidateOutline();
    }

    /** 切换标签字重：普通胶囊可用常规字重，让暗透玻璃上的文字更轻盈。 */
    public void setLabelWeight(boolean medium) {
        textPaint.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif",
                Typeface.NORMAL));
        invalidate();
    }

    public void setLabelSizeSp(float sp) {
        textPaint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics()));
        invalidate();
    }

    public void setLabelColors(int enabled, int disabled) {
        enabledColor = enabled;
        disabledColor = disabled;
        invalidate();
    }

    public void setGlass(boolean dark, float radiusPx, float density) {
        darkGlass = dark;
        glassRadius = radiusPx;
        glassDensity = density;
        if (glass == null || !glass.isSameStyle(dark, radiusPx)) {
            glass = new GlassDrawable(radiusPx, density, dark, false);
            glass.setHostView(this);
            glass.setAccent(accent);
            glass.setPrimary(primary);
            glass.setMuted(!isEnabled());
            if (getWidth() > 0 && getHeight() > 0) {
                glass.setBounds(0, 0, getWidth(), getHeight());
            }
        } else {
            glass.setAccent(accent);
            glass.setPrimary(primary);
            glass.setMuted(!isEnabled());
        }
        glass.setState(getDrawableState());
        updateElevation();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        setPivotX(w * 0.5f);
        setPivotY(h * 0.5f);
        if (glass != null) glass.setBounds(0, 0, w, h);
        invalidateOutline();
    }

    /** 按下即回弹缩小 + 玻璃提亮描边；抬起用轻微过冲回弹，给手指明确反馈。 */
    @Override
    public void setPressed(boolean pressed) {
        boolean changed = pressed != isPressed();
        super.setPressed(pressed);
        if (changed && isEnabled() && glassRadius > 0 && getWidth() > 0 && getHeight() > 0) {
            animate().cancel();
            float target = pressed ? 0.955f : 1f;
            animate().scaleX(target).scaleY(target)
                    .setDuration(pressed ? 70 : 165)
                    .setInterpolator(pressed ? new DecelerateInterpolator()
                            : new OvershootInterpolator(1.15f))
                    .start();
        }
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        if (glass != null) {
            glass.setState(getDrawableState());
            invalidate();
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (glass != null) glass.setMuted(!enabled);
        if (!enabled) {
            animate().cancel();
            setScaleX(1f);
            setScaleY(1f);
        }
        setAlpha(enabled ? 1f : 0.35f);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (glass == null && glassRadius > 0) {
            glass = new GlassDrawable(glassRadius, glassDensity, darkGlass, false);
            glass.setHostView(this);
            glass.setAccent(accent);
            glass.setPrimary(primary);
            glass.setMuted(!isEnabled());
            glass.setState(getDrawableState());
            glass.setBounds(0, 0, getWidth(), getHeight());
        }
        if (glass != null) glass.draw(canvas);
        int color = isEnabled() ? enabledColor : disabledColor;
        textPaint.setColor(color);
        iconPaint.setColor(color);

        float d = getResources().getDisplayMetrics().density;
        float cy = getHeight() / 2f;
        boolean hasText = label.length() > 0;
        boolean hasIcon = iconType != LinearIcons.NONE;
        if (!hasText && !hasIcon) return;

        if (hasIcon && hasText) {
            float iconSize = 18f * d;
            float gap = 8f * d;
            float tw = textPaint.measureText(label);
            float total = iconSize + gap + tw;
            float start = (getWidth() - total) * 0.5f;
            LinearIcons.draw(canvas, iconType, start + iconSize * 0.5f, cy,
                    iconSize, iconPaint, color);
            float baseline = cy - (textPaint.getFontMetrics().ascent
                    + textPaint.getFontMetrics().descent) * 0.5f;
            canvas.drawText(label, start + iconSize + gap, baseline, textPaint);
        } else if (hasIcon) {
            float iconSize = 20f * d;
            LinearIcons.draw(canvas, iconType, getWidth() * 0.5f, cy,
                    iconSize, iconPaint, color);
        } else {
            textPaint.setTextAlign(Paint.Align.CENTER);
            float baseline = cy - (textPaint.getFontMetrics().ascent
                    + textPaint.getFontMetrics().descent) * 0.5f;
            canvas.drawText(label, getWidth() * 0.5f, baseline, textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }
    }
}
