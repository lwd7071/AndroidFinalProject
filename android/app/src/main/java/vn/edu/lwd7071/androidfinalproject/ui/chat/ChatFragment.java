package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.SavedStateHandleSupport;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.ViewModelInitializer;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.core.view.ViewCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.local.dao.ConversationDao.GroupSummaryRange;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentChatBinding;

public final class ChatFragment extends Fragment {
    private FragmentChatBinding binding;
    private ChatViewModel model;
    private com.google.android.material.appbar.MaterialToolbar toolbar;
    private boolean embedded;
    private String restoreAnchor;
    private int restoreOffset;
    private vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity room;
    private String callPeerUid;
    private String callPhone;
    private androidx.lifecycle.LiveData<vn.edu.lwd7071.androidfinalproject.model.User> callPeer;
    private boolean groupAdmin;
    private vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationPreference preference;
    private Runnable stopTyping;
    private Runnable stopPresence;
    private String presencePeerUid;
    private long lastTyping;
    private int newMessages;
    private boolean capturedReadMarker;
    private String firstUnread;
    private vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote.Position openedAt;
    private GroupSummaryRange summaryRange;
    private ChatSummaryDialog summaryDialog;
    private final android.os.Handler typingHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.Set<String> selected = new java.util.LinkedHashSet<>();
    private java.util.List<vn.edu.lwd7071.androidfinalproject.data.local.entity.MessageEntity> pinned =
            java.util.Collections.emptyList();
    private int wallpaperRequest;
    private String requestedAsset;
    private String attachmentToSave;
    private String pendingForwardText;
    private String pendingForwardAuthor;
    private androidx.recyclerview.widget.ItemTouchHelper swipeHelper;
    private java.io.File cameraPhoto;
    private ChatVoiceRecording voiceRecording;
    private ChatLocationLookup locationRequest;
    private final androidx.activity.result.ActivityResultLauncher<Uri> camera =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), saved -> {
                var file = cameraPhoto;
                cameraPhoto = null;
                if (file == null) return;
                if (saved && binding != null) queueAttachment(cameraUri(file), "IMAGE", file);
                else file.delete();
            });
    private final androidx.activity.result.ActivityResultLauncher<String[]> imagePicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> queueAttachment(uri, "IMAGE", null));
    private final androidx.activity.result.ActivityResultLauncher<String[]> attachmentPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> queueAttachment(uri, "FILE", null));
    private final androidx.activity.result.ActivityResultLauncher<String[]> videoPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> queueAttachment(uri, "VIDEO", null));
    private final androidx.activity.result.ActivityResultLauncher<String> microphonePermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (binding == null) return;
                if (granted) recordVoice();
                else attachmentFeedback(R.string.chat_microphone_permission_denied);
            });
    private final androidx.activity.result.ActivityResultLauncher<String> locationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (binding == null) return;
                if (granted) findLocation();
                else attachmentFeedback(R.string.chat_location_permission_denied);
            });
    private final androidx.activity.result.ActivityResultLauncher<String[]> preciseLocationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), permissions -> {
                if (binding == null) return;
                if (hasLocationPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)) findLocation();
                else attachmentFeedback(R.string.chat_location_permission_denied);
            });
    private final androidx.activity.result.ActivityResultLauncher<String> attachmentDestination =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/octet-stream"), uri -> {
                String id = attachmentToSave;
                attachmentToSave = null;
                if (uri != null && id != null && model != null && model.repository() != null) {
                    model.repository().downloadAttachment(conversationId(), id, false,
                            requireContext().getApplicationContext(), uri, result -> attachmentFeedback(
                                    result instanceof ApiResult.Success<?> ? R.string.chat_file_saved : R.string.chat_media_error));
                }
            });
    private java.util.function.Consumer<android.net.Uri> photoResult;
    private final androidx.activity.result.ActivityResultLauncher<androidx.activity.result.PickVisualMediaRequest> photoPicker =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(), uri -> {
                var callback = photoResult;
                photoResult = null;
                if (callback != null && uri != null) callback.accept(uri);
            });

    public ChatFragment() { super(R.layout.fragment_chat); }

    public static ChatFragment forPane(String conversationId) {
        var fragment = new ChatFragment();
        fragment.setArguments(new ChatFragmentArgs.Builder(conversationId).build().toBundle());
        return fragment;
    }

    public String conversationId() {
        return ChatFragmentArgs.fromBundle(requireArguments()).getConversationId();
    }

    private void showAttachment(DemoAttachment attachment) {
        var manager = getChildFragmentManager();
        if (!manager.isStateSaved() && manager.findFragmentByTag("demo-attachment") == null) {
            DemoAttachmentDialog.newInstance(attachment).showNow(manager, "demo-attachment");
        }
    }

    private void queueAttachment(Uri uri, String type, java.io.File capture) {
        if (uri == null || binding == null || model.repository() == null || !model.composerAvailable()) {
            if (capture != null) capture.delete();
            return;
        }
        String replyTo = model.replyToId();
        model.repository().sendAttachment(requireContext().getApplicationContext(), conversationId(), uri, type,
                replyTo, result -> {
                    if (capture != null) capture.delete();
                    attachmentQueued(replyTo, result, "VIDEO".equals(type)
                            ? R.string.chat_video_pick_error : R.string.chat_media_pick_error);
                });
    }

    private void attachmentQueued(String replyTo, ApiResult<String> result, int error) {
        if (binding == null) return;
        if (result instanceof ApiResult.Success<?>) {
            if (java.util.Objects.equals(replyTo, model.replyToId())) model.setReplyTo(null);
        } else attachmentFeedback(error);
    }

    private Uri cameraUri(java.io.File file) {
        return androidx.core.content.FileProvider.getUriForFile(requireContext(),
                requireContext().getPackageName() + ".chat-camera", file);
    }

    private void takePhoto() {
        if (cameraPhoto != null) return;
        try {
            cameraPhoto = vn.edu.lwd7071.androidfinalproject.data.local.ChatAttachmentFile
                    .createCapture(requireContext(), "photo-", ".jpg");
            camera.launch(cameraUri(cameraPhoto));
        } catch (ActivityNotFoundException | java.io.IOException | IllegalArgumentException unavailable) {
            if (cameraPhoto != null) cameraPhoto.delete();
            cameraPhoto = null;
            attachmentFeedback(R.string.chat_camera_unavailable);
        }
    }

    private void recordVoice() {
        if (voiceRecording != null) return;
        voiceRecording = ChatVoiceRecording.show(requireContext(), file -> {
            voiceRecording = null;
            if (file != null) queueAttachment(Uri.fromFile(file), "AUDIO", file);
        }, this::attachmentFeedback);
    }

    private void confirmLocationAccess() {
        if (locationRequest != null) return;
        var prompt = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.chat_attach_location)
                .setMessage(R.string.chat_location_permission_prompt)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.permission_action_continue, (dialog, which) -> {
                    if (binding == null) return;
                    String permission = android.Manifest.permission.ACCESS_COARSE_LOCATION;
                    if (hasLocationPermission(permission)) findLocation();
                    else locationPermission.launch(permission);
                });
        if (!hasLocationPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)) {
            prompt.setNeutralButton(R.string.chat_location_precise, (dialog, which) -> {
                if (binding == null) return;
                preciseLocationPermission.launch(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,
                        android.Manifest.permission.ACCESS_COARSE_LOCATION});
            });
        }
        prompt.show();
    }

    private boolean hasLocationPermission(String permission) {
        return androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), permission)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void findLocation() {
        if (locationRequest != null) return;
        boolean precise = hasLocationPermission(android.Manifest.permission.ACCESS_FINE_LOCATION);
        attachmentFeedback(R.string.chat_location_locating);
        locationRequest = new ChatLocationLookup(requireContext(), precise, location -> {
            locationRequest = null;
            if (binding == null) return;
            if (location == null) attachmentFeedback(R.string.chat_location_unavailable);
            else confirmLocation(location);
        });
        locationRequest.start();
    }

    private void cancelLocationRequest() {
        if (locationRequest == null) return;
        locationRequest.cancel();
        locationRequest = null;
    }

    private void confirmLocation(android.location.Location location) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.chat_location_confirm)
                .setMessage(String.format(java.util.Locale.ROOT, "%.5f, %.5f",
                        location.getLatitude(), location.getLongitude()))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.chat_send, (dialog, which) -> {
                    if (binding == null || !model.composerAvailable() || model.repository() == null) return;
                    String replyTo = model.replyToId();
                    model.repository().sendLocation(conversationId(), location, replyTo,
                            result -> attachmentQueued(replyTo, result, R.string.chat_location_unavailable));
                }).show();
    }

    private void chooseChatAttachment() {
        var manager = getChildFragmentManager();
        if (!manager.isStateSaved() && manager.findFragmentByTag(ChatAttachmentSheet.TAG) == null) {
            new ChatAttachmentSheet().show(manager, ChatAttachmentSheet.TAG);
        }
    }

    private void handleAttachmentAction(ChatAttachmentSheet.Action action) {
        if (binding == null) return;
        if (model.repository() == null || !model.repository().canDeliver()) {
            attachmentFeedback(R.string.chat_attach_demo_unavailable);
            return;
        }
        switch (action) {
            case IMAGE -> imagePicker.launch(new String[]{"image/jpeg", "image/png", "image/webp"});
            case FILE -> attachmentPicker.launch(new String[]{"*/*"});
            case CAMERA -> takePhoto();
            case AUDIO -> microphonePermission.launch(android.Manifest.permission.RECORD_AUDIO);
            case VIDEO -> videoPicker.launch(new String[]{"video/mp4"});
            case LOCATION -> confirmLocationAccess();
        }
    }

    private void openChatAttachment(ChatViewModel.Message message) {
        if ("LOCATION".equals(message.type())) {
            if (message.latitude() != null && message.longitude() != null) {
                var args = new vn.edu.lwd7071.androidfinalproject.ui.map.LocationMapFragmentArgs.Builder(
                        message.latitude().floatValue(), message.longitude().floatValue())
                        .build().toBundle();
                androidx.navigation.fragment.NavHostFragment.findNavController(this)
                        .navigate(R.id.locationMapFragment, args);
            } else attachmentFeedback(R.string.chat_media_error);
            return;
        }
        if ("VIDEO".equals(message.type()) || "AUDIO".equals(message.type())) {
            String source = message.localMediaPath() != null && !message.localMediaPath().isEmpty()
                    ? message.localMediaPath() : message.mediaUrl();
            var args = new vn.edu.lwd7071.androidfinalproject.ui.media.VideoPlayerFragmentArgs.Builder()
                    .setVideoUri(source)
                    .setConversationId(conversationId())
                    .setClientId(message.confirmed() && model.repository() != null && source == null ? message.id() : null)
                    .setAudio("AUDIO".equals(message.type()))
                    .setTitle("AUDIO".equals(message.type()) ? getString(R.string.chat_attach_audio)
                            : message.fileName() != null ? message.fileName() : message.text())
                    .build().toBundle();
            androidx.navigation.fragment.NavHostFragment.findNavController(this)
                    .navigate(R.id.videoPlayerFragment, args);
            return;
        }
        if ("IMAGE".equals(message.type())) {
            String subtitle = message.createdAt() > 0
                    ? android.text.format.DateFormat.getTimeFormat(requireContext()).format(message.createdAt()) : null;
            if (message.senderName() != null && !message.senderName().isEmpty()) {
                subtitle = subtitle == null ? message.senderName() : message.senderName() + " · " + subtitle;
            }
            var args = new vn.edu.lwd7071.androidfinalproject.ui.media.ImageViewerFragmentArgs.Builder()
                    .setConversationId(conversationId())
                    .setClientId(message.id())
                    .setLocalPath(message.localMediaPath())
                    .setTitle(message.fileName() != null ? message.fileName() : message.text())
                    .setSubtitle(subtitle)
                    .setShareText(message.shareContent())
                    .build().toBundle();
            androidx.navigation.fragment.NavHostFragment.findNavController(this)
                    .navigate(R.id.imageViewerFragment, args);
            return;
        }
        if (model.repository() == null || !message.confirmed()) {
            attachmentFeedback(R.string.chat_media_error);
            return;
        }
        if ("FILE".equals(message.type())) {
            attachmentToSave = message.id();
            attachmentDestination.launch(message.fileName() != null ? message.fileName() : message.text());
        }
    }

    private void attachmentFeedback(int message) {
        if (binding != null) Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_SHORT).show();
    }

    private void startForward(ChatViewModel.Message message, String text) {
        pendingForwardText = text;
        pendingForwardAuthor = message.senderName() != null && !message.senderName().trim().isEmpty()
                ? message.senderName().trim() : getString(R.string.app_name);
        var manager = getChildFragmentManager();
        if (!manager.isStateSaved() && manager.findFragmentByTag(ForwardTargetSheet.TAG) == null) {
            new ForwardTargetSheet().show(manager, ForwardTargetSheet.TAG);
        }
    }

    private void completeForward(String targetConversationId, String targetTitle) {
        String text = pendingForwardText;
        String author = pendingForwardAuthor;
        pendingForwardText = null;
        pendingForwardAuthor = null;
        if (binding == null || text == null || text.isEmpty() || targetConversationId == null) return;
        if (model.repository() == null || !model.repository().canDeliver()) {
            Snackbar.make(binding.getRoot(), getString(R.string.chat_forwarded_to, targetTitle), Snackbar.LENGTH_SHORT).show();
            return;
        }
        model.repository().forwardText(targetConversationId, text, author, result -> {
            if (binding == null) return;
            if (result instanceof ApiResult.Success<?>) {
                Snackbar.make(binding.getRoot(), getString(R.string.chat_forwarded_to, targetTitle), Snackbar.LENGTH_SHORT).show();
            } else Snackbar.make(binding.getRoot(), R.string.chat_action_error, Snackbar.LENGTH_SHORT).show();
        });
    }

    private void showMessageActions(ChatViewModel.Message message) {
        var labels = new java.util.ArrayList<CharSequence>();
        var actions = new java.util.ArrayList<Runnable>();
        String shareText = message.shareContent();
        if (!shareText.isEmpty()) {
            labels.add(getText(R.string.chat_copy));
            actions.add(() -> copyMessage(shareText));
            labels.add(getText(R.string.chat_share));
            actions.add(() -> shareMessage(shareText));
            if (message.unsentAt() == null && message.systemActor() == null) {
                labels.add(getText(R.string.chat_forward));
                actions.add(() -> startForward(message, shareText));
            }
        }
        if (message.confirmed() && message.unsentAt() == null && model.composerAvailable()) {
            labels.add(getText(R.string.chat_reply));
            actions.add(() -> model.setReplyTo(message.id()));
        }
        if (model.repository() != null && message.confirmed() && message.unsentAt() == null) {
            labels.add(getText(R.string.chat_hide));
            actions.add(() -> confirmHide(java.util.Collections.singletonList(message.id())));
            labels.add(getText(R.string.chat_select));
            actions.add(() -> toggleSelected(message));
            labels.add(getText(R.string.chat_react));
            actions.add(() -> pickReaction(message));
            if (room != null && (!"GROUP".equals(room.type()) || groupAdmin)) {
                boolean pinnedMessage = message.pinnedAt() != null;
                labels.add(getText(pinnedMessage ? R.string.chat_unpin_message : R.string.chat_pin_message));
                actions.add(() -> model.changeMessage(message, pinnedMessage ? "unpin" : "pin", null, () -> {}));
            }
            if (message.outgoing()) {
                if ("TEXT".equals(message.type()) && System.currentTimeMillis() - message.createdAt() < 48L * 60 * 60 * 1000) {
                    labels.add(getText(R.string.chat_edit));
                    actions.add(() -> editMessage(message));
                }
                labels.add(getText(R.string.chat_unsend));
                actions.add(() -> new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.chat_unsend_title)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.chat_unsend, (dialog, which) ->
                                model.changeMessage(message, "unsend", null, () -> {})).show());
            }
        }
        if (BuildConfig.DEMO_INBOX && model.repository() == null && message.status() == ChatViewModel.Status.SENT
                && message.unsentAt() == null && message.systemActor() == null) {
            labels.add(getText(R.string.chat_reply));
            actions.add(() -> model.setReplyTo(message.id()));
        }
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.chat_message_actions)
                .setItems(labels.toArray(new CharSequence[0]), (dialog, selection) -> actions.get(selection).run()).show();
    }

    private void toggleSelected(ChatViewModel.Message message) {
        if (!message.confirmed() || message.systemActor() != null) return;
        if (!selected.remove(message.id()) && selected.size() < 50) selected.add(message.id());
        binding.chatSelection.setText(getResources().getQuantityString(R.plurals.chat_selection, selected.size(), selected.size()));
        binding.chatSelection.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        if (binding.chatMessages.getAdapter() instanceof MessageAdapter adapter) adapter.select(selected);
    }

    private void confirmHide(java.util.List<String> ids) {
        if (ids.isEmpty()) return;
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.chat_hide)
                .setMessage(R.string.chat_hide_confirmation).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) ->
                        changePersonalHistory("hide", new org.json.JSONArray(ids))).show();
    }

    private void changePersonalHistory(String action, Object value) {
        model.repository().changePreference(conversationId(), action, value, result -> {
            if (binding == null) return;
            if (result instanceof vn.edu.lwd7071.androidfinalproject.core.ApiResult.Success<?>) {
                selected.clear();
                binding.chatSelection.setVisibility(View.GONE);
                if (binding.chatMessages.getAdapter() instanceof MessageAdapter adapter) adapter.select(selected);
            } else Snackbar.make(binding.getRoot(), R.string.chat_action_error, Snackbar.LENGTH_SHORT).show();
        });
    }

    private void pickReaction(ChatViewModel.Message message) {
        String[] items = {"👍", "❤️", "😂", "😮", "😢", "🙏", getString(R.string.chat_remove_reaction)};
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.chat_react)
                .setItems(items, (dialog, position) ->
                        model.changeMessage(message, "reaction", position == items.length - 1 ? "" : items[position], () -> {}))
                .show();
    }

    private void showReactions(ChatViewModel.Message message) {
        var labels = new java.util.ArrayList<String>();
        try {
            var reactions = new org.json.JSONObject(message.reactions());
            for (var keys = reactions.keys(); keys.hasNext();) {
                String id = keys.next();
                String name = model.memberName(id);
                if (!name.isEmpty()) labels.add(reactions.optString(id) + "  " + name);
            }
        } catch (org.json.JSONException invalid) { return; }
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.chat_react)
                .setItems(labels.toArray(new String[0]), null)
                .setPositiveButton(android.R.string.ok, null).show();
    }

    private void showPinned() {
        var entries = pinned;
        if (entries.isEmpty()) return;
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.chat_pinned)
                .setItems(entries.stream().map(row -> row.text() == null ? "" : row.text()).toArray(String[]::new),
                        (dialog, position) -> model.jumpTo(entries.get(position).clientId()))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void editMessage(ChatViewModel.Message message) {
        var input = new com.google.android.material.textfield.TextInputEditText(requireContext());
        input.setText(message.text());
        input.setFilters(new android.text.InputFilter[] { new android.text.InputFilter.LengthFilter(4000) });
        input.setSelection(input.length());
        var dialog = new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.chat_edit).setView(input)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String value = String.valueOf(input.getText());
                    if (ChatViewModel.valid(value)) model.changeMessage(message, "edit", value, dialog::dismiss);
                }));
        dialog.show();
    }

    private void copyMessage(String text) {
        var clipboard = requireContext().getSystemService(ClipboardManager.class);
        ClipData clip = ClipData.newPlainText(getText(R.string.chat_message_hint), text);
        if (Build.VERSION.SDK_INT >= 33) {
            var extras = new PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        clipboard.setPrimaryClip(clip);
        if (Build.VERSION.SDK_INT < 33 && binding != null) {
            Snackbar.make(binding.getRoot(), R.string.chat_copied, Snackbar.LENGTH_SHORT).show();
        }
    }

    private void shareMessage(String text) {
        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(Intent.createChooser(share, getText(R.string.chat_share)));
        } catch (ActivityNotFoundException missing) {
            if (binding != null) Snackbar.make(binding.getRoot(),
                    R.string.chat_share_unavailable, Snackbar.LENGTH_SHORT).show();
        }
    }

    @Override public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        if (savedInstanceState != null) {
            if (savedInstanceState.getBoolean("capturedSummaryRange")) {
                summaryRange = new GroupSummaryRange(
                        savedInstanceState.getString("summaryAfter"), savedInstanceState.getString("summaryThrough"));
            }
            attachmentToSave = savedInstanceState.getString("attachmentToSave");
            String name = savedInstanceState.getString("cameraPhoto");
            if (name != null) cameraPhoto = new java.io.File(
                    new java.io.File(requireContext().getCacheDir(), "chat-captures"), name);
        }
        binding = FragmentChatBinding.bind(view);
        ViewCompat.setAccessibilityHeading(binding.chatPaneTitle, true);
        String id = conversationId();
        embedded = getParentFragment() instanceof vn.edu.lwd7071.androidfinalproject.ui.inbox.ConversationListFragment;
        binding.chatPaneHeader.setVisibility(embedded ? View.VISIBLE : View.GONE);
        binding.chatPaneTitle.setVisibility(embedded ? View.VISIBLE : View.GONE);
        if (embedded) {
            // Gắn ID chat_group_info cho nút header tablet để giữ tương thích test 2 cột.
            binding.chatPaneInfo.setId(R.id.chat_group_info);
            binding.chatPaneInfo.setVisibility(BuildConfig.DEMO_INBOX && id.startsWith("demo-group")
                    ? View.VISIBLE : View.GONE);
            binding.chatPaneInfo.setOnClickListener(v -> openConversationDetails());
            binding.chatPaneSearch.setOnClickListener(v -> ChatSearchDialog.show(this, id));
            binding.chatPaneCall.setOnClickListener(v -> dialPeer());
        } else {
            View toolbarView = requireActivity().findViewById(R.id.toolbar);
            toolbar = toolbarView instanceof com.google.android.material.appbar.MaterialToolbar
                    ? (com.google.android.material.appbar.MaterialToolbar) toolbarView : null;
            if (toolbar != null) {
                toolbar.getMenu().clear();
                toolbar.inflateMenu(R.menu.chat_toolbar);
                toolbar.setOnMenuItemClickListener(item -> {
                    int itemId = item.getItemId();
                    if (itemId == R.id.chat_search) {
                        ChatSearchDialog.show(this, id);
                        return true;
                    }
                    if (itemId == R.id.chat_group_info) {
                        openConversationDetails();
                        return true;
                    }
                    if (itemId == R.id.chat_call) {
                        dialPeer();
                        return true;
                    }
                    return false;
                });
                updateToolbarActions(false, BuildConfig.DEMO_INBOX && id.startsWith("demo-group"));
            }
        }
        var detailsManager = embedded ? requireParentFragment().getParentFragmentManager() : getParentFragmentManager();
        detailsManager.setFragmentResultListener(
                ConversationInfoFragment.RESULT_KEY, getViewLifecycleOwner(), (key, bundle) -> {
                    if (binding == null) return;
                    String action = bundle.getString(ConversationInfoFragment.RESULT_ACTION);
                    if (ConversationInfoFragment.ACTION_SEARCH.equals(action)) {
                        ChatSearchDialog.show(this, id);
                    } else if (ConversationInfoFragment.ACTION_SUMMARY.equals(action)) {
                        showUnreadSummary();
                    } else if (ConversationInfoFragment.ACTION_JUMP.equals(action)) {
                        String messageId = bundle.getString(ConversationInfoFragment.RESULT_MESSAGE_ID);
                        if (messageId != null && model != null) model.jumpTo(messageId);
                    }
                });
        var app = (ChatApplication) requireActivity().getApplication();
        var factory = ViewModelProvider.Factory.from(new ViewModelInitializer<>(ChatViewModel.class,
                extras -> new ChatViewModel(id, BuildConfig.DEMO_INBOX,
                        app.container().inboxRepository(), SavedStateHandleSupport.createSavedStateHandle(extras),
                        app.container().chat())));
        model = new ViewModelProvider(this, factory).get(ChatViewModel.class);
        restoreAnchor = model.anchorId();
        restoreOffset = model.anchorOffset();
        String currentUid = !BuildConfig.DEMO_INBOX && app.container().isFirebaseConfigured()
                && app.container().auth().getCurrentUser() != null
                ? app.container().auth().getCurrentUser().getUid() : null;
        var adapter = new MessageAdapter(model::retry, this::showMessageActions, model::jumpTo,
                this::showReactions, this::showAttachment, this::openChatAttachment, this::toggleSelected,
                (msg, choice) -> model.changeMessage(msg, "vote", choice < 0 ? "" : String.valueOf(choice), () -> {}),
                currentUid);
        var layout = new LinearLayoutManager(requireContext());
        layout.setStackFromEnd(true);
        binding.chatMessages.setLayoutManager(layout);
        // SavedStateHandle restores the message ID along with the Room window limit.
        binding.chatMessages.setSaveEnabled(false);
        binding.chatMessages.setAdapter(adapter);
        swipeHelper = new androidx.recyclerview.widget.ItemTouchHelper(
                new SwipeToReplyCallback(requireContext(), adapter, message -> {
                    if (model.composerAvailable()) model.setReplyTo(message.id());
                }));
        swipeHelper.attachToRecyclerView(binding.chatMessages);
        binding.chatLatest.setOnClickListener(v -> {
            if (adapter.getItemCount() > 0) binding.chatMessages.scrollToPosition(adapter.getItemCount() - 1);
            newMessages = 0;
            showLatestButton();
        });
        binding.chatSelection.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext()).setTitle(binding.chatSelection.getText())
                        .setItems(new CharSequence[]{getText(R.string.chat_hide), getText(android.R.string.cancel)},
                                (dialog, position) -> {
                                    if (position == 0) confirmHide(new java.util.ArrayList<>(selected));
                                    else {
                                        selected.clear();
                                        adapter.select(selected);
                                        binding.chatSelection.setVisibility(View.GONE);
                                    }
                                }).show());
        var repository = model.repository();
        if (repository != null && repository.canDeliver()) {
            repository.observeGroupSummaryRange(id).observe(getViewLifecycleOwner(), range -> {
                if (summaryRange == null && range != null) summaryRange = range;
            });
            repository.observePreference(id).observe(getViewLifecycleOwner(), value -> preference = value);
            repository.observeSyncState(id).observe(getViewLifecycleOwner(), state -> {
                if (capturedReadMarker || state == null) return;
                capturedReadMarker = true;
                if (state.lastReadMicros() != null) openedAt =
                        new vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote.Position(
                                state.lastReadMicros(), state.lastReadClientId());
            });
            repository.observePinned(id).observe(getViewLifecycleOwner(), rows -> {
                pinned = rows;
                binding.chatPinned.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
                if (!rows.isEmpty()) binding.chatPinned.setText(getString(R.string.chat_pinned_preview, rows.get(0).text()));
            });
            binding.chatPinned.setOnClickListener(v -> { if (!pinned.isEmpty()) model.jumpTo(pinned.get(0).clientId()); });
            binding.chatPinned.setOnLongClickListener(v -> { showPinned(); return true; });
            repository.observeGroupAdmin(id).observe(getViewLifecycleOwner(), admin -> {
                groupAdmin = Boolean.TRUE.equals(admin);
                updateAppearanceButton();
            });
            repository.observeConversation(id).observe(getViewLifecycleOwner(), row -> {
                room = row;
                watchCallPeer(app, row, currentUid);
                adapter.setGroup(row != null && "GROUP".equals(row.type()));
                watchPeerPresence(app, row, currentUid, embedded);
                refreshTyping();
                var appearance = row == null ? vn.edu.lwd7071.androidfinalproject.model.ConversationAppearance.DEFAULT
                        : row.appearance();
                var palette = ChatAppearanceColors.from(binding.getRoot(), appearance.preset());
                if (!java.util.Objects.equals(appearance.assetId(), requestedAsset)) {
                    binding.chatMessages.setBackground(palette.wallpaper(appearance.wallpaper()));
                } else if (appearance.assetId() == null) {
                    binding.chatMessages.setBackground(palette.wallpaper(appearance.wallpaper()));
                }
                refreshPhotoWallpaper();
                adapter.setAppearance("DEFAULT".equals(appearance.preset()) ? null : palette);
                updateAppearanceButton();
            });
        }
        model.jumpTarget().observe(getViewLifecycleOwner(), idToFind -> revealJump(adapter, layout));
        binding.chatReplyCancel.setOnClickListener(v -> model.setReplyTo(null));
        Runnable markVisible = () -> {
            if (binding == null || !isResumed()) return;
            int firstVisible = layout.findFirstVisibleItemPosition();
            int lastVisible = Math.min(layout.findLastVisibleItemPosition(), adapter.getItemCount() - 1);
            int top = binding.chatMessages.getPaddingTop();
            int bottom = binding.chatMessages.getHeight() - binding.chatMessages.getPaddingBottom();
            for (int position = lastVisible; firstVisible >= 0 && position >= firstVisible; position--) {
                var row = adapter.getCurrentList().get(position);
                View child = layout.findViewByPosition(position);
                if (!row.confirmed() || child == null || layout.getDecoratedBottom(child) > bottom) continue;
                if (layout.getDecoratedTop(child) >= top || layout.getDecoratedMeasuredHeight(child) > bottom - top) {
                    if (row.systemActor() == null) model.markVisible(row.id());
                    return;
                }
            }
        };
        binding.chatMessages.addOnScrollListener(new RecyclerView.OnScrollListener() {
            private boolean requestedPage;

            private void requestPageAtTop(RecyclerView recycler) {
                int first = layout.findFirstVisibleItemPosition();
                if (!requestedPage && first >= 0 && first <= 1
                        && recycler.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) {
                    requestedPage = true;
                    model.loadOlder();
                }
            }

            @Override public void onScrolled(@NonNull RecyclerView recycler, int dx, int dy) {
                int first = layout.findFirstVisibleItemPosition();
                View firstView = layout.findViewByPosition(first);
                if (restoreAnchor != null && first >= 0) {
                    int last = Math.min(layout.findLastVisibleItemPosition(), adapter.getItemCount() - 1);
                    for (int i = first; i <= last; i++) {
                        if (restoreAnchor.equals(adapter.getCurrentList().get(i).id())) {
                            restoreAnchor = null;
                            break;
                        }
                    }
                }
                if (restoreAnchor == null && firstView != null && first >= 0 && first < adapter.getItemCount()) {
                    model.rememberPosition(adapter.getCurrentList().get(first).id(),
                            firstView.getTop() - recycler.getPaddingTop());
                }
                if (!recycler.canScrollVertically(1)) newMessages = 0;
                showLatestButton();
                markVisible.run();
                if (dy < 0) requestPageAtTop(recycler);
            }

            @Override public void onScrollStateChanged(@NonNull RecyclerView recycler, int state) {
                if (state == RecyclerView.SCROLL_STATE_IDLE) requestedPage = false;
                else if (state == RecyclerView.SCROLL_STATE_DRAGGING) requestPageAtTop(recycler);
            }
        });
        binding.chatInput.setSaveEnabled(false);
        binding.chatInput.setText(model.draft());
        var mentionAdapter = new MentionAdapter(name -> {
            String current = binding.chatInput.getText() == null ? "" : binding.chatInput.getText().toString();
            int cursor = Math.max(0, binding.chatInput.getSelectionStart());
            var replaced = MentionFormatter.replaceMention(current, cursor, name);
            binding.chatInput.setText(replaced.text());
            binding.chatInput.setSelection(replaced.cursor());
            binding.chatMentionList.setVisibility(View.GONE);
        });
        binding.chatMentionList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.chatMentionList.setAdapter(mentionAdapter);
        binding.chatInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                model.setDraft(s.toString());
                long now = android.os.SystemClock.elapsedRealtime();
                if (binding.chatInput.hasFocus() && s.length() > 0 && room != null && room.isRemoteCreated()
                        && now - lastTyping >= 3000) {
                    lastTyping = now;
                    model.repository().signalTyping(conversationId());
                }
                boolean isGroupRoom = (room != null && "GROUP".equals(room.type()))
                        || (BuildConfig.DEMO_INBOX && conversationId().startsWith("demo-group"));
                if (isGroupRoom) {
                    // Selection can still point at the old position while TextWatcher runs.
                    int cursor = Math.max(0, start + count);
                    String mentionQuery = MentionFormatter.extractQuery(s.toString(), cursor);
                    var pool = model.memberNames();
                    if (pool.isEmpty() && BuildConfig.DEMO_INBOX) pool = java.util.List.of("Mai", "An", "Bảo");
                    if (mentionQuery != null) {
                        var matches = MentionFormatter.filterNames(pool, mentionQuery);
                        mentionAdapter.submitList(matches);
                        binding.chatMentionList.setVisibility(matches.isEmpty() ? View.GONE : View.VISIBLE);
                    } else binding.chatMentionList.setVisibility(View.GONE);
                } else binding.chatMentionList.setVisibility(View.GONE);
                updateSend(model);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        model.draftChanges().observe(getViewLifecycleOwner(), text -> {
            if (text != null && !text.contentEquals(binding.chatInput.getText())) {
                binding.chatInput.setText(text);
                binding.chatInput.setSelection(text.length());
            }
        });
        getChildFragmentManager().setFragmentResultListener(ChatAttachmentSheet.REQUEST_KEY, getViewLifecycleOwner(),
                (key, bundle) -> {
                    String name = bundle.getString(ChatAttachmentSheet.RESULT_ACTION);
                    if (name != null) handleAttachmentAction(ChatAttachmentSheet.Action.valueOf(name));
                });
        getChildFragmentManager().setFragmentResultListener(ForwardTargetSheet.REQUEST_KEY, getViewLifecycleOwner(),
                (key, bundle) -> completeForward(
                        bundle.getString(ForwardTargetSheet.RESULT_CONVERSATION_ID),
                        bundle.getString(ForwardTargetSheet.RESULT_CONVERSATION_TITLE)));
        binding.chatAttach.setOnClickListener(v -> chooseChatAttachment());
        binding.chatSend.setOnClickListener(v -> {
            model.send(binding.chatInput.getText() == null ? "" : binding.chatInput.getText().toString(), () -> {
                if (binding != null && model.draft().isEmpty()) binding.chatInput.setText("");
            });
        });
        Integer displayedErrors = model.errors().getValue();
        model.errors().observe(getViewLifecycleOwner(), count -> {
            if (!count.equals(displayedErrors)) Snackbar.make(binding.getRoot(), R.string.chat_action_error,
                    Snackbar.LENGTH_SHORT).show();
        });
        model.screen().observe(getViewLifecycleOwner(), screen -> {
            if (screen.found() && screen.title() != null) {
                if (embedded) binding.chatPaneTitle.setText(screen.title());
                else if (requireActivity().findViewById(R.id.toolbar)
                        instanceof com.google.android.material.appbar.MaterialToolbar bar) bar.setTitle(screen.title());
            }
            binding.chatNotice.setText(!screen.found() ? R.string.chat_missing
                    : screen.demo() && id.startsWith("demo-direct-") ? R.string.chat_demo_notice
                    : R.string.chat_unavailable);
            boolean enabled = model.composerAvailable();
            binding.chatAttach.setVisibility(enabled && !BuildConfig.PHASE2_LOCAL_API
                    ? View.VISIBLE : View.GONE);
            binding.chatNotice.setVisibility(enabled && !screen.demo() ? View.GONE : View.VISIBLE);
            binding.chatInput.setEnabled(enabled);
            updateSend(model);
            var reply = screen.messages().stream()
                    .filter(row -> row.id().equals(model.replyToId())).findFirst().orElse(null);
            binding.chatReplyComposer.setVisibility(model.replyToId() == null ? View.GONE : View.VISIBLE);
            binding.chatReplyLabel.setText(reply == null || reply.unsentAt() != null ? getText(R.string.chat_reply_open)
                    : getString(R.string.chat_reply_preview, reply.text()));
            if (capturedReadMarker && firstUnread == null) {
                for (var message : screen.messages()) {
                    if (message.outgoing() || message.systemActor() != null || message.serverMicros() == null
                            || message.unsentAt() != null) continue;
                    var position = new vn.edu.lwd7071.androidfinalproject.data.remote.ChatRemote.Position(
                            message.serverMicros(), message.id());
                    if (openedAt == null || position.compareTo(openedAt) > 0) {
                        firstUnread = message.id();
                        adapter.setUnreadMarker(firstUnread);
                        break;
                    }
                }
            }
            var before = adapter.getCurrentList();
            int first = layout.findFirstVisibleItemPosition();
            View firstView = layout.findViewByPosition(first);
            boolean restoring = restoreAnchor != null;
            String anchorId = restoring ? restoreAnchor
                    : first >= 0 && first < before.size() ? before.get(first).id() : null;
            int offset = restoring ? restoreOffset
                    : firstView == null ? 0 : firstView.getTop() - binding.chatMessages.getPaddingTop();
            boolean bottom = before.isEmpty() || first >= 0 && !binding.chatMessages.canScrollVertically(1);
            if (!bottom) {
                String lastId = before.get(before.size() - 1).id();
                var messages = screen.messages();
                for (int i = 0; i < messages.size(); i++) {
                    if (!lastId.equals(messages.get(i).id())) continue;
                    for (var added : messages.subList(i + 1, messages.size())) {
                        if (!added.outgoing() && added.systemActor() == null) newMessages++;
                    }
                    break;
                }
            }
            adapter.setMemberNames(model.memberNames());
            adapter.submitList(screen.messages(), () -> {
                if (binding == null || adapter.getItemCount() == 0) return;
                int anchor = -1;
                if (anchorId != null) {
                    for (int i = 0; i < adapter.getItemCount(); i++) {
                        if (anchorId.equals(adapter.getCurrentList().get(i).id())) { anchor = i; break; }
                    }
                }
                boolean prepended = anchor >= 0 && (restoring || anchor > first);
                if (restoring && anchor < 0) restoreAnchor = null;
                if (bottom && !prepended) binding.chatMessages.scrollToPosition(adapter.getItemCount() - 1);
                else if (anchor >= 0) layout.scrollToPositionWithOffset(anchor, offset);
                revealJump(adapter, layout);
                showLatestButton();
                binding.chatMessages.postOnAnimation(markVisible);
            });
        });
    }

    private void openGroupInfo() {
        androidx.navigation.fragment.NavHostFragment.findNavController(this).navigate(R.id.groupInfoFragment,
                new vn.edu.lwd7071.androidfinalproject.ui.group.GroupInfoFragmentArgs.Builder(conversationId()).build().toBundle());
    }

    private void openConversationDetails() {
        if (BuildConfig.DEMO_INBOX) {
            openGroupInfo();
            return;
        }
        androidx.navigation.fragment.NavHostFragment.findNavController(this).navigate(R.id.chatInfoFragment,
                new ConversationInfoFragmentArgs.Builder(conversationId()).build().toBundle());
    }

    private void showConversationInfo() {
        var current = room;
        if (current == null) return;
        var labels = new java.util.ArrayList<CharSequence>();
        var actions = new java.util.ArrayList<Runnable>();
        if ("GROUP".equals(current.type())) {
            labels.add(getText(R.string.group_info));
            actions.add(this::openGroupInfo);
            labels.add(getText(R.string.poll_create));
            actions.add(() -> CreatePollDialog.show(this, (question, pollJson) -> {
                if (model.repository() == null) return;
                model.repository().sendPoll(conversationId(), question, pollJson, result -> {
                    if (binding != null && result instanceof ApiResult.Failure<?>) {
                        Snackbar.make(binding.getRoot(), R.string.chat_action_error, Snackbar.LENGTH_SHORT).show();
                    }
                });
            }));
        }
        labels.add(getText(R.string.chat_search));
        actions.add(() -> ChatSearchDialog.show(this, current.id()));
        if (!"ADMINS".equals(current.appearance().policy()) || groupAdmin) {
            labels.add(getText(R.string.chat_appearance));
            actions.add(() -> ChatAppearanceDialog.show(this, current, groupAdmin));
        }
        if (!pinned.isEmpty()) {
            labels.add(getText(R.string.chat_pinned));
            actions.add(this::showPinned);
        }
        labels.add(getText(R.string.inbox_mute));
        actions.add(() -> new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.inbox_mute)
                .setItems(new CharSequence[]{getText(R.string.inbox_unmute), getText(R.string.inbox_mute_hour),
                        getText(R.string.inbox_mute_eight), getText(R.string.inbox_mute_day), getText(R.string.inbox_mute_forever)},
                        (dialog, index) -> changePersonalHistory("mute", new int[]{0, 1, 8, 24, -1}[index])).show());
        boolean archived = preference != null && preference.archived();
        labels.add(getText(archived ? R.string.inbox_unarchive : R.string.inbox_archive));
        actions.add(() -> changePersonalHistory("archive", !archived));
        labels.add(getText(R.string.chat_hide_history));
        actions.add(() -> new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.chat_hide_history)
                .setMessage(R.string.chat_hide_confirmation).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> changePersonalHistory("hideHistory", true)).show());
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.chat_info)
                .setItems(labels.toArray(new CharSequence[0]), (dialog, position) -> actions.get(position).run())
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void showUnreadSummary() {
        if (summaryRange == null) {
            attachmentFeedback(R.string.chat_summary_unavailable);
            return;
        }
        if (summaryRange.throughId() == null || summaryRange.throughId().equals(summaryRange.afterId())) {
            attachmentFeedback(R.string.chat_summary_empty);
            return;
        }
        if (summaryDialog == null) summaryDialog = new ChatSummaryDialog(this);
        summaryDialog.show(summaryRange.afterId(), summaryRange.throughId());
    }

    private void refreshTyping() {
        if (binding == null) return;
        if (room == null || !room.isRemoteCreated()) {
            clearTyping();
            return;
        }
        if (!isResumed() || stopTyping != null) return;
        stopTyping = model.repository().watchTyping(conversationId(), times -> {
            if (binding == null) return;
            typingHandler.removeCallbacksAndMessages(null);
            long expiry = times.values().stream().filter(when -> when > System.currentTimeMillis() - 8_000)
                    .mapToLong(when -> when + 8_000).max().orElse(0);
            binding.chatTyping.setVisibility(expiry > 0 ? View.VISIBLE : View.GONE);
            binding.chatTyping.setText(R.string.chat_typing);
            if (expiry > 0) typingHandler.postDelayed(() -> {
                if (binding != null) binding.chatTyping.setVisibility(View.GONE);
            }, Math.min(8_000, Math.max(0, expiry - System.currentTimeMillis())));
        });
    }

    private void clearTyping() {
        if (stopTyping != null) stopTyping.run();
        stopTyping = null;
        typingHandler.removeCallbacksAndMessages(null);
        if (binding != null) binding.chatTyping.setVisibility(View.GONE);
    }

    private void showLatestButton() {
        if (binding == null) return;
        boolean away = binding.chatMessages.canScrollVertically(1);
        binding.chatLatest.setVisibility(away ? View.VISIBLE : View.GONE);
        binding.chatLatest.setText(newMessages > 0 ? getResources().getQuantityString(R.plurals.chat_new_count, newMessages, newMessages)
                : getText(R.string.chat_latest));
    }

    private void updateAppearanceButton() {
        boolean ready = room != null && room.isRemoteCreated();
        boolean infoVisible = BuildConfig.DEMO_INBOX ? conversationId().startsWith("demo-group") : ready;
        if (embedded) {
            binding.chatPaneSearch.setVisibility(ready ? View.VISIBLE : View.GONE);
            binding.chatPaneInfo.setVisibility(infoVisible ? View.VISIBLE : View.GONE);
        } else {
            updateToolbarActions(ready, infoVisible);
        }
    }

    private void updateToolbarActions(boolean searchVisible, boolean infoVisible) {
        if (toolbar == null) return;
        var searchItem = toolbar.getMenu().findItem(R.id.chat_search);
        if (searchItem != null) searchItem.setVisible(searchVisible);
        var infoItem = toolbar.getMenu().findItem(R.id.chat_group_info);
        if (infoItem != null) infoItem.setVisible(infoVisible);
        var callItem = toolbar.getMenu().findItem(R.id.chat_call);
        if (callItem != null) callItem.setVisible(callPeerUid != null || canCallGroup());
    }

    private void watchCallPeer(ChatApplication app,
            vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity row,
            String currentUid) {
        String peerUid = row != null && "DIRECT".equals(row.type()) ? row.peerUserId() : null;
        if (peerUid != null && peerUid.equals(currentUid)) peerUid = null;
        if (java.util.Objects.equals(callPeerUid, peerUid)) {
            updateCallAction();
            return;
        }
        if (callPeer != null) callPeer.removeObservers(getViewLifecycleOwner());
        callPeerUid = peerUid;
        callPhone = null;
        updateCallAction();
        if (peerUid == null) return;
        callPeer = app.container().userRepository().observeUser(peerUid);
        callPeer.observe(getViewLifecycleOwner(), user -> {
            callPhone = user == null ? null : user.phone();
            updateCallAction();
        });
    }

    private void updateCallAction() {
        boolean visible = callPeerUid != null || canCallGroup();
        if (embedded) binding.chatPaneCall.setVisibility(visible ? View.VISIBLE : View.GONE);
        else if (toolbar != null) {
            var item = toolbar.getMenu().findItem(R.id.chat_call);
            if (item != null) item.setVisible(visible);
        }
    }

    private boolean canCallGroup() {
        return vn.edu.lwd7071.androidfinalproject.BuildConfig.GROUP_VIDEO_CALLS
                && room != null && "GROUP".equals(room.type());
    }

    private void dialPeer() {
        if (canCallGroup()) {
            startActivity(new Intent(requireContext(), vn.edu.lwd7071.androidfinalproject.ui.call.GroupCallActivity.class)
                    .putExtra(vn.edu.lwd7071.androidfinalproject.ui.call.CallActivity.CONVERSATION_ID, room.id()));
            return;
        }
        if (room == null || callPeerUid == null) return;
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.call_contact)
                .setItems(new String[]{getString(R.string.convo_voice_call), getString(R.string.convo_video_call)}, (dialog, choice) ->
                        startActivity(new Intent(requireContext(),
                                vn.edu.lwd7071.androidfinalproject.ui.call.CallActivity.class)
                                .putExtra(vn.edu.lwd7071.androidfinalproject.ui.call.CallActivity.CONVERSATION_ID, room.id())
                                .putExtra(vn.edu.lwd7071.androidfinalproject.ui.call.CallActivity.RECIPIENT_UID, callPeerUid)
                                .putExtra(vn.edu.lwd7071.androidfinalproject.ui.call.CallActivity.KIND,
                                        choice == 0 ? "AUDIO" : "VIDEO"))).show();
    }

    ChatViewModel model() { return model; }

    void pickWallpaper(java.util.function.Consumer<android.net.Uri> onPicked) {
        photoResult = onPicked;
        photoPicker.launch(new androidx.activity.result.PickVisualMediaRequest.Builder()
                .setMediaType(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    private void refreshPhotoWallpaper() {
        if (binding == null || !getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return;
        String assetId = room == null ? null : room.appearance().assetId();
        if (java.util.Objects.equals(requestedAsset, assetId)) return;
        requestedAsset = assetId;
        int request = ++wallpaperRequest;
        var current = room;
        if (assetId == null || current == null) return;
        model.repository().loadWallpaper(current.id(), assetId, result -> {
            if (binding == null || request != wallpaperRequest) return;
            if (result instanceof vn.edu.lwd7071.androidfinalproject.core.ApiResult.Success<android.graphics.Bitmap> success) {
                var drawable = new android.graphics.drawable.BitmapDrawable(getResources(), success.value());
                drawable.setGravity(android.view.Gravity.FILL);
                drawable.setAlpha(122);
                binding.chatMessages.setBackground(drawable);
            }
        });
    }

    private void revealJump(MessageAdapter adapter, LinearLayoutManager layout) {
        String target = model.jumpTarget().getValue();
        if (target == null || binding == null) return;
        for (int i = 0; i < adapter.getItemCount(); i++) {
            if (!target.equals(adapter.getCurrentList().get(i).id())) continue;
            layout.scrollToPositionWithOffset(i, 0);
            final int position = i;
            var list = binding.chatMessages;
            list.post(() -> {
                var row = layout.findViewByPosition(position);
                if (row == null || binding == null || position >= adapter.getItemCount()
                        || !target.equals(adapter.getCurrentList().get(position).id())) return;
                row.setAlpha(0.5f);
                row.animate().alpha(1f).setDuration(500).start();
            });
            model.clearJump();
            return;
        }
    }

    @Override public void onSaveInstanceState(@NonNull Bundle outState) {
        if (summaryRange != null) {
            outState.putBoolean("capturedSummaryRange", true);
            outState.putString("summaryAfter", summaryRange.afterId());
            outState.putString("summaryThrough", summaryRange.throughId());
        }
        outState.putString("attachmentToSave", attachmentToSave);
        if (cameraPhoto != null) outState.putString("cameraPhoto", cameraPhoto.getName());
        if (binding != null && restoreAnchor == null
                && binding.chatMessages.getLayoutManager() instanceof LinearLayoutManager layout
                && binding.chatMessages.getAdapter() instanceof MessageAdapter adapter) {
            int first = layout.findFirstVisibleItemPosition();
            View row = layout.findViewByPosition(first);
            if (row != null && first >= 0 && first < adapter.getItemCount()) {
                model.rememberPosition(adapter.getCurrentList().get(first).id(),
                        row.getTop() - binding.chatMessages.getPaddingTop());
            }
        }
        super.onSaveInstanceState(outState);
    }

    @Override public void onStart() {
        super.onStart();
        model.startWatching();
    }

    @Override public void onStop() {
        if (voiceRecording != null) voiceRecording.cancel();
        wallpaperRequest++;
        if (requestedAsset != null && binding != null) binding.chatMessages.setBackground(null);
        requestedAsset = null;
        model.stopWatching();
        super.onStop();
    }

    @Override public void onResume() {
        super.onResume();
        refreshPhotoWallpaper();
        refreshTyping();
        vn.edu.lwd7071.androidfinalproject.ui.notification.MessageNotifier.enter(
                (ChatApplication) requireActivity().getApplication(), conversationId());
    }

    @Override public void onPause() {
        clearTyping();
        vn.edu.lwd7071.androidfinalproject.ui.notification.MessageNotifier.leave(conversationId());
        super.onPause();
    }

    private void updateSend(ChatViewModel model) {
        boolean enabled = model.canSend(binding.chatInput.getText() == null
                ? "" : binding.chatInput.getText().toString());
        binding.chatSend.setEnabled(enabled);
        binding.chatSend.setAlpha(enabled ? 1f : .4f);
    }

    private void watchPeerPresence(
            ChatApplication app,
            vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity row,
            String currentUid,
            boolean embedded) {
        if (embedded) return;
        String peerUid = row != null && "DIRECT".equals(row.type()) ? row.peerUserId() : null;
        if (peerUid == null || peerUid.isEmpty() || peerUid.equals(currentUid)) {
            clearPresence();
            return;
        }
        if (peerUid.equals(presencePeerUid)) return;
        clearPresence();
        var presence = app.container().presence();
        if (presence == null) return;
        presencePeerUid = peerUid;
        stopPresence = presence.watchPeer(peerUid, snap -> {
            if (binding == null || !isAdded()) return;
            setToolbarSubtitle(PresenceFormatter.label(requireContext(), snap.online(), snap.lastSeenMs()));
        });
    }

    private void clearPresence() {
        if (stopPresence != null) {
            stopPresence.run();
            stopPresence = null;
        }
        presencePeerUid = null;
        setToolbarSubtitle(null);
    }

    private void setToolbarSubtitle(CharSequence subtitle) {
        if (getActivity() != null && getActivity().findViewById(R.id.toolbar)
                instanceof com.google.android.material.appbar.MaterialToolbar bar) {
            bar.setSubtitle(subtitle);
        }
    }

    @Override public void onDestroyView() {
        if (summaryDialog != null) summaryDialog.close();
        summaryDialog = null;
        cancelLocationRequest();
        clearPresence();
        if (toolbar != null) {
            toolbar.getMenu().clear();
            toolbar.setOnMenuItemClickListener(null);
            toolbar = null;
        }
        photoResult = null;
        if (swipeHelper != null) swipeHelper.attachToRecyclerView(null);
        swipeHelper = null;
        binding.chatMentionList.setAdapter(null);
        binding.chatMessages.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }

    private static final class MentionAdapter
            extends androidx.recyclerview.widget.ListAdapter<String, MentionAdapter.Row> {
        private final java.util.function.Consumer<String> onPick;

        MentionAdapter(java.util.function.Consumer<String> onPick) {
            super(new androidx.recyclerview.widget.DiffUtil.ItemCallback<>() {
                @Override public boolean areItemsTheSame(@NonNull String a, @NonNull String b) { return a.equals(b); }
                @Override public boolean areContentsTheSame(@NonNull String a, @NonNull String b) { return a.equals(b); }
            });
            this.onPick = onPick;
        }

        @NonNull @Override public Row onCreateViewHolder(@NonNull android.view.ViewGroup parent, int viewType) {
            var tv = new android.widget.TextView(parent.getContext());
            int padH = parent.getResources().getDimensionPixelSize(R.dimen.spacing_12);
            int padV = parent.getResources().getDimensionPixelSize(R.dimen.spacing_12);
            tv.setLayoutParams(new RecyclerView.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
            tv.setMinHeight(parent.getResources().getDimensionPixelSize(R.dimen.touch_target_min));
            tv.setGravity(android.view.Gravity.CENTER_VERTICAL);
            tv.setPadding(padH, padV, padH, padV);
            return new Row(tv);
        }

        @Override public void onBindViewHolder(@NonNull Row holder, int position) {
            String name = getItem(position);
            holder.label.setText(holder.label.getContext().getString(R.string.chat_mention_item, name));
            holder.itemView.setOnClickListener(v -> onPick.accept(name));
        }

        static final class Row extends RecyclerView.ViewHolder {
            final android.widget.TextView label;
            Row(android.widget.TextView label) {
                super(label);
                this.label = label;
            }
        }
    }
}
