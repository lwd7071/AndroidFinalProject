package vn.edu.lwd7071.androidfinalproject.core;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import androidx.exifinterface.media.ExifInterface;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;

public final class MediaFileHelper {
    public static final int MAX_MEDIA_BYTES = 20_000_000;

    private MediaFileHelper() {}

    public static long copyUri(Context context, Uri source, File destination, long limit) throws IOException {
        boolean complete = false;
        try {
            long size;
            try (var input = context.getContentResolver().openInputStream(source);
                 var output = Files.newOutputStream(destination.toPath())) {
                if (input == null) throw new IOException("Attachment unavailable");
                size = copyBounded(input, output, limit);
            }
            complete = true;
            return size;
        } catch (SecurityException revoked) {
            throw new IOException("Attachment access revoked", revoked);
        } finally {
            if (!complete) destination.delete();
        }
    }

    static long copyBounded(InputStream input, OutputStream output, long limit) throws IOException {
        long size = 0;
        byte[] buffer = new byte[8192];
        for (int count; (count = input.read(buffer)) != -1;) {
            if (count > limit - size) throw new IOException("Attachment too large");
            output.write(buffer, 0, count);
            size += count;
        }
        if (size == 0) throw new IOException("Empty attachment");
        return size;
    }

    public static void resizeJpeg(File source, File output, int maxEdge, long maxBytes) throws IOException {
        if (source.equals(output) || maxEdge <= 0) throw new IllegalArgumentException("Invalid resize arguments");
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(source.getPath(), options);
        int edge = Math.max(options.outWidth, options.outHeight);
        if (edge <= 0) throw new IOException("Invalid image");
        options.inSampleSize = 1;
        while (edge / options.inSampleSize / 2 >= maxEdge) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        var exif = new ExifInterface(source);
        Bitmap decoded = BitmapFactory.decodeFile(source.getPath(), options);
        if (decoded == null) throw new IOException("Invalid image");

        Matrix matrix = new Matrix();
        if (exif.isFlipped()) matrix.setScale(-1f, 1f);
        matrix.postRotate(exif.getRotationDegrees());
        float scale = Math.min(1f, (float) maxEdge / Math.max(decoded.getWidth(), decoded.getHeight()));
        matrix.postScale(scale, scale);
        Bitmap resized = decoded;
        boolean complete = false;
        try {
            resized = Bitmap.createBitmap(decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), matrix, true);
            try (var stream = Files.newOutputStream(output.toPath())) {
                if (!resized.compress(Bitmap.CompressFormat.JPEG, 85, stream)) throw new IOException("JPEG encode failed");
            }
            if (output.length() == 0 || output.length() > maxBytes) throw new IOException("Image exceeds the limit");
            complete = true;
        } finally {
            if (resized != decoded) resized.recycle();
            decoded.recycle();
            if (!complete) output.delete();
        }
    }
}
