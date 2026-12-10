package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.DialogDemoAttachmentBinding;

public final class DemoAttachmentDialog extends DialogFragment {
    static DemoAttachmentDialog newInstance(DemoAttachment attachment) {
        var dialog = new DemoAttachmentDialog();
        Bundle args = new Bundle();
        args.putString("attachment", attachment.name());
        dialog.setArguments(args);
        return dialog;
    }

    @NonNull @Override public Dialog onCreateDialog(Bundle savedInstanceState) {
        var attachment = DemoAttachment.valueOf(requireArguments().getString("attachment"));
        var builder = new MaterialAlertDialogBuilder(requireContext()).setTitle(attachment.title)
                .setPositiveButton(android.R.string.ok, null);
        if (attachment == DemoAttachment.MISSING_PHOTO) return builder.setMessage(attachment.detail).create();

        var preview = DialogDemoAttachmentBinding.inflate(LayoutInflater.from(builder.getContext()));
        if (attachment == DemoAttachment.PHOTO) {
            preview.demoAttachmentImage.setImageResource(attachment.image);
            preview.demoAttachmentImage.setVisibility(View.VISIBLE);
        } else {
            preview.demoAttachmentText.setText(R.string.chat_demo_file_body);
            preview.demoAttachmentText.setVisibility(View.VISIBLE);
        }
        return builder.setView(preview.getRoot()).create();
    }
}
