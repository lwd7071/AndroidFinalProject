package vn.edu.lwd7071.androidfinalproject.core;

import android.media.AudioAttributes;
import android.media.MediaPlayer;
import java.io.IOException;

public final class AudioPlayer implements AutoCloseable {
    private MediaPlayer player;
    private String messageId;

    public boolean isPlaying(String id) {
        return id.equals(messageId);
    }

    /** Call on the main thread. */
    public void play(String id, String source, Runnable onError) {
        close();
        try {
            var candidate = new MediaPlayer();
            player = candidate;
            messageId = id;
            candidate.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            candidate.setDataSource(source);
            candidate.setOnPreparedListener(ready -> {
                if (player == ready) ready.start();
            });
            candidate.setOnCompletionListener(done -> {
                if (player == done) close();
            });
            candidate.setOnErrorListener((failed, what, extra) -> {
                if (player == failed) {
                    close();
                    onError.run();
                }
                return true;
            });
            candidate.prepareAsync();
        } catch (IOException | RuntimeException failure) {
            close();
            onError.run();
        }
    }

    @Override public void close() {
        if (player != null) player.release();
        player = null;
        messageId = null;
    }
}
