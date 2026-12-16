package vn.edu.lwd7071.androidfinalproject.data.local;

import android.content.Context;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.ExecutionException;

public final class ChatAttachmentFile {
    public static final int MAX_BYTES = 3 * 1024 * 1024;

    public record Staged(File file, String name, long bytes) {}

    private ChatAttachmentFile() {}

    private static File directory(Context context, String uid) {
        return new File(context.getNoBackupFilesDir(), "chat-upload-" + Uri.encode(uid));
    }

    public static void validatePlayable(File file, String name, String mimeType) throws IOException {
        boolean audio = "audio/mp4".equals(mimeType);
        String expected = audio ? ".m4a" : ".mp4";
        if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(expected)) throw new IOException("Unsupported media file");
        var extractor = new android.media.MediaExtractor();
        try {
            extractor.setDataSource(file.getPath());
            for (int index = 0; index < extractor.getTrackCount(); index++) {
                var track = extractor.getTrackFormat(index);
                String codec = track.getString(android.media.MediaFormat.KEY_MIME);
                if (codec != null && codec.startsWith(audio ? "audio/" : "video/")
                        && track.containsKey(android.media.MediaFormat.KEY_DURATION)
                        && track.getLong(android.media.MediaFormat.KEY_DURATION) >= (audio ? 1_000_000L : 1L)) return;
            }
            throw new IOException("Media track unavailable");
        } finally {
            extractor.release();
        }
    }

    public static File createCapture(Context context, String prefix, String extension) throws IOException {
        File directory = new File(context.getCacheDir(), "chat-captures");
        if (!directory.mkdirs() && !directory.isDirectory()) throw new IOException("Capture storage unavailable");
        File[] expired = directory.listFiles(file -> System.currentTimeMillis() - file.lastModified() > 86_400_000L);
        if (expired != null) for (File file : expired) discard(file.getPath());
        return File.createTempFile(prefix, extension, directory);
    }

    public static Staged stage(Context context, String uid, String id, Uri source) throws IOException {
        var resolver = context.getContentResolver();
        String name = null;
        if ("file".equals(source.getScheme()) && source.getPath() != null) {
            name = new File(source.getPath()).getName();
        } else {
            try (var cursor = resolver.query(source, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
            }
        }
        name = name == null ? "" : name.replaceAll("[\\p{Cntrl}/\\\\]", "_").trim();
        if (name.isEmpty()) name = "attachment";
        if (name.length() > 255) name = name.substring(0, name.offsetByCodePoints(0, 127));
        File folder = directory(context, uid);
        if (!folder.mkdirs() && !folder.isDirectory()) throw new IOException("Attachment storage unavailable");
        File file = new File(folder, id);
        if ((context.getPackageName() + ".chat-camera").equals(source.getAuthority())) {
            return stageCamera(context, source, file, name);
        }
        boolean complete = false;
        try (var input = resolver.openInputStream(source); var output = Files.newOutputStream(file.toPath())) {
            if (input == null) throw new IOException("Attachment unavailable");
            byte[] buffer = new byte[8192];
            int size = 0;
            for (int count; (count = input.read(buffer)) != -1;) {
                size += count;
                if (size > MAX_BYTES) throw new IOException("Attachment too large");
                output.write(buffer, 0, count);
            }
            if (size == 0) throw new IOException("Empty attachment");
            output.close();
            complete = true;
            return new Staged(file, name, size);
        } catch (IOException | RuntimeException failure) {
            complete = false;
            throw failure;
        } finally {
            if (!complete) discard(file.getPath());
        }
    }

    private static Staged stageCamera(Context context, Uri source, File file, String name) throws IOException {
        var request = com.bumptech.glide.Glide.with(context).asBitmap().load(source)
                .apply(com.bumptech.glide.request.RequestOptions.fitCenterTransform())
                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE)
                .skipMemoryCache(true).submit(1600, 1600);
        boolean complete = false;
        try {
            var photo = request.get(15, java.util.concurrent.TimeUnit.SECONDS);
            try (var output = Files.newOutputStream(file.toPath())) {
                if (!photo.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, output)) {
                    throw new IOException("Could not encode camera photo");
                }
            }
            long size = file.length();
            if (size <= 0 || size > MAX_BYTES) throw new IOException("Camera photo too large");
            complete = true;
            return new Staged(file, name, size);
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new IOException("Camera copy interrupted", cancelled);
        } catch (ExecutionException | java.util.concurrent.TimeoutException unavailable) {
            throw new IOException("Camera photo unavailable", unavailable);
        } finally {
            com.bumptech.glide.Glide.with(context).clear(request);
            if (!complete) discard(file.getPath());
        }
    }

    public static void discard(String path) {
        if (path != null) new File(path).delete();
    }

    public static void clear(Context context, String uid) {
        File directory = directory(context, uid);
        File[] files = directory.listFiles();
        if (files == null) return;
        for (File file : files) discard(file.getPath());
        directory.delete();
    }
}
