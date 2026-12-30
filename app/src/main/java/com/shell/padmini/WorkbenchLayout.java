package com.shell.padmini;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;

/**
 * 全屏统一工作台背景：深空黑 #0A0B0E + 中心微弱蓝色径向光晕 + 极低透明度点阵网格。
 * 顶栏/画布共用同一底，不再出现深灰顶栏与纯黑画布的硬分割。
 */
public class WorkbenchLayout extends LinearLayout {
    private boolean darkUi = true;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private View sceneSource;

    public WorkbenchLayout(Context context) {
        this(context, null);
    }

    public WorkbenchLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
    }

    public void setDarkUi(boolean dark) {
        if (darkUi == dark) return;
        darkUi = dark;
        invalidate();
    }

    public boolean isDarkUi() {
        return darkUi;
    }

    /** 只绘制工作台底层背景（不含子 View），供 AGSL 玻璃折射/模糊采样。 */
    void drawBackground(Canvas canvas, int w, int h) {
        if (w <= 0 || h <= 0) return;
        float d = getResources().getDisplayMetrics().density;
        canvas.drawColor(darkUi ? 0xFF0A0B0E : 0xFFF4F6FA);
        // 画布中心微弱径向光晕，建立工作台聚焦感
        paint.setShader(new RadialGradient(w * 0.5f, h * 0.43f, Math.max(w, h) * 0.58f,
                darkUi ? new int[]{0x143B82F6, 0x000A0B0E}
                        : new int[]{0x123B82F6, 0x00F4F6FA},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRect(0, 0, w, h, paint);
        // 底部操作区背后的暗蓝环境光：让低透明度按钮的模糊 / 折射有可感知的光源
        float bx = w * 0.5f;
        float by = h - getPaddingBottom() - 64f * d;
        paint.setShader(new RadialGradient(bx, by, 235f * d,
                darkUi ? new int[]{0x2B1D4ED8, 0x000A0B0E}
                        : new int[]{0x163B82F6, 0x00F4F6FA},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        // 右上角机型胶囊背后的微弱冷蓝光
        float tx = w - getPaddingRight() - 84f * d;
        float ty = 62f * d;
        paint.setShader(new RadialGradient(tx, ty, 150f * d,
                darkUi ? new int[]{0x241E40A8, 0x000A0B0E}
                        : new int[]{0x123B82F6, 0x00F4F6FA},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        // 极低透明度点阵网格（约 5%），不干扰选图后的色彩判断
        paint.setShader(null);
        paint.setColor(darkUi ? 0x0DFFFFFF : 0x0D000000);
        float gap = 20f * d;
        float r = Math.max(1f, 1.05f * d);
        float ox = (w % gap) * 0.5f;
        float oy = (h % gap) * 0.5f;
        for (float y = oy; y < h; y += gap) {
            for (float x = ox; x < w; x += gap) {
                canvas.drawCircle(x, y, r, paint);
            }
        }
    }

    /** 玻璃背景采样的画面来源（中央舞台：预览卡片 / 占位样机），不包含按钮与顶栏控件。 */
    void setSceneSource(View v) {
        sceneSource = v;
    }

    /** 把舞台内容按它在根布局中的实际位置画进玻璃底图，供按钮 AGSL 模糊/折射采样。 */
    void drawScene(Canvas canvas) {
        View s = sceneSource;
        if (s == null || s.getWidth() <= 0 || s.getHeight() <= 0) return;
        int[] rootLoc = new int[2];
        int[] sceneLoc = new int[2];
        getLocationInWindow(rootLoc);
        s.getLocationInWindow(sceneLoc);
        canvas.save();
        canvas.translate(sceneLoc[0] - rootLoc[0], sceneLoc[1] - rootLoc[1]);
        s.draw(canvas);
        canvas.restore();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        drawBackground(canvas, getWidth(), getHeight());
    }
}
