package com.shell.padmini;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Build;

import java.io.InputStream;

/** 图片解码 + EXIF 方向校正（MainActivity / ShareRelayActivity 共用）。 */
public class ImageDecoder {

    // 4096 以内（含 2K/4K 截图、平板 3200×2136 截图）按原分辨率解码，不再 2× 采样压缩导致套壳发虚
    private static final int MAX_DECODE_DIM = 4096;

    public static Bitmap decodeCorrected(Context ctx, Uri uri) {
        Bitmap raw;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream is = ctx.getContentResolver().openInputStream(uri);
            BitmapFactory.decodeStream(is, null, o);
            if (is != null) is.close();

            int sample = computeSample(o.outWidth, o.outHeight, MAX_DECODE_DIM);
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            o2.inPreferredConfig = Bitmap.Config.ARGB_8888;
            o2.inScaled = false;
            is = ctx.getContentResolver().openInputStream(uri);
            raw = BitmapFactory.decodeStream(is, null, o2);
            if (is != null) is.close();
        } catch (Exception e) {
            return null;
        }
        if (raw == null) return null;

        int orient = android.media.ExifInterface.ORIENTATION_NORMAL;
        if (Build.VERSION.SDK_INT >= 24) {
            try {
                InputStream es = ctx.getContentResolver().openInputStream(uri);
                android.media.ExifInterface ex = new android.media.ExifInterface(es);
                orient = ex.getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL);
                if (es != null) es.close();
            } catch (Exception ignore) {
            }
        }
        return applyExif(raw, orient);
    }

    private static Bitmap applyExif(Bitmap b, int orient) {
        Matrix m = new Matrix();
        switch (orient) {
            case android.media.ExifInterface.ORIENTATION_ROTATE_90:
                m.postRotate(90); break;
            case android.media.ExifInterface.ORIENTATION_ROTATE_180:
                m.postRotate(180); break;
            case android.media.ExifInterface.ORIENTATION_ROTATE_270:
                m.postRotate(270); break;
            case android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                m.postScale(-1, 1); break;
            case android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL:
                m.postScale(1, -1); break;
            case android.media.ExifInterface.ORIENTATION_TRANSPOSE:
                m.postRotate(90); m.postScale(-1, 1); break;
            case android.media.ExifInterface.ORIENTATION_TRANSVERSE:
                m.postRotate(270); m.postScale(-1, 1); break;
            default:
                return b;
        }
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    private static int computeSample(int w, int h, int maxDim) {
        int s = 1;
        while (w / s > maxDim || h / s > maxDim) s *= 2;
        return s;
    }
}