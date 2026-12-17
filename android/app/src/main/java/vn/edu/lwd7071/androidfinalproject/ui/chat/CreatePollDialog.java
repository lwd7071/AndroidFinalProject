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
        android.text.TextWatcher clearError = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                b.pollError.setVisibility(View.GONE);
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        };
        b.pollQuestion.addTextChangedListener(clearError);
        b.pollOption1.addTextChangedListener(clearError);
        b.pollOption2.addTextChangedListener(clearError);
        b.pollOption3.addTextChangedListener(clearError);
        b.pollOption4.addTextChangedListener(clearError);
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
