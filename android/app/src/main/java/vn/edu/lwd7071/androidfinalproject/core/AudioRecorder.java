package vn.edu.lwd7071.androidfinalproject.core;

import android.content.Context;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;

public final class AudioRecorder implements AutoCloseable {
    private MediaRecorder recorder;
    private File output;
    private long startedAt;

    @SuppressWarnings("deprecation")
    public void start(Context context, File target) throws IOException {
        close();
        output = target;
        try {
            recorder = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(context) : new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(64_000);
            recorder.setOutputFile(target.getPath());
            recorder.setMaxFileSize(MediaFileHelper.MAX_MEDIA_BYTES);
            recorder.prepare();
            recorder.start();
            startedAt = SystemClock.elapsedRealtime();
        } catch (IOException | RuntimeException failure) {
            close();
            throw new IOException("Microphone unavailable", failure);
        }
    }

    public File stop() throws IOException {
        if (recorder == null) throw new IOException("Recording has not started");
        long elapsed = SystemClock.elapsedRealtime() - startedAt;
        try {
            requireDuration(elapsed);
            recorder.stop();
            if (output.length() == 0 || output.length() > MediaFileHelper.MAX_MEDIA_BYTES) {
                throw new IOException("Invalid recording size");
            }
            File result = output;
            output = null;
            return result;
        } catch (RuntimeException failure) {
            throw new IOException("Recording could not be completed", failure);
        } finally {
            close();
        }
    }

    static void requireDuration(long millis) throws IOException {
        if (millis < 1000) throw new IOException("Recording must last at least one second");
    }

    @Override public void close() {
        if (recorder != null) {
            recorder.release();
            recorder = null;
        }
        if (output != null) {
            output.delete();
            output = null;
        }
    }
}
