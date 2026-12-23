package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import androidx.exifinterface.media.ExifInterface;

record WallpaperPhoto(Bitmap preview, byte[] jpeg) {
    static WallpaperPhoto load(ContentResolver resolver, Uri uri) throws IOException {
        var options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (var input = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        int largest = Math.max(options.outWidth, options.outHeight);
        if (largest <= 0 || largest > 30_000) throw new IOException("Invalid wallpaper size");
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (largest / options.inSampleSize > 3200) options.inSampleSize *= 2;
        Bitmap bitmap;
        try (var input = resolver.openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(input, null, options);
        }
        if (bitmap == null) throw new IOException("Invalid wallpaper image");
        try (var input = resolver.openInputStream(uri)) {
            var orientation = new ExifInterface(input);
            var transform = new Matrix();
            int value = orientation.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            switch (value) {
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> transform.postScale(-1f, 1f);
                case ExifInterface.ORIENTATION_FLIP_VERTICAL -> transform.postScale(1f, -1f);
                case ExifInterface.ORIENTATION_ROTATE_180 -> transform.postRotate(180);
                case ExifInterface.ORIENTATION_ROTATE_90 -> transform.postRotate(90);
                case ExifInterface.ORIENTATION_ROTATE_270 -> transform.postRotate(270);
                case ExifInterface.ORIENTATION_TRANSPOSE -> { transform.postScale(-1f, 1f); transform.postRotate(270); }
                case ExifInterface.ORIENTATION_TRANSVERSE -> { transform.postScale(-1f, 1f); transform.postRotate(90); }
                default -> { }
            }
            if (!transform.isIdentity()) {
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), transform, true);
            }
        } catch (IOException unsupportedMetadata) {
            // Some pickers provide valid images without EXIF metadata.
        }
        float scale = Math.min(1f, 1600f / Math.max(bitmap.getWidth(), bitmap.getHeight()));
        if (scale < 1f) bitmap = Bitmap.createScaledBitmap(bitmap,
                Math.max(1, Math.round(bitmap.getWidth() * scale)), Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
        var bytes = new ByteArrayOutputStream();
        for (int quality = 90; quality >= 35; quality -= 11) {
            bytes.reset();
            if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, bytes) && bytes.size() <= 1_000_000) {
                return new WallpaperPhoto(bitmap, bytes.toByteArray());
            }
        }
        throw new IOException("Wallpaper is too large");
    }
}
