package com.shell.padmini;

import android.app.Activity;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/**
 * 外部分享的静默中转：透明无界面 Activity。
 * 从相册/其他 App 点分享选择本 App → 后台套壳 → 直接弹出分享面板发回微信等好友，
 * 全程无感，不需要手动选图或保存。
 */
public class ShareRelayActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handle(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handle(intent);
    }

    private void handle(final Intent intent) {
        if (intent == null) {
            finish();
            return;
        }
        Uri uri = intent.getData();
        if (uri == null) uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (uri == null) {
            finish();
            return;
        }
        final Uri src = uri;
        final boolean quickWeChat = ShellComposer.isQuickWeChatShare(this);
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap shot = ImageDecoder.decodeCorrected(ShareRelayActivity.this, src);
                if (shot == null) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(ShareRelayActivity.this,
                                    "图片读取失败", Toast.LENGTH_SHORT).show();
                            finish();
                        }
                    });
                    return;
                }
                // 按输入截屏比例自动适配机型后再套壳
                ShellComposer.autoPickModel(ShareRelayActivity.this, shot);
                // 外部分享同样默认依据输入截图取色，做留白色彩延伸
                Bitmap out = ShellComposer.compose(ShareRelayActivity.this, shot,
                        ShellComposer.BG_AUTO);
                final Uri shareUri = ShareFileProvider.prepareShareFile(ShareRelayActivity.this, out);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (shareUri != null && !isFinishing()) {
                            if (quickWeChat) shareToWeChat(shareUri);
                            else shareToSystem(shareUri);
                        }
                        finish();
                    }
                });
            }
        }).start();
    }

    private boolean isSystemDark() {
        int mode = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * 套壳完成后直接拉起微信「发送给朋友」好友分享页，不再弹系统分享面板。
     * 优先显式打开微信的图片分享 Activity（ShareImgUI），新版本微信若改了类名，
     * 再退回按包名定向的 ACTION_SEND；仅在未安装/无法唤起微信时回退系统分享。
     */
    private void shareToWeChat(Uri shareUri) {
        try {
            grantUriPermission("com.tencent.mm", shareUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
        }
        Intent send = buildImageSend(shareUri, true);
        send.setComponent(new ComponentName("com.tencent.mm",
                "com.tencent.mm.ui.tools.ShareImgUI"));
        send.addCategory(Intent.CATEGORY_DEFAULT);
        try {
            startActivity(send);
            return;
        } catch (Exception ignored) {
        }
        try {
            Intent pkgSend = buildImageSend(shareUri, true);
            pkgSend.setPackage("com.tencent.mm");
            pkgSend.addCategory(Intent.CATEGORY_DEFAULT);
            startActivity(pkgSend);
            return;
        } catch (Exception ignored) {
        }
        // 未安装微信或版本不兼容时，保留原系统分享兜底
        if (!shareToSystem(shareUri)) {
            Toast.makeText(this, "未安装微信", Toast.LENGTH_SHORT).show();
        }
    }

    /** 关闭「快速拉起微信」开关后，套壳完成直接拉起系统分享选择面板。 */
    private boolean shareToSystem(Uri shareUri) {
        try {
            Intent fallback = buildImageSend(shareUri, true);
            Intent chooser = Intent.createChooser(fallback, "分享给好友");
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(chooser);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private Intent buildImageSend(Uri shareUri, boolean withClip) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("image/png");
        i.putExtra(Intent.EXTRA_STREAM, shareUri);
        if (withClip) {
            i.setClipData(ClipData.newUri(getContentResolver(), "Just Shell 截图", shareUri));
        }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return i;
    }
}
