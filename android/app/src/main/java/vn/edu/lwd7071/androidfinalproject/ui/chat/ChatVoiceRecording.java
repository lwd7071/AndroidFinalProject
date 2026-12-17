package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.Context;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.LayoutInflater;

import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.IOException;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatAttachmentFile;
import vn.edu.lwd7071.androidfinalproject.databinding.DialogVoiceRecordingBinding;

/** Dialog ghi âm tin nhắn thoại với đồng hồ đếm thời gian và thanh tiến độ trực quan. */
final class ChatVoiceRecording {
    static final long MAX_DURATION_MS = 120_000L;
    private final AlertDialog dialog;

    private ChatVoiceRecording(AlertDialog dialog) {
        this.dialog = dialog;
    }

    static String formatTimer(long elapsedMs) {
        long clampedSec = Math.min(MAX_DURATION_MS / 1000L, Math.max(0L, elapsedMs / 1000L));
        long mins = clampedSec / 60L;
        long secs = clampedSec % 60L;
        return String.format(java.util.Locale.ROOT, "%02d:%02d", mins, secs);
    }

    static boolean isUsableDuration(long elapsedMs, long fileBytes) {
        return elapsedMs >= 1000L && fileBytes > 0L;
    }

    @SuppressWarnings("deprecation")
    static ChatVoiceRecording show(Context context, Consumer<File> finished, IntConsumer feedback) {
        final File file;
        try {
            file = ChatAttachmentFile.createCapture(context, "voice-", ".m4a");
        } catch (IOException unavailable) {
            feedback.accept(R.string.chat_recording_error);
            return null;
        }
        MediaRecorder recorder = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(context) : new MediaRecorder();
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(64_000);
            recorder.setAudioSamplingRate(44_100);
            recorder.setOutputFile(file.getPath());
            recorder.prepare();
            recorder.start();
        } catch (IOException | RuntimeException unavailable) {
            recorder.release();
            file.delete();
            feedback.accept(R.string.chat_recording_error);
            return null;
        }

        var b = DialogVoiceRecordingBinding.inflate(LayoutInflater.from(context));
        long startedAt = SystemClock.elapsedRealtime();
        boolean[] send = {false};
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.chat_attach_audio)
                .setView(b.getRoot())
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.chat_send, (view, button) -> send[0] = true)
                .create();

        Handler handler = new Handler(Looper.getMainLooper());
        boolean[] stopped = {false};
        boolean[] usable = {false};
        Runnable stop = () -> {
            if (stopped[0]) return;
            stopped[0] = true;
            try {
                recorder.stop();
                usable[0] = isUsableDuration(SystemClock.elapsedRealtime() - startedAt, file.length());
            } catch (RuntimeException error) {
                usable[0] = false;
            } finally {
                recorder.release();
            }
        };

        Runnable tick = new Runnable() {
            @Override public void run() {
                if (stopped[0] || !dialog.isShowing()) return;
                long elapsed = SystemClock.elapsedRealtime() - startedAt;
                b.recordingTimer.setText(formatTimer(elapsed));
                b.recordingProgress.setProgress((int) Math.min(MAX_DURATION_MS / 1000L, elapsed / 1000L));
                if (elapsed >= MAX_DURATION_MS) {
                    stop.run();
                    b.recordingDot.setAlpha(0.35f);
                    b.recordingMessage.setText(R.string.chat_recording_finished);
                    return;
                }
                handler.postDelayed(this, 250);
            }
        };

        dialog.setOnDismissListener(view -> {
            handler.removeCallbacksAndMessages(null);
            stop.run();
            if (send[0] && usable[0]) {
                finished.accept(file);
            } else {
                file.delete();
                if (send[0]) feedback.accept(R.string.chat_recording_too_short);
                finished.accept(null);
            }
        });
        dialog.show();
        handler.post(tick);
        return new ChatVoiceRecording(dialog);
    }

    void cancel() {
        dialog.dismiss();
    }
}
