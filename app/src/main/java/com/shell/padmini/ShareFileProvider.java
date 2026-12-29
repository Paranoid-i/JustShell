package com.shell.padmini;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 轻量文件分享 Provider：把 App 私有缓存目录里的成品图以 content:// 形式
 * 暴露给其他应用（微信等）读取，无需写入相册。不依赖 androidx/support 库。
 */
public class ShareFileProvider extends ContentProvider {

    public static final String AUTHORITY = "com.shell.padmini.fileprovider";

    /** 尚未写完的分享文件名：Chooser 可先立刻拉起，目标应用 openFile 时再等文件落盘。 */
    private static final Object PENDING_LOCK = new Object();
    private static final Set<String> PENDING = new HashSet<>();

    /** 清理旧分享缓存，只保留当前这一次分享的文件，避免缓存占用累积。 */
    private static void cleanupSharesExcept(File dir, String keepName) {
        File[] old = dir.listFiles();
        if (old == null) return;
        for (File f : old) {
            String n = f.getName();
            if ((n.startsWith("share_") || n.endsWith(".tmp")) && !n.equals(keepName)) f.delete();
        }
    }

    private static boolean isPending(String name) {
        synchronized (PENDING_LOCK) {
            return PENDING.contains(name);
        }
    }

    /** 申请一个立即可用的分享链接，文件内容随后由 writeShareBytesTo/prepareShareFileTo 写入。 */
    public static Uri newPendingShareUri(Context ctx) {
        String name = "share_" + System.currentTimeMillis() + ".png";
        synchronized (PENDING_LOCK) {
            PENDING.add(name);
        }
        return Uri.parse("content://" + AUTHORITY + "/" + name);
    }

    private static void finishPending(String name) {
        synchronized (PENDING_LOCK) {
            PENDING.remove(name);
            PENDING_LOCK.notifyAll();
        }
    }

    /** 目标应用读取前若文件尚未写完，在这里等待编码完成（最多 20 秒）。 */
    private static void awaitPending(String name) {
        long deadline = System.currentTimeMillis() + 20000L;
        synchronized (PENDING_LOCK) {
            while (PENDING.contains(name)) {
                long remain = deadline - System.currentTimeMillis();
                if (remain <= 0) break;
                try {
                    PENDING_LOCK.wait(remain);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    public static void abandonShare(Uri uri) {
        if (uri == null) return;
        String name = uri.getLastPathSegment();
        if (name != null) finishPending(name);
    }

    /** 把已编码好的 PNG 字节写入指定分享链接对应的缓存文件，并唤醒等待中的读取方。 */
    public static boolean writeShareBytesTo(Context ctx, byte[] png, Uri uri) {
        String name = uri == null ? null : uri.getLastPathSegment();
        if (name == null || name.contains("..") || name.contains("/")) return false;
        try {
            File dir = ctx.getCacheDir();
            cleanupSharesExcept(dir, name);
            File tmp = new File(dir, name + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            fos.write(png);
            fos.close();
            File f = new File(dir, name);
            if (f.exists()) f.delete();
            if (!tmp.renameTo(f)) {
                tmp.delete();
                return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            finishPending(name);
        }
    }

    /** 把成品图编码写入指定分享链接对应的缓存文件，并唤醒等待中的读取方。 */
    public static boolean prepareShareFileTo(Context ctx, Bitmap bmp, Uri uri) {
        String name = uri == null ? null : uri.getLastPathSegment();
        if (name == null || name.contains("..") || name.contains("/")) return false;
        try {
            File dir = ctx.getCacheDir();
            cleanupSharesExcept(dir, name);
            File tmp = new File(dir, name + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.close();
            File f = new File(dir, name);
            if (f.exists()) f.delete();
            if (!tmp.renameTo(f)) {
                tmp.delete();
                return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            finishPending(name);
        }
    }

    /** 兼容旧调用：写入一份新的 PNG 字节分享缓存。 */
    public static Uri writeShareBytes(Context ctx, byte[] png) {
        Uri u = newPendingShareUri(ctx);
        return writeShareBytesTo(ctx, png, u) ? u : null;
    }

    /** 兼容旧调用：写入一份新的成品图分享缓存。 */
    public static Uri prepareShareFile(Context ctx, Bitmap bmp) {
        Uri u = newPendingShareUri(ctx);
        return prepareShareFileTo(ctx, bmp, u) ? u : null;
    }

    /** 校验分享链接对应的缓存文件仍然存在且非空。 */
    public static boolean exists(Context ctx, Uri uri) {
        if (ctx == null || uri == null) return false;
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("..") || name.contains("/")) return false;
        File f = new File(ctx.getCacheDir(), name);
        return f.exists() && f.length() > 0;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        // 小米互传 / OPPO 互传等会先查询 DISPLAY_NAME 与 SIZE 获取文件名和大小；
        // 之前返回 null 会导致目标应用拿不到元信息而无法发起局域网互传。
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("..") || name.contains("/")) return null;
        File f = new File(getContext().getCacheDir(), name);
        // 文件还在后台编码时也要能返回文件名等元信息，不能卡住 Chooser 弹出。
        if (!f.exists() && !isPending(name)) return null;
        if (projection == null) {
            projection = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        }
        String[] cols = new String[projection.length];
        Object[] vals = new Object[projection.length];
        String display = friendlyName(name);
        for (int i = 0; i < projection.length; i++) {
            String col = projection[i];
            cols[i] = col;
            if (OpenableColumns.DISPLAY_NAME.equals(col)) vals[i] = display;
            else if (OpenableColumns.SIZE.equals(col)) vals[i] = f.exists() ? f.length() : null;
            else vals[i] = null;
        }
        MatrixCursor c = new MatrixCursor(cols, 1);
        c.addRow(vals);
        return c;
    }

    private static String friendlyName(String name) {
        try {
            if (name.startsWith("share_") && name.endsWith(".png")) {
                long ts = Long.parseLong(name.substring(6, name.length() - 4));
                SimpleDateFormat fmt = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);
                return "JustShell_" + fmt.format(new Date(ts)) + ".png";
            }
        } catch (Exception ignore) {
        }
        return name;
    }

    @Override
    public String getType(Uri uri) {
        return "image/png";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection,
                      String[] selectionArgs) {
        return 0;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("..") || name.contains("/")) {
            throw new FileNotFoundException("非法文件: " + uri);
        }
        awaitPending(name);
        File f = new File(getContext().getCacheDir(), name);
        if (!f.exists() || f.length() <= 0) {
            throw new FileNotFoundException("文件不存在: " + uri);
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }
}
