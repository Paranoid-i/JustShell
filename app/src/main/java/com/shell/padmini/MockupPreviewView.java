package com.shell.padmini;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * 工作台预览舞台：按当前留白模式（彩色取色延伸 / 纯白 / 纯黑）完整预览导出画面。
 * 画布卡片采用与对应机型屏幕 R 角一致的圆角 + 柔和环境投影 + 1px 金属渐变描边，四周留呼吸空间，
 * 避免直角白底矩形直接压在点阵背景上；卡片内即最终保存/分享的成品画面。
 */
public class MockupPreviewView extends View {
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private final RectF shadowDst = new RectF();
    private final RectF borderRect = new RectF();
    private final Matrix shaderMatrix = new Matrix();
    private Bitmap mockup;
    private int modelId = ShellComposer.MODEL_PAD;
    private boolean darkUi = true;
    private boolean cardLight = false;
    private int shadowTint = 0xFF3B6EA8;
    private int sampledTint = 0;
    // 纯白留白模式固定中性冷灰投影（不随截图取色，任何配色都不抢戏）；仅智能取色模式使用彩色弥散影
    private boolean neutralShadow = false;
    private static final int NEUTRAL_COOL_GRAY = 0xFF5B6B82;
    // 视图在舞台外额外扩展的边距（px），让弥散投影在自身软件层内部自然衰减，不被视图边界硬切
    private float insetLeft = 0f, insetTop = 0f, insetRight = 0f, insetBottom = 0f;

    public MockupPreviewView(Context ctx) {
        super(ctx);
        // 柔和投影走软件绘制层，保证各机型 ROM 上稳定生效
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        setWillNotDraw(false);
        borderPaint.setStyle(Paint.Style.STROKE);
    }

    public void setModel(int model) {
        modelId = model;
    }

    /** 纯白留白态设为 true：卡片底影固定为极淡的中性冷灰，不再从壁纸底部取色。 */
    public void setNeutralShadow(boolean neutral) {
        if (neutralShadow == neutral) return;
        neutralShadow = neutral;
        applyShadowTint();
        invalidate();
    }

    private void applyShadowTint() {
        if (neutralShadow) shadowTint = NEUTRAL_COOL_GRAY;
        else if (sampledTint != 0) shadowTint = sampledTint;
    }

    /** 设置视图相对舞台向外扩展的投影安全边距（实际内容仍按内缩后的舞台区域居中排版）。 */
    public void setShadowInsets(float left, float top, float right, float bottom) {
        insetLeft = Math.max(0f, left);
        insetTop = Math.max(0f, top);
        insetRight = Math.max(0f, right);
        insetBottom = Math.max(0f, bottom);
        invalidate();
    }

    public void setMockup(Bitmap b) {
        mockup = b;
        cardLight = false;
        sampledTint = 0;
        shadowTint = neutralShadow ? NEUTRAL_COOL_GRAY : 0xFF3B6EA8;
        if (b != null && !b.isRecycled() && b.getWidth() > 2 && b.getHeight() > 2) {
            try {
                int c = b.getPixel(Math.min(4, b.getWidth() - 1), Math.min(4, b.getHeight() - 1));
                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, bl = c & 0xFF;
                cardLight = (0.2126f * r + 0.7152f * g + 0.0722f * bl) > 140f;
                // 取画布底部颜色生成弥散彩色阴影：浅色卡片用底部主色，纯白/近中性卡片用冷调蓝灰
                int bc = b.getPixel(b.getWidth() / 2,
                        Math.max(0, b.getHeight() - Math.min(8, b.getHeight() / 20)));
                sampledTint = makeShadowTint((bc >> 16) & 0xFF, (bc >> 8) & 0xFF, bc & 0xFF);
            } catch (Throwable ignored) { }
        }
        applyShadowTint();
        invalidate();
    }

    private static int makeShadowTint(int r, int g, int b) {
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float avg = (r + g + b) / 3f;
        if (max - min < 18f) {
            // 纯白/灰阶卡片不要用脏黑投影：白色卡片给冷调蓝灰，深色卡片给深蓝灰
            return avg > 205f ? 0xFF3B6EA8 : 0xFF1E293B;
        }
        // 彩色卡片：适度提高饱和度并压暗，让底影带同色系弥散光而不是灰黑
        int rr = clamp8(Math.round((avg + (r - avg) * 1.45f) * 0.78f));
        int gg = clamp8(Math.round((avg + (g - avg) * 1.45f) * 0.78f));
        int bb = clamp8(Math.round((avg + (b - avg) * 1.45f) * 0.78f));
        return 0xFF000000 | (rr << 16) | (gg << 8) | bb;
    }

