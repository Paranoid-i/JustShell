package com.shell.padmini;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.HapticFeedbackConstants;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * OPPO Pad Mini 离线套壳工具。
 * 选图后自动按宽高判定横竖屏：横屏用镜头在左的横屏壳，竖屏用竖屏壳；
 * 截图按机身屏幕 R 角裁剪，结果保存到相册。无任何网络权限。
 * 界面深浅色仅跟随系统；底部留白开关在导入图片后显示，循环切换彩色取色延伸/白色/黑色留白。
 */
public class MainActivity extends Activity {

    private static final int REQ_PICK = 100;

    private WorkbenchLayout root;
    private FrameLayout header;
    private LinearLayout content;
    private LinearLayout buttonPanel;
    private FrameLayout stage;
    private DevicePlaceholderView placeholder;
    private boolean landscapeLayout = false;
    private int topInsetPx = 0;
    private TextView title;
    private MockupPreviewView preview;
    private GlassButtonView pickBtn;
    private GlassButtonView saveBtn;
    private GlassButtonView shareBtn;
    private Bitmap result;
    private Bitmap lastShot;
    private boolean darkUi = false;      // 系统深色模式状态（仅跟随系统，不再受留白开关影响）
    private static final int BG_MODE_COLOR = 0;
    private static final int BG_MODE_WHITE = 1;
    private static final int BG_MODE_BLACK = 2;
    private static final String[] BG_MODE_NAMES = {"彩色", "白色", "黑色"};
    private int bgMode = BG_MODE_COLOR;  // 单个开关循环控制：彩色取色延伸 / 白色留白 / 黑色留白
    private byte[] resultPng;          // 当前成品图的 PNG 字节缓存（保存/分享直接复用）
    private Uri cachedShareUri;        // 当前成品图预写好的分享 content:// 链接
    private Uri pendingShareUri;       // 后台缓存任务对应的分享链接，可立即拉起 Chooser
    private boolean cacheRunning;      // 后台预编码/写分享缓存是否进行中
    private BgToggle toggle;
    private TextView modelBtn;
    private ChevronDrawable modelChevron;
    private PopupWindow modelPopup;
    private boolean modelMenuOpen = false;
    private FrameLayout host;
    private QuickDot quickDot;
    private boolean quickWeChat = false;   // 微信快速分享默认关闭，用户手动开启后持久保留
    private final Handler quickToastHandler = new Handler(Looper.getMainLooper());
    private final Runnable quickToastRunnable = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) return;
            Toast.makeText(MainActivity.this,
                    quickWeChat ? "开启微信快速分享" : "关闭微信快速分享",
                    Toast.LENGTH_SHORT).show();
        }
    };
    private int modelId = ShellComposer.MODEL_PAD;
    // 所有解码 / 套壳 / 保存 / 写分享文件都放到后台单线程队列，主线程只管界面，按钮点击即时响应
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    // PNG 预编码/分享缓存单独队列，避免大图编码阻塞切换留白后的重新合成
    private final ExecutorService cacheWorker = Executors.newSingleThreadExecutor();
    private boolean bgRecomposing = false;
    private volatile int composeSeq = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        super.onCreate(savedInstanceState);
        // 清理旧版“选图来源”记忆，避免历史选错的来源影响当前固定相册选图
        getSharedPreferences("shell_prefs", MODE_PRIVATE).edit().remove("pick_source").apply();

        // 平板跟随物理方向（支持横屏并覆盖系统旋转锁）；手机保持竖屏显示。
        // Manifest 不再写死 portrait，避免平板横屏首次启动被系统按竖屏窗口加黑边/左右留白。
        if (isTabletDevice()) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }

        darkUi = isSystemDark();
        quickWeChat = ShellComposer.isQuickWeChatShare(this);

        // 全屏统一工作台背景：深空黑 + 点阵网格 + 中心微光（顶栏不再用实色块硬分割）
        root = new WorkbenchLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setDarkUi(darkUi);
        // 顶栏浮层宿主：画布与顶栏叠放，横屏竖图时画布可向上借高度，顶栏始终绘制在最上层
        host = new FrameLayout(this);
        host.setClipChildren(false);
        host.setClipToPadding(false);
        root.addView(host, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));

        // 顶部标题栏：透明悬浮在画布上方
        header = new FrameLayout(this);
        header.setBackgroundColor(Color.TRANSPARENT);
        header.setClipChildren(false);
        header.setClipToPadding(false);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.HORIZONTAL);
        titleBox.setGravity(Gravity.CENTER_VERTICAL);
        titleBox.setBaselineAligned(false);   // 关闭基线对齐，标题/小点统一按中线居中，与右侧机型按钮同高
        title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setIncludeFontPadding(false);
        title.setLetterSpacing(-0.02f);
        title.setPadding(dp(18), 0, 0, 0);
        titleBox.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT));
        // Just Shell 标题右侧小点：绿色=开启微信快速分享，蓝色=关闭（走系统分享）
        quickDot = new QuickDot(this);
        quickDot.setChecked(quickWeChat);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        dotLp.setMargins(dp(7), 0, 0, 0);   // 视觉小点位置不变，48dp 热区放大点击范围
        titleBox.addView(quickDot, dotLp);
        quickDot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                haptic(v);
                quickWeChat = !quickWeChat;
                ShellComposer.setQuickWeChatShare(MainActivity.this, quickWeChat);
                quickDot.setChecked(quickWeChat);
                // 连续点击时只在最后一次点击结束后弹一次系统提示
                quickToastHandler.removeCallbacks(quickToastRunnable);
                quickToastHandler.postDelayed(quickToastRunnable, 450);
            }
        });
        header.addView(titleBox, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START | Gravity.CENTER_VERTICAL));

        // 机型选择：顶栏右侧文字胶囊，点击弹出机型列表
        // 打开 App 时自动识别当前设备机型并切换到对应模板；无法判断则沿用已保存选择
        int detectedModel = ShellComposer.detectDeviceModel(this);
        if (detectedModel >= 0) {
            ShellComposer.setModel(this, detectedModel);
            modelId = detectedModel;
        } else {
            modelId = ShellComposer.getModel(this);
        }
        modelBtn = new TextView(this);
        modelBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        modelBtn.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        modelBtn.setGravity(Gravity.CENTER);
        modelBtn.setSingleLine(true);
        modelBtn.setIncludeFontPadding(false);
        modelBtn.setLetterSpacing(0.01f);
        modelBtn.setPadding(dp(13), 0, dp(11), 0);
        modelBtn.setContentDescription("选择机型");
        FrameLayout.LayoutParams mbp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, dp(36),
                Gravity.END | Gravity.CENTER_VERTICAL);
        mbp.setMargins(0, 0, dp(14), 0);
        header.addView(modelBtn, mbp);
        updateModelBtnText();
        modelBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                haptic(v);
                showModelList();
            }
        });
        installPressFeedback(modelBtn, 0.955f, 1f);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        int pad = dp(16);
        content.setPadding(pad, pad, pad, pad);

        // 中央舞台：未选图时显示动态样机占位框；选图后显示带壳成图
        stage = new FrameLayout(this);
        // 预览卡片投影需要越过舞台边界自然消散：关闭裁剪并让预览视图向四周扩展透明安全边距
        stage.setClipChildren(false);
        stage.setClipToPadding(false);
        preview = new MockupPreviewView(this);
        preview.setVisibility(View.GONE);
        int shadowL = dp(30), shadowT = dp(22), shadowR = dp(30), shadowB = dp(38);
        preview.setShadowInsets(shadowL, shadowT, shadowR, shadowB);
        FrameLayout.LayoutParams previewLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
        previewLp.leftMargin = -shadowL;
        previewLp.topMargin = -shadowT;
        previewLp.rightMargin = -shadowR;
        previewLp.bottomMargin = -shadowB;
        stage.addView(preview, previewLp);
        placeholder = new DevicePlaceholderView(this);
        placeholder.setModel(modelId, isLandscapeWide());
        placeholder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                haptic(v);
                pickImage();
            }
        });
        stage.addView(placeholder, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        content.addView(stage, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.setSceneSource(stage);

        // 底部操作区：未选图只保留一个主胶囊「选择截图」；选图后展开横向 Dock
        buttonPanel = new LinearLayout(this);
        buttonPanel.setClipChildren(false);
        buttonPanel.setClipToPadding(false);
        pickBtn = makeCapsuleButton("选择截图", LinearIcons.PHOTO, true);
        pickBtn.setLabelWeight(false);
        pickBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                haptic(v);
                pickImage();
            }
        });
        buttonPanel.addView(pickBtn);

        // 留白色彩开关：与保存/分享同规格 48dp 圆形按钮，放在底部 Dock，导入图片后才显示
        toggle = new BgToggle(this);
        toggle.setContentDescription("留白模式：" + BG_MODE_NAMES[bgMode]);
        toggle.setVisibility(View.GONE);
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                haptic(v);
                // 单个开关循环切换三种留白色彩：彩色取色延伸 → 白色 → 黑色 → 彩色；不改变 App 深浅色
                setBgMode((bgMode + 1) % 3);
            }
        });
        buttonPanel.addView(toggle, circleLp());

        // 分享：次要圆形图标按钮
        shareBtn = makeCircleButton(LinearIcons.SHARE, "分享给好友");
        shareBtn.setEnabled(false);
        shareBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                haptic(v);
                shareResult();
            }
        });
        buttonPanel.addView(shareBtn, circleLp());

        // 保存：导入图片后的唯一高对比主按钮
        saveBtn = makeCapsuleButton("保存到相册", LinearIcons.DOWNLOAD, false);
        saveBtn.setPrimary(true);
        saveBtn.setEnabled(false);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                haptic(v);
                saveResult();
            }
        });
        buttonPanel.addView(saveBtn, capsuleLp(148));

        content.addView(buttonPanel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        host.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        host.addView(header, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(56), Gravity.TOP));
        applyLayoutMode(isLandscapeWide());

        setContentView(root);
        GlassBackdrop.attach(root);
        // 沉浸式手势提示线（小米澎湃OS）：内容延伸到导航栏区域，底部手势区透出工作台底色；
        // 通过 insets 给根布局加底部 padding，保证按钮不被手势条/导航键遮挡。
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                int top = in.getSystemWindowInsetTop();
                int bottom = in.getSystemWindowInsetBottom();
                int left = in.getSystemWindowInsetLeft();
                int right = in.getSystemWindowInsetRight();
                boolean topChanged = topInsetPx != top;
                topInsetPx = top;
                if (v.getPaddingBottom() != bottom || v.getPaddingLeft() != left
                        || v.getPaddingRight() != right) {
                    v.setPadding(left, 0, right, bottom);
                }
                // 若系统把内容扩展到了状态栏下方（部分 HyperOS 版本在开启沉浸导航后如此），
                // 给标题栏加状态栏高度内边距并同步增高，标题保持在状态栏下方可见。
                if (header != null) {
                    int wantH = dp(56) + top;
                    ViewGroup.LayoutParams hlp = header.getLayoutParams();
                    if (hlp != null && hlp.height != wantH) {
                        hlp.height = wantH;
                        header.setLayoutParams(hlp);
                    }
                    if (header.getPaddingTop() != top) {
                        header.setPadding(0, top, 0, 0);
                    }
                }
                if (topChanged && content != null) applyLayoutMode(isLandscapeWide());
                return in;
            }
        });
        toggle.setMode(bgMode, false);
        applyUi();
        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onDestroy() {
        quickToastHandler.removeCallbacks(quickToastRunnable);
        GlassBackdrop.release();
        super.onDestroy();
    }

    private GlassButtonView makeCapsuleButton(String text, int icon, boolean accent) {
        GlassButtonView b = new GlassButtonView(this);
        b.setLabel(text);
        b.setIcon(icon);
        b.setAccent(accent);
        b.setLabelSizeSp(15);
        b.setContentDescription(text);
        return b;
    }

    private GlassButtonView makeCircleButton(int icon, String desc) {
        GlassButtonView b = new GlassButtonView(this);
        b.setLabel("");
        b.setIcon(icon);
        b.setAccent(false);  // 次要操作：低调暗色磨砂玻璃
        b.setLabelSizeSp(15);
        b.setContentDescription(desc);
        return b;
    }

    /**
     * 是否为平板尺寸设备：兼容大屏缩放/高密度导致 smallestScreenWidthDp 偏小的情况，
     * 依次用 dp 最小宽（>=480）、真实屏幕最小边 dp 与物理对角线（>=7 英寸）兜底。
     */
    private boolean isTabletDevice() {
        Configuration c = getResources().getConfiguration();
        if (c.smallestScreenWidthDp >= 480) return true;
        try {
            DisplayMetrics dm = new DisplayMetrics();
            getWindowManager().getDefaultDisplay().getRealMetrics(dm);
            if (dm.density > 0) {
                float wDp = dm.widthPixels / dm.density;
                float hDp = dm.heightPixels / dm.density;
                if (Math.min(wDp, hDp) >= 480f) return true;
            }
            if (dm.densityDpi > 0) {
                double inches = Math.hypot(dm.widthPixels, dm.heightPixels) / dm.densityDpi;
                if (inches >= 7.0) return true;
            }
        } catch (Throwable ignore) {
        }
        return false;
    }

    /** 平板横屏（宽大于高）：预览在左，操作 Dock 移到右侧竖排。 */
    private boolean isLandscapeWide() {
        Configuration c = getResources().getConfiguration();
        return isTabletDevice() && c.screenWidthDp > c.screenHeightDp;
    }

    /**
     * 横竖屏统一布局：舞台铺满剩余空间并绝对居中，底部居中悬浮操作 Dock。
     * 平板横屏不再使用右侧栏，样机不被挤偏左，可视面积更大、轮廓更对称。
     */
    private void applyLayoutMode(boolean landscape) {
        landscapeLayout = landscape;
        if (content == null || stage == null || buttonPanel == null) return;
        // 横屏窗口 + 竖屏图片：纵向高度最稀缺，画布向上借顶栏高度、Dock 下沉贴底，
        // 顶栏保持悬浮覆盖且只占左右两端，居中的竖图卡片从中间向上探入，不再被上下分段挤压
        boolean portraitInLandscape = landscape && lastShot != null
                && lastShot.getWidth() < lastShot.getHeight();
        int side = dp(16);
        int topPad;
        if (portraitInLandscape) {
            // 至少离屏幕顶 22dp：状态栏 inset 为 0 时也避开顶部窗口控制圆点
            topPad = Math.max(topInsetPx + dp(4), dp(22));
        } else if (landscape) {
            topPad = topInsetPx + dp(56) + dp(16);
        } else {
            // 竖屏：顶栏胶囊/标题视觉底边比 header 容器底边高约 10dp，原 16dp 上留白会让卡片视觉偏下；
            // 将 9dp 从顶部让给舞台底边距，卡片整体上移 9dp 且尺寸不变，上下留白基本等距
            topPad = topInsetPx + dp(56) + dp(7);
        }
        // 横屏底部留白抬回 24dp（内容 20dp + Dock 下边距 4dp），避免按钮贴底/误触手势条
        int bottomPad = landscape ? dp(20) : dp(16);
        content.setPadding(side, topPad, side, bottomPad);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        stageLp.bottomMargin = landscape ? 0 : dp(9);
        stage.setLayoutParams(stageLp);
        LinearLayout.LayoutParams pnl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        // 横屏 Dock：距底 24dp 重新浮起；与卡片之间保留约 17dp 缓冲（卡片内 5dp + Dock 上边距 12dp）
        pnl.setMargins(0, landscape ? dp(12) : dp(8), 0, landscape ? dp(4) : dp(6));
        buttonPanel.setLayoutParams(pnl);
        buttonPanel.setOrientation(LinearLayout.HORIZONTAL);
        buttonPanel.setGravity(Gravity.CENTER);
        updateActionVisibility();
        content.requestLayout();
        refreshGlassBackdrop();
    }

    /** 未选图只保留主胶囊「选择截图」；选图后底部 Dock 依次为：更换截图(次图标) + 留白 + 分享 + 保存(高亮主胶囊)。 */
    private void updateActionVisibility() {
        if (buttonPanel == null) return;
        boolean has = lastShot != null;
        placeholder.setVisibility(has ? View.GONE : View.VISIBLE);
        preview.setVisibility(has ? View.VISIBLE : View.GONE);
        toggle.setVisibility(has ? View.VISIBLE : View.GONE);
        saveBtn.setVisibility(has ? View.VISIBLE : View.GONE);
        shareBtn.setVisibility(has ? View.VISIBLE : View.GONE);
        pickBtn.setIcon(LinearIcons.PHOTO);
        if (has) {
            // 更换截图降级为 48dp 次要图标圆钮，把主视觉权重让给「保存到相册」
            pickBtn.setLabel("");
            pickBtn.setAccent(false);
            pickBtn.setPrimary(false);
            pickBtn.setContentDescription("更换截图");
            int screenDp = getResources().getConfiguration().screenWidthDp;
            int avail = screenDp - 32;   // content 左右各 16dp padding
            int saveW = Math.max(114, Math.min(148, avail - 58 * 3));
            pickBtn.setLayoutParams(circleLpFirst());
            toggle.setLayoutParams(circleLp());
            shareBtn.setLayoutParams(circleLp());
            saveBtn.setLayoutParams(capsuleLp(saveW));
        } else {
            pickBtn.setLabel("选择截图");
            pickBtn.setAccent(true);
            pickBtn.setPrimary(false);
            pickBtn.setContentDescription("选择截图");
            pickBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(172), dp(48)));
        }
        buttonPanel.requestLayout();
        refreshGlassBackdrop();
    }

    private LinearLayout.LayoutParams circleLpFirst() {
        return new LinearLayout.LayoutParams(dp(48), dp(48));
    }

    private LinearLayout.LayoutParams circleLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48));
        lp.setMargins(dp(10), 0, 0, 0);
        return lp;
    }

    private LinearLayout.LayoutParams capsuleLp(int widthDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(widthDp), dp(48));
        lp.setMargins(dp(10), 0, 0, 0);
        return lp;
    }

    /** 为背景为玻璃 Drawable / 无常驻背景的按钮加上按下缩小、抬起回弹的即时光学反馈。 */
    private void installPressFeedback(final View v, final float downScale, final float downAlpha) {
        if (v == null) return;
        v.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View view, int l, int t, int r, int b,
                                       int ol, int ot, int or, int ob) {
                view.setPivotX(view.getWidth() * 0.5f);
                view.setPivotY(view.getHeight() * 0.5f);
            }
        });
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    view.animate().cancel();
                    view.animate().scaleX(downScale).scaleY(downScale).alpha(downAlpha)
                            .setDuration(70)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    long dur = action == MotionEvent.ACTION_UP ? 165 : 110;
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(dur)
                            .setInterpolator(new OvershootInterpolator(1.15f))
                            .start();
                }
                return false;
            }
        });
    }

    /** 点击按钮 / 选项时的清脆触感反馈：优先走系统触感引擎（小米线性马达短促“咔哒”），失败时退回 8ms 满幅震动。 */
    private void haptic(View v) {
        View src = v != null ? v : getWindow().getDecorView();
        boolean ok = src.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
        if (ok) return;
        try {
            Vibrator vib = null;
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager vm = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                if (vm != null) vib = vm.getDefaultVibrator();
            } else {
                vib = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (vib != null && vib.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) {
                    vib.vibrate(VibrationEffect.createOneShot(8, 255));
                } else {
                    vib.vibrate(8);
                }
            }
        } catch (Throwable ignored) { }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    // 接收从相册/其他 App 分享进来的图片，以及文件管理「打开方式」传入的图片
    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        Uri uri = null;
        if (Intent.ACTION_VIEW.equals(action)) {
            uri = intent.getData();
            if (uri == null) uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        } else if (Intent.ACTION_SEND.equals(action)) {
            uri = intent.getData();
            if (uri == null) uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        }
        if (uri == null) return;
        loadShotAsync(uri);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从文件管理/相册选择器等外部页面返回后，按最新窗口方向与 insets 重新应用布局
        if (root != null) {
            applyLayoutMode(isLandscapeWide());
            if (placeholder != null) placeholder.setModel(modelId, isLandscapeWide());
            root.requestApplyInsets();
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // 系统深浅色或横竖屏等配置切换时，机型弹窗不保留旧主题/旧锚点位置，立即收起并复位
        if (modelMenuOpen || (modelPopup != null && modelPopup.isShowing())) {
            dismissModelMenu();
        }
        applyLayoutMode(isLandscapeWide());
        if (root != null) root.requestApplyInsets();
        boolean sysDark = isSystemDark();
        if (sysDark != darkUi) {
            // App 深浅色只跟随系统，不受留白色彩开关影响
            darkUi = sysDark;
            applyUi();
        }
        // 平板横竖屏切换后，动态占位框同步切换到对应机型横/竖屏轮廓
        if (placeholder != null) {
            placeholder.setModel(modelId,
                    isLandscapeWide());
        }
    }

    private boolean isSystemDark() {
        int mode = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    private int uiSurfaceColor() {
        return darkUi ? 0xFF121212 : Color.WHITE;
    }

    private int uiTextColor() {
        return darkUi ? 0xFFF2F2F2 : 0xFF1A1A1A;
    }

    /** 当前合成用留白模式：彩色自动取色延伸 / 纯白 / 纯黑。 */
    private int composeBg() {
        if (bgMode == BG_MODE_WHITE) return Color.WHITE;
        if (bgMode == BG_MODE_BLACK) return Color.BLACK;
        return ShellComposer.BG_AUTO;
    }

    private void applyUi() {
        root.setDarkUi(darkUi);
        refreshGlassBackdrop();
        header.setBackgroundColor(Color.TRANSPARENT);
        title.setTextColor(uiTextColor());
        title.setLetterSpacing(-0.02f);
        styleModelBtn();
        if (toggle != null) toggle.setUiDark(darkUi);
        if (preview != null) preview.setDarkUi(darkUi);
        if (placeholder != null) placeholder.setDarkUi(darkUi);
        // 按钮由 GlassButtonView 通过 AGSL RuntimeShader 在应用层自绘柔光/折射玻璃材质（低版本自动回退）
        float d = getResources().getDisplayMetrics().density;
        pickBtn.setGlass(darkUi, dp(24), d);
        saveBtn.setGlass(darkUi, dp(24), d);
        shareBtn.setGlass(darkUi, dp(24), d);
        int tcOn = darkUi ? 0xFFFFFFFF : 0xFF111827;
        int tcOff = darkUi ? 0x66FFFFFF : 0x66111827;
        pickBtn.setLabelColors(tcOn, tcOff);
        shareBtn.setLabelColors(tcOn, tcOff);
        // 保存主按钮（方案 2 蓝调磨砂玻璃）：深色蓝玻璃配浅冷白字，浅色深石板蓝灰配纯白字
        int saveOn = darkUi ? 0xFFEFF6FF : 0xFFFFFFFF;
        int saveOff = darkUi ? 0x80EFF6FF : 0x99FFFFFF;
        saveBtn.setLabelColors(saveOn, saveOff);
        applySystemBars();
    }

    /** 场景/主题/布局变化后重建玻璃采样底图，并让所有玻璃控件立即重绘。 */
    private void refreshGlassBackdrop() {
        GlassBackdrop.refresh();
        if (preview != null) preview.invalidate();
        if (root != null) root.invalidate();
    }

    /** 统一控件圆角（按钮 / 弹窗 / 选项共用，HyperOS 柔性玻璃大圆角）。 */
    private int uiRadius() {
        return dp(20);
    }

    /**
     * 柔性玻璃材质背景（含按压缩放水波纹）：selected=true 为选中态玻璃选项。
     * 圆角统一取 uiRadius()，与弹窗卡片、按钮完全一致。
     */
    private Drawable glassBg(boolean selected) {
        return new GlassDrawable(uiRadius(),
                getResources().getDisplayMetrics().density, darkUi, selected);
    }

    /** 机型列表等浮层专用：深灰蓝/冷灰蓝微透磨砂面板（应用层背景模糊 + 细霜面颗粒），外框圆角 18dp。 */
    private Drawable panelGlass(boolean selected) {
        GlassDrawable g = new GlassDrawable(dp(18),
                getResources().getDisplayMetrics().density, darkUi, selected);
        g.setPanel(true);
        g.setPanelBlur(true);
        return g;
    }

    /** 机型菜单选中项：同心圆角 12dp（18dp 外框 - 6dp 内边距），微透磨砂品牌蓝选中态（唯一带背景模糊的层级）。 */
    private Drawable menuSelectedBg() {
        GlassDrawable g = new GlassDrawable(dp(12),
                getResources().getDisplayMetrics().density, darkUi, true);
        g.setPanel(true);
        g.setPanelBlur(true);
        return g;
    }

    /**
     * 适配小米澎湃OS 全面屏手势提示线（小白条/底部横条）沉浸：
     * - 内容延伸到导航栏区域（LAYOUT_HIDE_NAVIGATION），导航栏背景透明，底部透出当前留白底色；
     * - 手势提示线颜色随留白底色切换：白底用深色提示线（LIGHT_NAVIGATION_BAR），黑底用浅色提示线；
     * - 关闭 Android 10+ 的导航栏强制对比度蒙层，避免底部出现半透明灰条。
     */
    private void applySystemBars() {
        Window win = getWindow();
        win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        // 统一走全屏边到边布局：状态栏/手势条区域均透明，由 App 自己按 insets 留出内边距；
        // 标题栏背景（uiSurfaceColor）延伸到状态栏下方，标题本体在状态栏下方 56dp 区域内居中。
        win.setStatusBarColor(Color.TRANSPARENT);
        win.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 28) {
            win.setNavigationBarDividerColor(Color.TRANSPARENT);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            win.setNavigationBarContrastEnforced(false);
        }
        View decor = win.getDecorView();
        int flags = decor.getSystemUiVisibility();
        flags |= View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
        flags |= View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
        flags |= View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (Build.VERSION.SDK_INT >= 23) {
            if (darkUi) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
        }
        if (Build.VERSION.SDK_INT >= 26) {
            // 手势条透明悬浮在统一工作台背景上，图标深浅跟随界面深浅色
            if (darkUi) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        decor.setSystemUiVisibility(flags);
    }

    /**
     * 单个开关循环控制三种留白色彩：彩色（截图取色延伸）/ 白色 / 黑色。
     * 只重合成留白与预览，不切换 App 整体深浅色模式。
     */
    private void setBgMode(int mode) {
        if (mode < 0 || mode > 2) mode = BG_MODE_COLOR;
        if (bgMode == mode) return;
        bgMode = mode;
        if (toggle != null) {
            toggle.setMode(mode, true);
            toggle.setContentDescription("留白模式：" + BG_MODE_NAMES[mode]);
        }
        if (lastShot == null) return;
        // 切换留白时不再把分享/保存置为 disabled（旧做法会触发 0.35 透明 + 弱化玻璃，叠在大图缓存队列后像“消失”）
        // 保持按钮完整可见，仅用 bgRecomposing 暂存点击，等新成图回调后恢复交互
        bgRecomposing = true;
        recompose();
    }

    /** 合成异常时恢复按钮可用状态，避免后台线程异常导致后续点击全部失效。 */
    private void recoverButtons(final int seq) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || seq != composeSeq) return;
                bgRecomposing = false;
                boolean has = result != null;
                saveBtn.setEnabled(has);
                shareBtn.setEnabled(has);
            }
        });
    }

    private void recompose() {
        final Bitmap shot = lastShot;
        if (shot == null) return;
        final int seq = ++composeSeq;
        final int bg = composeBg();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                if (seq != composeSeq) return;
                final ShellComposer.ComposeOutput co;
                try {
                    co = ShellComposer.composeOutputs(MainActivity.this, shot, bg);
                    if (co == null) {
                        recoverButtons(seq);
                        return;
                    }
                } catch (Throwable t) {
                    recoverButtons(seq);
                    return;
                }
                if (seq != composeSeq) return;
                final Bitmap out = co.export;
                final Uri pendingShare = ShareFileProvider.newPendingShareUri(MainActivity.this);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || seq != composeSeq) return;
                        applySystemBars();
                        result = out;
                        resultPng = null;
                        cachedShareUri = null;
                        pendingShareUri = pendingShare;
                        cacheRunning = true;
                        preview.setModel(modelId);
                        preview.setNeutralShadow(bg == Color.WHITE);
                        preview.setMockup(co.preview);
                        GlassBackdrop.setColorSource(co.preview);
                        refreshGlassBackdrop();
                        bgRecomposing = false;
                        saveBtn.setEnabled(true);
                        shareBtn.setEnabled(true);
                    }
                });
                final Bitmap cachedOut = out;
                cacheWorker.execute(new Runnable() {
                    @Override
                    public void run() {
                        cacheResult(cachedOut, seq, pendingShare);
                    }
                });
            }
        });
    }

    private void pickImage() {
        // 固定从相册选图，不弹来源选择；显式指定相册包名，避免系统按历史选择/默认处理打开文件管理。
        Intent album = new Intent(Intent.ACTION_PICK,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        album.setType("image/*");
        String galleryPkg = findGalleryPackage(album);
        if (galleryPkg != null) {
            album.setPackage(galleryPkg);
            startActivityForResult(album, REQ_PICK);
            return;
        }
        // 找不到相册 ACTION_PICK 入口时，Android 13+ 使用系统照片选择器
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                Intent picker = new Intent(MediaStore.ACTION_PICK_IMAGES);
                picker.setType("image/*");
                startActivityForResult(picker, REQ_PICK);
                return;
            } catch (Throwable ignored) {}
        }
        startActivityForResult(album, REQ_PICK);
    }

    /** 只从相册/图库类应用里挑处理 ACTION_PICK 的入口，排除文件管理。 */
    private String findGalleryPackage(Intent album) {
        try {
            List<ResolveInfo> list = getPackageManager()
                    .queryIntentActivities(album, PackageManager.MATCH_DEFAULT_ONLY);
            String fallback = null;
            for (ResolveInfo ri : list) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg == null || pkg.equals(getPackageName())) continue;
                String low = pkg.toLowerCase();
                if (low.contains("documents") || low.contains("file")
                        || low.contains("explorer")) continue;
                if (low.equals("com.miui.gallery")) return pkg;
                if (fallback == null && (low.contains("gallery") || low.contains("photo"))) {
                    fallback = pkg;
                }
            }
            return fallback;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            loadShotAsync(data.getData());
        }
    }

    /** 后台解码 → 自动识机 → 套壳，完成后回主线程刷新预览（点击“选择截图”后不卡界面）。 */
    private void loadShotAsync(final Uri uri) {
        final int bg = composeBg();
        final int seq = ++composeSeq;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                if (seq != composeSeq) return;
                final Bitmap shot;
                final int auto;
                final ShellComposer.ComposeOutput co;
                try {
                    shot = ImageDecoder.decodeCorrected(MainActivity.this, uri);
                    if (shot == null) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (!isFinishing()) Toast.makeText(MainActivity.this, "图片读取失败", Toast.LENGTH_SHORT).show();
                            }
                        });
                        return;
                    }
                    auto = ShellComposer.autoPickModel(MainActivity.this, shot);
                    co = ShellComposer.composeOutputs(MainActivity.this, shot, bg);
                    if (co == null) {
                        recoverButtons(seq);
                        return;
                    }
                } catch (Throwable t) {
                    recoverButtons(seq);
                    return;
                }
                if (seq != composeSeq) return;
                final Bitmap out = co.export;
                final Uri pendingShare = ShareFileProvider.newPendingShareUri(MainActivity.this);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || seq != composeSeq) return;
                        lastShot = shot;
                        applyLayoutMode(isLandscapeWide());
                        if (auto != modelId) {
                            modelId = auto;
                            updateModelBtnText();
                        }
                        placeholder.setModel(modelId,
                                isLandscapeWide());
                        updateActionVisibility();
                        applySystemBars();
                        result = out;
                        resultPng = null;
                        cachedShareUri = null;
                        pendingShareUri = pendingShare;
                        cacheRunning = true;
                        preview.setModel(modelId);
                        preview.setNeutralShadow(bg == Color.WHITE);
                        preview.setMockup(co.preview);
                        GlassBackdrop.setColorSource(co.preview);
                        refreshGlassBackdrop();
                        bgRecomposing = false;
                        saveBtn.setEnabled(true);
                        shareBtn.setEnabled(true);
                        if (composeBg() != bg) recompose();
                    }
                });
                final Bitmap cachedOut = out;
                cacheWorker.execute(new Runnable() {
                    @Override
                    public void run() {
                        cacheResult(cachedOut, seq, pendingShare);
                    }
                });
            }
        });
    }

    // ---------- 套壳合成 ----------

    private Bitmap compose(Bitmap shot) {
        return ShellComposer.compose(this, shot, composeBg());
    }

    /** 后台预编码 PNG 并预写分享缓存文件，点击“保存/分享”时零等待直接触发。 */
    private void cacheResult(final Bitmap out, final int seq, final Uri target) {
        if (seq != composeSeq) {
            ShareFileProvider.abandonShare(target);
            return;
        }
        byte[] pngTemp;
        boolean ok;
        try {
            pngTemp = encodePng(out);
            // 编码期间可能已切换新图，写入前再校验，避免旧任务清掉新图缓存
            if (seq != composeSeq) {
                ShareFileProvider.abandonShare(target);
                return;
            }
            ok = ShareFileProvider.writeShareBytesTo(getApplicationContext(), pngTemp, target);
        } catch (Throwable t) {
            ShareFileProvider.abandonShare(target);
            ok = false;
            pngTemp = null;
        }
        final byte[] png = pngTemp;
        if (seq != composeSeq) return;
        final boolean success = ok;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || seq != composeSeq || result != out) return;
                cacheRunning = false;
                if (pendingShareUri == target) pendingShareUri = null;
                if (success) {
                    resultPng = png;
                    cachedShareUri = target;
                } else if (cachedShareUri == null) {
                    Toast.makeText(MainActivity.this, "分享缓存生成失败", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private static byte[] encodePng(Bitmap bmp) {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream(
                Math.max(1024, bmp.getByteCount() / 2));
        bmp.compress(Bitmap.CompressFormat.PNG, 100, bos);
        return bos.toByteArray();
    }

    // ---------- 保存 ----------

    private void saveResult() {
        final Bitmap out = result;
        if (out == null || bgRecomposing) return;
        final byte[] cached = resultPng;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                String msg;
                int len = Toast.LENGTH_SHORT;
                try {
                    byte[] data = cached != null ? cached : encodePng(out);
                    String name = "PadMini_" + System.currentTimeMillis() + ".png";
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                    v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                    if (Build.VERSION.SDK_INT >= 29) {
                        v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PadMiniShell");
                    }
                    Uri uri = getContentResolver().insert(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                    OutputStream os = getContentResolver().openOutputStream(uri);
                    os.write(data);
                    os.close();
                    msg = "已保存到相册";
                } catch (Exception e) {
                    msg = "保存失败：" + e.getMessage();
                    len = Toast.LENGTH_LONG;
                }
                final String fm = msg;
                final int fl = len;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing()) Toast.makeText(MainActivity.this, fm, fl).show();
                    }
                });
            }
        });
    }

    // 快捷分享：成品图写入私有缓存，直接通过 content:// 发给其他应用，不落相册
    private void shareResult() {
        final Bitmap out = result;
        if (bgRecomposing) return;
        if (out == null) {
            Toast.makeText(this, "请先选择截图", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri ready = cachedShareUri;
        if (ready != null && ShareFileProvider.exists(this, ready)) {
            launchShare(ready);
            return;
        }
        // 预写缓存还在进行：直接把对应的 pending 链接交给 Chooser，立刻弹出；
        // 目标应用稍后 openFile 时若文件尚未写完，Provider 会等待编码完成再返回。
        if (cacheRunning && pendingShareUri != null) {
            launchShare(pendingShareUri);
            return;
        }
        // 没有可用缓存：申请新链接、后台写入，同时立刻拉起分享面板
        final int seq = composeSeq;
        final Uri target = ShareFileProvider.newPendingShareUri(this);
        final byte[] cached = resultPng;
        cachedShareUri = null;
        pendingShareUri = target;
        resultPng = null;
        cacheRunning = true;
        cacheWorker.execute(new Runnable() {
            @Override
            public void run() {
                if (seq != composeSeq) {
                    ShareFileProvider.abandonShare(target);
                    return;
                }
                boolean ok;
                if (cached != null) {
                    ok = ShareFileProvider.writeShareBytesTo(getApplicationContext(), cached, target);
                } else {
                    ok = ShareFileProvider.prepareShareFileTo(getApplicationContext(), out, target);
                }
                if (seq != composeSeq) return;
                final boolean success = ok;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || seq != composeSeq) return;
                        cacheRunning = false;
                        if (pendingShareUri == target) pendingShareUri = null;
                        if (success) {
                            cachedShareUri = target;
                        } else {
                            Toast.makeText(MainActivity.this, "分享失败", Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        });
        launchShare(target);
    }

    private void launchShare(Uri shareUri) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("image/png");
        i.putExtra(Intent.EXTRA_STREAM, shareUri);
        // 显式写入 ClipData：系统 Chooser 只迁移 ClipData/data 的 URI 授权，
        // 仅放 EXTRA_STREAM 时小米互传/OPPO互传可能拿不到读取权限或元信息。
        i.setClipData(ClipData.newUri(getContentResolver(), "Just Shell 截图", shareUri));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        Intent chooser = Intent.createChooser(i, "分享给好友");
        chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(chooser);
    }

    private int dp(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void updateModelBtnText() {
        if (modelBtn != null) {
            modelBtn.setText(ShellComposer.modelDisplayName(modelId));
        }
    }

    private void styleModelBtn() {
        if (modelBtn == null) return;
        modelBtn.setBackground(glassBg(false));
        modelBtn.setClipToOutline(false);
        modelBtn.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        modelBtn.setElevation(darkUi ? 0f : (1.2f * getResources().getDisplayMetrics().density));
        if (Build.VERSION.SDK_INT >= 28) {
            int sc = darkUi ? 0x00000000 : 0xFF5B6B82;
            modelBtn.setOutlineSpotShadowColor(sc);
            modelBtn.setOutlineAmbientShadowColor(sc);
        }
        int color = darkUi ? 0xFFF2F2F2 : 0xFF111827;
        modelBtn.setTextColor(color);
        // 箭头保持 65% 透明度，视觉比机型文字更克制
        int chevronColor = darkUi ? 0xA6FFFFFF : 0xA6111827;
        modelChevron = new ChevronDrawable(chevronColor,
                getResources().getDisplayMetrics().density);
        modelChevron.setExpanded(modelMenuOpen, false);
        modelBtn.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, modelChevron, null);
        modelBtn.setCompoundDrawablePadding(dp(4));
    }

    /** 抓取当前工作台整页画面（1/8 缩略软件绘制）并做两轮盒式模糊，用于弹窗的全屏背景模糊。 */
    private Bitmap captureGlobalBlur() {
        if (host == null || host.getWidth() <= 0 || host.getHeight() <= 0) return null;
        try {
            int sw = Math.max(2, Math.round(host.getWidth() / 8f));
            int sh = Math.max(2, Math.round(host.getHeight() / 8f));
            Bitmap small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            c.scale(sw / (float) host.getWidth(), sh / (float) host.getHeight());
            host.draw(c);
            int[] px = new int[sw * sh];
            small.getPixels(px, 0, sw, 0, 0, sw, sh);
            small.recycle();
            int radius = Math.max(3,
                    Math.round(18f * getResources().getDisplayMetrics().density / 8f));
            for (int pass = 0; pass < 2; pass++) {
                GlassDrawable.boxBlur(px, sw, sh, radius, true);
                GlassDrawable.boxBlur(px, sw, sh, radius, false);
            }
            Bitmap out = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            out.setPixels(px, 0, sw, 0, 0, sw, sh);
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 弹出机型列表：18dp 圆角微透磨砂浮层卡片 + 12dp 同心圆角选中块，当前机型右侧品牌蓝 ✓。
     * 行高统一 42dp，菜单展开时右上角箭头翻转 180° 向上，收起时复位。
     */
    private void showModelList() {
        if (modelPopup != null && modelPopup.isShowing()) {
            modelPopup.dismiss();
            return;
        }
        final PopupWindow[] holder = new PopupWindow[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(6);
        box.setPadding(pad, pad, pad, pad);
        box.setBackground(panelGlass(false));

        for (int i = 0; i < ShellComposer.MODEL_COUNT; i++) {
            final int id = i;
            // 自动切到 18 Pro 背屏壳时，菜单仍只有 6 个原选项；高亮对应的 Xiaomi 18 Pro
            final boolean sel = (i == modelId)
                    || (modelId == ShellComposer.MODEL_MI18P_BACK && i == ShellComposer.MODEL_MI18P);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), 0, dp(14), 0);
            row.setBackground(sel ? menuSelectedBg() : null);
            row.setContentDescription(ShellComposer.MODEL_NAMES[i] + (sel ? "，已选中" : ""));

            TextView name = new TextView(this);
            name.setText(ShellComposer.MODEL_NAMES[i]);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            name.setGravity(Gravity.CENTER_VERTICAL);
            name.setSingleLine(true);
            name.setIncludeFontPadding(false);
            name.setTextColor(darkUi ? (sel ? 0xFFFFFFFF : 0xFFD0D4DC)
                    : (sel ? 0xFF10233F : 0xFF4B5563));
            name.setTypeface(sel ? android.graphics.Typeface.DEFAULT_BOLD
                    : android.graphics.Typeface.DEFAULT);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            row.addView(name, nameLp);

            // ✓ 固定占位在最右侧并染品牌蓝，切换长短机型名时锚点不漂移
            TextView check = new TextView(this);
            check.setText("\u2713");
            check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            check.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            check.setIncludeFontPadding(false);
            check.setGravity(Gravity.CENTER);
            check.setTextColor(darkUi ? 0xFF60A5FA : 0xFF2563EB);
            check.setVisibility(sel ? View.VISIBLE : View.INVISIBLE);
            LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(dp(20),
                    LinearLayout.LayoutParams.MATCH_PARENT);
            row.addView(check, checkLp);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    haptic(v);
                    selectModel(id);
                    if (holder[0] != null) holder[0].dismiss();
                }
            });
            installPressFeedback(row, 0.97f, 0.92f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
            lp.setMargins(0, dp(1), 0, dp(1));
            box.addView(row, lp);
        }

        // 关键修复：把全屏透明触摸层做进弹窗窗口内部，弹窗窗口本身覆盖全屏、卡片在其中按锚点定位。
        // 旧方案「小尺寸非焦点 PopupWindow + Activity 内遮罩」在部分 ROM 上外部触摸不会透传给下层窗口，
        // 导致点空白区域收不起弹窗；现在所有外部点击都由同一窗口内的遮罩接管，不再依赖系统 ACTION_OUTSIDE。
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.TRANSPARENT);
        // 全局背景模糊：弹窗展开时把当前整页画面缩略快照做软件盒式模糊铺满全屏，
        // 首帧即模糊、不依赖 ROM 窗口 blur-behind（HyperOS 有淡入延迟），卡片与选中行再叠应用层磨砂。
        Bitmap globalBlurBmp = captureGlobalBlur();
        if (globalBlurBmp != null) {
            ImageView globalBlurView = new ImageView(this);
            globalBlurView.setScaleType(ImageView.ScaleType.FIT_XY);
            globalBlurView.setImageBitmap(globalBlurBmp);
            globalBlurView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            overlay.addView(globalBlurView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        box.setClickable(true);   // 吃掉卡片内边距区域的点击，避免落到下方遮罩误关闭

        View scrim = new View(this);
        scrim.setClickable(true);
        scrim.setFocusable(false);
        scrim.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    if (modelBtn != null) {
                        int[] loc = new int[2];
                        modelBtn.getLocationOnScreen(loc);
                        float x = event.getRawX(), y = event.getRawY();
                        boolean onModelBtn = x >= loc[0] && x <= loc[0] + modelBtn.getWidth()
                                && y >= loc[1] && y <= loc[1] + modelBtn.getHeight();
                        if (onModelBtn) haptic(modelBtn);
                    }
                    if (holder[0] != null) holder[0].dismiss();
                }
                return true;
            }
        });
        overlay.addView(scrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        int w = dp(190);
        final FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                w, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.gravity = Gravity.TOP | Gravity.START;
        overlay.addView(box, cardLp);

        final PopupWindow pw = new PopupWindow(overlay,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, false);
        pw.setOutsideTouchable(false);
        pw.setFocusable(false);
        pw.setTouchable(true);
        pw.setBackgroundDrawable(new ColorDrawable(0x00000000));
        pw.setElevation(dp(16));
        holder[0] = pw;
        modelPopup = pw;
        pw.setOnDismissListener(new PopupWindow.OnDismissListener() {
            @Override
            public void onDismiss() {
                modelMenuOpen = false;
                modelPopup = null;
                if (modelChevron != null) modelChevron.setExpanded(false, true);
            }
        });
        // 先把卡片藏起来：窗后模糊参数写入窗口后还需一次窗口重排/合成才生效，
        // 若直接显示会先出现一帧未模糊的清晰背景再变糊，即肉眼可见的「模糊延迟」。
        // 流程改为：窗口上屏 → 写入模糊 + 校正卡片位置 → 下一帧再淡入卡片，模糊与卡片同时出现。
        box.setVisibility(View.INVISIBLE);
        box.setAlpha(0f);
        pw.showAtLocation(host, Gravity.TOP | Gravity.START, 0, 0);
        // 弹窗真正上屏后再按屏幕坐标反算卡片位置：右侧对齐机型按钮所在标题栏右边（留 14dp），
        // 顶部落在标题栏下沿之下 8dp；用 overlay 实际屏幕原点校正，兼容状态栏/异形屏/不同 ROM 的窗口起点差异。
        overlay.post(new Runnable() {
            @Override
            public void run() {
                if (!pw.isShowing() || header == null) return;
                if (!overlay.isLaidOut() || overlay.getWidth() == 0) {
                    overlay.post(this);   // 等窗口完成首次布局拿到真实屏幕原点再定位
                    return;
                }
                int[] rootLoc = new int[2];
                overlay.getLocationOnScreen(rootLoc);
                int[] hLoc = new int[2];
                header.getLocationOnScreen(hLoc);
                int rightGap = dp(14);
                int left = hLoc[0] + header.getWidth() - rightGap - w;
                if (left < hLoc[0] + dp(12)) left = hLoc[0] + dp(12);
                int top = hLoc[1] + header.getHeight() + dp(8);
                cardLp.leftMargin = left - rootLoc[0];
                cardLp.topMargin = top - rootLoc[1];
                box.setLayoutParams(cardLp);
                // 面板磨砂由 GlassDrawable 在应用层采样模糊（首帧绘制即带模糊），这里直接等一帧淡入卡片
                overlay.postOnAnimation(new Runnable() {
                    @Override
                    public void run() {
                        if (!pw.isShowing() || box.getVisibility() == View.VISIBLE) return;
                        box.setVisibility(View.VISIBLE);
                        box.setAlpha(0f);
                        box.animate().alpha(1f).setDuration(110).start();
                    }
                });
            }
        });
        modelMenuOpen = true;
        if (modelChevron != null) modelChevron.setExpanded(true, true);
    }

    /** 配置变化时强制收起机型菜单：同时复位弹窗引用、遮罩与下拉箭头，避免残留半展开状态。 */
    private void dismissModelMenu() {
        PopupWindow p = modelPopup;
        if (p != null && p.isShowing()) {
            p.dismiss();
        }
        modelPopup = null;
        modelMenuOpen = false;
        if (modelChevron != null) modelChevron.setExpanded(false, false);
    }

    @Override
    public void onBackPressed() {
        if (modelPopup != null && modelPopup.isShowing()) {
            modelPopup.dismiss();
            return;
        }
        super.onBackPressed();
    }

    private void selectModel(int id) {
        if (id == modelId) return;
        modelId = id;
        ShellComposer.setModel(this, id);
        updateModelBtnText();
        placeholder.setModel(id, isLandscapeWide());
        refreshGlassBackdrop();
        if (lastShot != null) recompose();
    }

    /** 机型胶囊尾部细长雪佛龙，替代字体三角 ▾，1.5dp 线性描边；菜单展开时旋转 180° 向上。 */
    private static class ChevronDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private final int color;
        private float rotation = 0f;
        private ValueAnimator anim;

        ChevronDrawable(int color, float density) {
            this.color = color;
            this.density = density;
        }

        void setExpanded(boolean expanded, boolean animate) {
            float target = expanded ? 180f : 0f;
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
            if (!animate) {
                rotation = target;
                invalidateSelf();
                return;
            }
            if (rotation == target) return;
            anim = ValueAnimator.ofFloat(rotation, target);
            anim.setDuration(220);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    rotation = (Float) a.getAnimatedValue();
                    invalidateSelf();
                }
            });
            anim.start();
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width(), h = b.height();
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(Math.max(1f, 1.4f * density));
            canvas.save();
            canvas.rotate(rotation, b.left + w * 0.5f, b.top + h * 0.5f);
            Path p = new Path();
            p.moveTo(b.left + w * 0.22f, b.top + h * 0.38f);
            p.lineTo(b.left + w * 0.5f, b.top + h * 0.64f);
            p.lineTo(b.left + w * 0.78f, b.top + h * 0.38f);
            canvas.drawPath(p, paint);
            canvas.restore();
        }

        @Override
        public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return (int) (10 * density + 0.5f); }
        @Override public int getIntrinsicHeight() { return (int) (10 * density + 0.5f); }
    }

    /** 标题右侧「微信快速分享」状态小点：星光蓝开启微信好友分享，冷灰蓝关闭走系统分享。 */
    private class QuickDot extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean checked = false;

        QuickDot(Context ctx) {
            super(ctx);
            setClickable(true);
            setFocusable(true);
        }

        void setChecked(boolean c) {
            checked = c;
            setContentDescription("微信快速分享：" + (checked ? "已开启" : "已关闭"));
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(resolveSize(dp(48), widthMeasureSpec),
                    resolveSize(dp(48), heightMeasureSpec));
        }

        @Override
        protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            float cx = 7f * d;   // 视觉小点保持原位置/原大小，热区扩大到 48dp
            float cy = getHeight() / 2f;
            float r = 4.2f * d;
            paint.setStyle(Paint.Style.FILL);
            // 统一到「黑 + 灰白 + 冷蓝」色系：开启为偏冷星光蓝，关闭为低饱和冷灰蓝
            paint.setColor(checked ? 0xFF7DA8FF : 0xFF5B6B82);
            c.drawCircle(cx, cy, r, paint);
        }
    }

    /**
     * 底部留白色彩切换：与保存/分享同规格 48dp 圆形强调色玻璃图标按钮，单个开关循环三态：
     * 彩色（截图取色延伸）/ 白色（太阳）/ 黑色（月亮）。导入图片后才显示。
     * 切换只改变生成图留白色彩，不改变 App 深浅色；图标切换带旋转淡入淡出微动效。
     */
    private class BgToggle extends View {
        private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private GlassDrawable glass;
        private boolean darkUi = true;
        private int mode = 0;        // 当前目标模式：0 彩色 / 1 白色 / 2 黑色
        private int fromMode = 0;    // 动画起始模式
        private float progress = 1f; // 0..1 图标切换动画进度
        private ValueAnimator anim;

        BgToggle(Context ctx) {
            super(ctx);
            setClickable(true);
            setFocusable(true);
            setClipToOutline(false);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline outline) {
                    if (v.getWidth() <= 0 || v.getHeight() <= 0) return;
                    float r = Math.min(dp(24), Math.min(v.getWidth(), v.getHeight()) * 0.5f);
                    outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
                }
            });
        }

        void setUiDark(boolean dark) {
            darkUi = dark;
            glass = new GlassDrawable(dp(24), getResources().getDisplayMetrics().density,
                    darkUi, false);
            glass.setHostView(this);
            glass.setAccent(false);
            glass.setPrimary(false);
            glass.setMuted(false);
            glass.setState(getDrawableState());
            if (getWidth() > 0 && getHeight() > 0) {
                glass.setBounds(0, 0, getWidth(), getHeight());
            }
            // 浅色模式：白色圆钮加极轻冷蓝灰短距投影，和主胶囊/机型胶囊保持同一悬浮层次
            setElevation(dark ? 0f : (1.2f * getResources().getDisplayMetrics().density));
            if (Build.VERSION.SDK_INT >= 28) {
                int sc = dark ? 0x00000000 : 0xFF5B6B82;
                setOutlineSpotShadowColor(sc);
                setOutlineAmbientShadowColor(sc);
            }
            invalidateOutline();
            invalidate();
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            if (glass != null) {
                glass.setState(getDrawableState());
                invalidate();
            }
        }

        void setMode(int m, boolean animate) {
            if (m < 0 || m > 2) m = 0;
            if (!animate) {
                if (anim != null) anim.cancel();
                mode = m;
                fromMode = m;
                progress = 1f;
                invalidate();
                return;
            }
            if (m == mode && progress >= 1f) return;
            if (anim != null) anim.cancel();
            fromMode = mode;
            mode = m;
            progress = 0f;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(320);
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    progress = (Float) a.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            setPivotX(w * 0.5f);
            setPivotY(h * 0.5f);
            if (glass != null) glass.setBounds(0, 0, w, h);
        }

        @Override
        public void setPressed(boolean pressed) {
            boolean changed = pressed != isPressed();
            super.setPressed(pressed);
            if (changed && isEnabled() && getWidth() > 0 && getHeight() > 0) {
                animate().cancel();
                float target = pressed ? 0.94f : 1f;
                animate().scaleX(target).scaleY(target)
                        .setDuration(pressed ? 70 : 165)
                        .setInterpolator(pressed ? new DecelerateInterpolator()
                                : new OvershootInterpolator(1.15f))
                        .start();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (glass == null) setUiDark(darkUi);
            if (glass != null) {
                glass.setBounds(0, 0, w, h);
                glass.draw(c);
            }
            float cx = w * 0.5f, cy = h * 0.5f;
            float iconSize = dp(20);
            int baseColor = darkUi ? 0xFFFFFFFF : 0xFF111827;
            if (progress < 1f) {
                drawModeIcon(c, fromMode, 1f - progress, progress * 120f,
                        cx, cy, iconSize, baseColor);
            }
            drawModeIcon(c, mode, progress, -(1f - progress) * 120f,
                    cx, cy, iconSize, baseColor);
        }

        private void drawModeIcon(Canvas c, int m, float alpha, float rotation,
                                  float cx, float cy, float iconSize, int baseColor) {
            int a = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
            if (a <= 0) return;
            int icon = m == BG_MODE_COLOR ? LinearIcons.COLOR
                    : (m == BG_MODE_WHITE ? LinearIcons.SUN : LinearIcons.MOON);
            c.save();
            c.rotate(rotation, cx, cy);
            iconPaint.setColor(baseColor);
            iconPaint.setAlpha(a);
            LinearIcons.draw(c, icon, cx, cy, iconSize, iconPaint, baseColor);
            c.restore();
        }
    }
}
