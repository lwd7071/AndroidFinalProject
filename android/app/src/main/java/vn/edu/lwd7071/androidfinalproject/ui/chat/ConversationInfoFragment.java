package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.core.view.ViewCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationPreference;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity;
import vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentConversationInfoBinding;
import vn.edu.lwd7071.androidfinalproject.ui.AvatarImage;
import vn.edu.lwd7071.androidfinalproject.ui.contacts.UserProfileFragmentArgs;
import vn.edu.lwd7071.androidfinalproject.ui.group.GroupInfoFragmentArgs;

/** Trang cài đặt & thông tin chi tiết cho từng cuộc trò chuyện (1-1 và nhóm). */
public final class ConversationInfoFragment extends Fragment {
    public static final String RESULT_KEY = "chat_info_action";
    public static final String RESULT_ACTION = "action";
    public static final String RESULT_MESSAGE_ID = "messageId";
    public static final String ACTION_SEARCH = "search";
    public static final String ACTION_SUMMARY = "summary";
    public static final String ACTION_JUMP = "jump";

    private FragmentConversationInfoBinding binding;
    private ChatRepository repository;
    private String conversationId;
    private ConversationEntity room;
    private ConversationPreference preference;
    private List<MessageEntity> pinned = Collections.emptyList();
    private boolean groupAdmin;
    private Consumer<Uri> photoResult;