    private static int clamp8(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static int withAlpha(int color, int alpha) {
        return ((alpha & 0xFF) << 24) | (color & 0x00FFFFFF);
    }

    public void setDarkUi(boolean dark) {
        if (darkUi == dark) return;
        darkUi = dark;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        Bitmap b = mockup;
        if (b == null || b.isRecycled()) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        float d = getResources().getDisplayMetrics().density;
        // 视图四周为投影预留了透明安全边距；内缩后的矩形才对应真正的舞台区域
        float areaLeft = insetLeft, areaTop = insetTop;
        float areaW = Math.max(1f, w - insetLeft - insetRight);
        float areaH = Math.max(1f, h - insetTop - insetBottom);
        // 内容区 16dp padding 之外再留呼吸空间，卡片不贴屏幕边缘，投影也有空间展开
        float padX = 8f * d, padY = 5f * d;
        float availW = Math.max(1f, areaW - padX * 2f);
        float availH = Math.max(1f, areaH - padY * 2f);
        float bmW = b.getWidth(), bmH = b.getHeight();
        boolean landscape = bmW > bmH;
        // 横屏下把卡片最大高度再收窄 5%，给顶栏与底部 Dock 之间留出更通透的呼吸间距
        if (landscape) availH *= 0.95f;
        float scale = Math.min(availW / bmW, availH / bmH);
        float dw = bmW * scale, dh = bmH * scale;
        float left = areaLeft + (areaW - dw) * 0.5f;
        float top = areaTop + (areaH - dh) * 0.5f;
        // 舞台上方有 16dp 内容内边距、下方 Dock 上边距为 8dp，横屏把卡片上移 4dp 抵消 8dp 视觉偏差，
        // 让卡片上下留白与到顶栏/底部 Dock 的间距基本等距
        if (landscape) top = Math.max(areaTop + padY, top - 4f * d);
        dst.set(left, top, left + dw, top + dh);
        // 外层卡片圆角向同心圆靠拢：在机型 R 角基础上加大并统一收敛到 28–32dp
        float cornerRatio = ShellComposer.previewCornerRatio(modelId, bmW > bmH);
        float modelR = cornerRatio * dw;
        float r = Math.min(Math.max(28f * d, modelR + 6f * d), 32f * d);
        r = Math.min(r, Math.min(dw, dh) * 0.5f);

        // 弥散彩色阴影：取卡片底部主色（或冷调蓝灰）做两层低透明柔和投影，浅色底不再发脏
        drawCardShadow(canvas, dst, r, 26f * d, 14f * d,
                withAlpha(shadowTint, darkUi ? 0x55 : 0x30));
        drawCardShadow(canvas, dst, r, 9f * d, 5f * d,
                withAlpha(shadowTint, darkUi ? 0x44 : 0x24));

        // 用 BitmapShader + drawRoundRect 绘制圆角卡片，边缘抗锯齿比 clipPath 更平滑，
        // 完整保留当前留白底色与色彩延伸，不再出现画布灰边或圆角灰阶瑕疵
        BitmapShader shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shaderMatrix.reset();
        shaderMatrix.setScale(dw / bmW, dh / bmH);
        shaderMatrix.postTranslate(left, top);
        shader.setLocalMatrix(shaderMatrix);
        bitmapPaint.setShader(shader);
        canvas.drawRoundRect(dst, r, r, bitmapPaint);
        bitmapPaint.setShader(null);

        // 1px 细腻描边：浅色卡片用淡黑描边、深色卡片用淡白描边，避免白底卡片硬切背景
        float inset = 0.5f * Math.max(1f, d);
        borderRect.set(dst.left + inset, dst.top + inset, dst.right - inset, dst.bottom - inset);
        float br = Math.max(0f, r - inset);
        borderPaint.setStrokeWidth(Math.max(1f, d));
        int topC = cardLight ? 0x2E000000 : 0x40FFFFFF;
        int botC = cardLight ? 0x0D000000 : 0x0FFFFFFF;
        borderPaint.setShader(new LinearGradient(0, borderRect.top, 0, borderRect.bottom,
                topC, botC, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(borderRect, br, br, borderPaint);
        borderPaint.setShader(null);
    }

    private void drawCardShadow(Canvas canvas, RectF rect, float radius,
                                float blur, float dy, int color) {
        shadowDst.set(rect);
        shadowDst.offset(0f, dy);
        shadowPaint.setColor(color);
        // 用整块模糊遮罩铺柔和投影；卡片本体稍后覆盖在上方，避免留下硬边色带
        shadowPaint.setMaskFilter(new BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL));
        canvas.drawRoundRect(shadowDst, radius, radius, shadowPaint);
        shadowPaint.setMaskFilter(null);
    }
}
