package com.trendsurfing.lumina;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.FileOutputStream;
import java.io.InputStream;

/** 갤러리 사진을 정사각형 512px로 잘라 앱 안에 저장. */
final class Photos {
    private Photos() {}

    static Bitmap loadSquare(Context c, Uri uri, int target) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int sample = 1;
        while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= target) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        Bitmap b;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            b = BitmapFactory.decodeStream(in, null, o2);
        }
        if (b == null) return null;

        int rotate = 0;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in != null) {
                ExifInterface ex = new ExifInterface(in);
                int or = ex.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (or == ExifInterface.ORIENTATION_ROTATE_90) rotate = 90;
                else if (or == ExifInterface.ORIENTATION_ROTATE_180) rotate = 180;
                else if (or == ExifInterface.ORIENTATION_ROTATE_270) rotate = 270;
            }
        } catch (Exception ignored) {
        }

        int side = Math.min(b.getWidth(), b.getHeight());
        int x = (b.getWidth() - side) / 2, y = (b.getHeight() - side) / 2;
        Matrix m = new Matrix();
        float scale = side > target ? (float) target / side : 1f;
        m.postScale(scale, scale);
        if (rotate != 0) m.postRotate(rotate);
        return Bitmap.createBitmap(b, x, y, side, side, m, true);
    }

    static void save(Context c, Bitmap b) throws Exception {
        try (FileOutputStream out = new FileOutputStream(AvatarView.photoFile(c))) {
            b.compress(Bitmap.CompressFormat.JPEG, 92, out);
        }
    }
}
