package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.DialogInterface;
import android.view.LayoutInflater;
import android.view.View;
import androidx.fragment.app.Fragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.Arrays;
import java.util.function.BiConsumer;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.DialogCreatePollBinding;

/** Material 3 dialog to create a 2-4 option group poll. */
final class CreatePollDialog {
    private CreatePollDialog() {}

    static void show(Fragment host, BiConsumer<String, String> onCreate) {
        var b = DialogCreatePollBinding.inflate(LayoutInflater.from(host.requireContext()));
        var dialog = new MaterialAlertDialogBuilder(host.requireContext())
                .setTitle(R.string.poll_create)
                .setView(b.getRoot())
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.poll_send, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String question = String.valueOf(b.pollQuestion.getText()).trim();
            var options = Arrays.asList(
                    String.valueOf(b.pollOption1.getText()),
                    String.valueOf(b.pollOption2.getText()),
                    String.valueOf(b.pollOption3.getText()),
                    String.valueOf(b.pollOption4.getText()));
            String json = PollParser.toJson(question, options);
            if (json == null) {
                b.pollError.setText(R.string.poll_invalid);
                b.pollError.setVisibility(View.VISIBLE);
                return;
            }
            onCreate.accept(question, json);
            dialog.dismiss();
        }));
        dialog.show();
    }
}
