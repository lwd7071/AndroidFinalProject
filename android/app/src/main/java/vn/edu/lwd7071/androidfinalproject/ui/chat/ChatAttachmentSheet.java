package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import vn.edu.lwd7071.androidfinalproject.databinding.SheetChatAttachmentsBinding;

/** Single-tier Material bottom sheet for chat media attachments (UI_SPEC §4.4). */
public final class ChatAttachmentSheet extends BottomSheetDialogFragment {
    public static final String TAG = "chat-attachment-sheet";
    public static final String REQUEST_KEY = "chat-attachment-action";
    public static final String RESULT_ACTION = "action";

    public enum Action { IMAGE, CAMERA, AUDIO, VIDEO, FILE, LOCATION }

    private SheetChatAttachmentsBinding binding;

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = SheetChatAttachmentsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ViewCompat.setAccessibilityHeading(binding.attachSheetTitle, true);
        binding.attachOptionImage.setOnClickListener(v -> choose(Action.IMAGE));
        binding.attachOptionCamera.setOnClickListener(v -> choose(Action.CAMERA));
        binding.attachOptionAudio.setOnClickListener(v -> choose(Action.AUDIO));
        binding.attachOptionVideo.setOnClickListener(v -> choose(Action.VIDEO));
        binding.attachOptionFile.setOnClickListener(v -> choose(Action.FILE));
        binding.attachOptionLocation.setOnClickListener(v -> choose(Action.LOCATION));
    }

    private void choose(Action action) {
        Bundle result = new Bundle();
        result.putString(RESULT_ACTION, action.name());
        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
        dismiss();
    }

    @Override public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
