package vn.edu.lwd7071.androidfinalproject.data.local;

import android.content.Context;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

public final class ChatAttachmentFile {
    public static final int MAX_BYTES = 3 * 1024 * 1024;

    public record Staged(File file, String name, long bytes) {}

    private ChatAttachmentFile() {}

    private static File directory(Context context, String uid) {
        return new File(context.getNoBackupFilesDir(), "chat-upload-" + Uri.encode(uid));
    }

    public static Staged stage(Context context, String uid, String id, Uri source) throws IOException {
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