    private final ActivityResultLauncher<PickVisualMediaRequest> photoPicker =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                var callback = photoResult;
                photoResult = null;
                if (callback != null && uri != null) callback.accept(uri);
            });

    public ConversationInfoFragment() {
        super(R.layout.fragment_conversation_info);
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        binding = FragmentConversationInfoBinding.bind(view);
        ViewCompat.setAccessibilityHeading(binding.infoTitle, true);
        ViewCompat.setAccessibilityHeading(binding.sectionCustomizeLabel, true);
        ViewCompat.setAccessibilityHeading(binding.sectionGroupLabel, true);
        ViewCompat.setAccessibilityHeading(binding.sectionPrivacyLabel, true);
        conversationId = ConversationInfoFragmentArgs.fromBundle(requireArguments()).getConversationId();
        var app = (ChatApplication) requireActivity().getApplication();
        repository = app.container().chat();
        if (repository == null || !repository.canDeliver()) {
            NavHostFragment.findNavController(this).popBackStack();
            return;
        }

        repository.observeConversation(conversationId).observe(getViewLifecycleOwner(), entity -> {
            room = entity;
            render();
        });
        repository.observeGroupAdmin(conversationId).observe(getViewLifecycleOwner(), admin -> {
            groupAdmin = Boolean.TRUE.equals(admin);
            render();
        });
        repository.observePreference(conversationId).observe(getViewLifecycleOwner(), pref -> {
            preference = pref;
            render();
        });
        repository.observePinned(conversationId).observe(getViewLifecycleOwner(), rows -> {
            pinned = rows == null ? Collections.emptyList() : rows;
            render();
        });

        binding.quickSearch.setOnClickListener(v -> returnWithAction(ACTION_SEARCH, null));
        binding.quickTheme.setOnClickListener(v -> openAppearance());
        binding.rowAppearance.setOnClickListener(v -> openAppearance());
        binding.quickMute.setOnClickListener(v -> showMuteDialog());
        binding.rowMute.setOnClickListener(v -> showMuteDialog());
        binding.rowPinned.setOnClickListener(v -> showPinnedDialog());
        binding.rowPoll.setOnClickListener(v -> openPollDialog());
        binding.rowSummary.setOnClickListener(v -> returnWithAction(ACTION_SUMMARY, null));
        binding.rowGroupManage.setOnClickListener(v -> openGroupManage());
        binding.rowArchive.setOnClickListener(v -> toggleArchive());
        binding.rowHideHistory.setOnClickListener(v -> confirmHideHistory());
    }

    private void render() {
        if (binding == null || room == null) return;
        boolean isGroup = "GROUP".equals(room.type());
        binding.infoTitle.setText(room.title());
        binding.infoSubtitle.setText(isGroup ? R.string.chat_info_group_subtitle : R.string.chat_info_direct_subtitle);

        binding.infoGroupAvatar.setVisibility(isGroup ? View.VISIBLE : View.GONE);
        binding.infoAvatar.setVisibility(isGroup ? View.GONE : View.VISIBLE);
        if (!isGroup) AvatarImage.bind(binding.infoAvatar, room.avatarUrl());

        // Nút nhanh đầu tiên: Thành viên (nhóm) hoặc Trang cá nhân (1-1).
        boolean hasPeer = !isGroup && room.peerUserId() != null && !room.peerUserId().isEmpty();
        binding.quickPrimary.setVisibility(isGroup || hasPeer ? View.VISIBLE : View.GONE);
        if (isGroup) {
            binding.quickPrimaryIcon.setImageResource(R.drawable.ic_contacts);
            binding.quickPrimaryLabel.setText(R.string.chat_info_quick_members);
            binding.quickPrimary.setOnClickListener(v -> openGroupManage());
        } else if (hasPeer) {
            binding.quickPrimaryIcon.setImageResource(R.drawable.ic_profile);
            binding.quickPrimaryLabel.setText(R.string.chat_info_quick_profile);
            binding.quickPrimary.setOnClickListener(v -> openPeerProfile(room.peerUserId()));
        }

        // Quyền đổi giao diện.
        boolean canEditTheme = !"ADMINS".equals(room.appearance().policy()) || groupAdmin;
        binding.quickTheme.setVisibility(canEditTheme ? View.VISIBLE : View.GONE);
        binding.rowAppearance.setVisibility(canEditTheme ? View.VISIBLE : View.GONE);

        // Nhóm & bình chọn.
        binding.rowPoll.setVisibility(isGroup ? View.VISIBLE : View.GONE);
        binding.rowSummary.setVisibility(isGroup && room.isRemoteCreated() ? View.VISIBLE : View.GONE);
        binding.sectionGroupLabel.setVisibility(isGroup ? View.VISIBLE : View.GONE);
        binding.sectionGroupCard.setVisibility(isGroup ? View.VISIBLE : View.GONE);

        // Tin nhắn đã ghim.
        if (pinned.isEmpty()) {
            binding.rowPinned.setText(R.string.chat_info_no_pinned);
            binding.rowPinned.setAlpha(0.6f);
        } else {
            binding.rowPinned.setText(getString(R.string.chat_info_pinned_count, pinned.size()));
            binding.rowPinned.setAlpha(1f);
        }

        // Trạng thái tắt thông báo & lưu trữ.
        boolean muted = isMuted(preference);
        int muteColor = ContextCompat.getColor(requireContext(), muted ? R.color.convo_accent : R.color.convo_text);
        ImageViewCompat.setImageTintList(binding.quickMuteIcon, ColorStateList.valueOf(muteColor));
        binding.quickMuteLabel.setText(muted ? R.string.chat_info_quick_muted : R.string.chat_info_quick_mute);
        binding.rowMute.setText(muted ? R.string.chat_info_muted_on : R.string.inbox_mute);

        boolean archived = preference != null && preference.archived();
        binding.rowArchive.setText(archived ? R.string.inbox_unarchive : R.string.inbox_archive);
    }

    private static boolean isMuted(ConversationPreference pref) {
        if (pref == null) return false;
        long until = pref.muteUntilMs();
        return until < 0 || until > System.currentTimeMillis();
    }

    private void openPeerProfile(String peerUid) {
        NavController nav = NavHostFragment.findNavController(this);
        nav.navigate(R.id.userProfileFragment, new UserProfileFragmentArgs.Builder(peerUid).build().toBundle());
    }

    private void openGroupManage() {
        NavController nav = NavHostFragment.findNavController(this);
        nav.navigate(R.id.groupInfoFragment, new GroupInfoFragmentArgs.Builder(conversationId).build().toBundle());
    }

    private void openAppearance() {
        if (room == null || repository == null) return;
        ChatAppearanceDialog.show(this, repository, room, groupAdmin, onPicked -> {
            photoResult = onPicked;
            photoPicker.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                    .build());
        });
    }

    private void showPinnedDialog() {
        if (pinned.isEmpty()) {
            Snackbar.make(binding.getRoot(), R.string.chat_info_no_pinned, Snackbar.LENGTH_SHORT).show();
            return;
        }
        var entries = pinned;
        String[] labels = entries.stream()
                .map(row -> row.text() == null ? "" : row.text())
                .toArray(String[]::new);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.chat_pinned)
                .setItems(labels, (dialog, position) ->
                        returnWithAction(ACTION_JUMP, entries.get(position).clientId()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void openPollDialog() {
        CreatePollDialog.show(this, (question, pollJson) -> {
            if (repository == null) return;
            repository.sendPoll(conversationId, question, pollJson, result -> {
                if (binding == null) return;
                if (result instanceof ApiResult.Success<?>) {
                    NavHostFragment.findNavController(this).popBackStack();
                } else {
                    Snackbar.make(binding.getRoot(), R.string.chat_action_error, Snackbar.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void showMuteDialog() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.inbox_mute)
                .setItems(new CharSequence[]{
                        getText(R.string.inbox_unmute),
                        getText(R.string.inbox_mute_hour),
                        getText(R.string.inbox_mute_eight),
                        getText(R.string.inbox_mute_day),
                        getText(R.string.inbox_mute_forever)
                }, (dialog, index) -> updatePreference("mute", new int[]{0, 1, 8, 24, -1}[index]))
                .show();
    }

    private void toggleArchive() {
        boolean archived = preference != null && preference.archived();
        updatePreference("archive", !archived);
    }

    private void confirmHideHistory() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.chat_hide_history)
                .setMessage(R.string.chat_hide_confirmation)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> updatePreference("hideHistory", true))
                .show();
    }

    private void updatePreference(String action, Object value) {
        if (repository == null) return;
        repository.changePreference(conversationId, action, value, result -> {
            if (binding == null) return;
            int msg = result instanceof ApiResult.Success<?> ? R.string.chat_info_updated : R.string.chat_action_error;
            Snackbar.make(binding.getRoot(), msg, Snackbar.LENGTH_SHORT).show();
        });
    }

    private void returnWithAction(String action, String messageId) {
        Bundle result = new Bundle();
        result.putString(RESULT_ACTION, action);
        if (messageId != null) result.putString(RESULT_MESSAGE_ID, messageId);
        getParentFragmentManager().setFragmentResult(RESULT_KEY, result);
        NavHostFragment.findNavController(this).popBackStack();
    }

    @Override
    public void onDestroyView() {
        photoResult = null;
        binding = null;
        super.onDestroyView();
    }
}
