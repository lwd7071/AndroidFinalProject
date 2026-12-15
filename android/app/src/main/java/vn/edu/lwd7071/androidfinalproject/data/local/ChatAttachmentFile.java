package vn.edu.lwd7071.androidfinalproject.data.local;

import android.content.Context;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.IOException;

public final class ChatAttachmentFile {
    public static final int MAX_BYTES = 3 * 1024 * 1024;

    public record Staged(File file, String name, long bytes) {}

    private ChatAttachmentFile() {}

    private static File directory(Context context, String uid) {
        return new File(context.getNoBackupFilesDir(), "chat-upload-" + Uri.encode(uid));
    }

    public static Staged stage(Context context, String uid, String id, Uri source) throws IOException {
        return stage(context, uid, id, source, MAX_BYTES);
    }

    public static Staged stage(Context context, String uid, String id, Uri source, int limit) throws IOException {
        var resolver = context.getContentResolver();
        String name = "attachment";
        try (var cursor = resolver.query(source, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) {
                name = cursor.getString(0).replaceAll("[\\p{Cntrl}/\\\\]", "_").trim();
                if (name.isEmpty()) name = "attachment";
            }
        }
        if (name.length() > 255) name = name.substring(0, name.offsetByCodePoints(0, 127));
        File folder = directory(context, uid);
        if (!folder.mkdirs() && !folder.isDirectory()) throw new IOException("Attachment storage unavailable");
        File file = new File(folder, id);
        long size = vn.edu.lwd7071.androidfinalproject.core.MediaFileHelper.copyUri(context, source, file, limit);
        return new Staged(file, name, size);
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
