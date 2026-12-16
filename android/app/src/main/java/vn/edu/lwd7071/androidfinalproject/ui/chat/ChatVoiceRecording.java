package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.Context;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.IOException;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.data.local.ChatAttachmentFile;

final class ChatVoiceRecording {
    private final AlertDialog dialog;

    private ChatVoiceRecording(AlertDialog dialog) {
        this.dialog = dialog;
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

        long startedAt = SystemClock.elapsedRealtime();
        boolean[] send = {false};
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.chat_attach_audio)
                .setMessage(R.string.chat_recording_in_progress)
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
                usable[0] = SystemClock.elapsedRealtime() - startedAt >= 1000 && file.length() > 0;
            } catch (RuntimeException error) {
                usable[0] = false;
            } finally {
                recorder.release();
            }
        };
        Runnable finishAtLimit = () -> {
            stop.run();
            dialog.setMessage(context.getString(R.string.chat_recording_finished));
        };
        dialog.setOnDismissListener(view -> {
            handler.removeCallbacks(finishAtLimit);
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
        handler.postDelayed(finishAtLimit, 120_000);
        return new ChatVoiceRecording(dialog);
    }

    void cancel() {
        dialog.dismiss();
    }
}
