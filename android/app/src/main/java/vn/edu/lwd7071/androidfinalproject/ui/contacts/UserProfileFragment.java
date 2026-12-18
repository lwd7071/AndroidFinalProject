package vn.edu.lwd7071.androidfinalproject.ui.contacts;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.core.UiState;
import vn.edu.lwd7071.androidfinalproject.data.repository.SecurityRepository;
import vn.edu.lwd7071.androidfinalproject.data.repository.UserRepository;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentUserProfileBinding;
import vn.edu.lwd7071.androidfinalproject.model.User;

public final class UserProfileFragment extends Fragment {
    private FragmentUserProfileBinding binding;
    private vn.edu.lwd7071.androidfinalproject.di.AppContainer callContainer;
    private UserProfileViewModel callModel;
    private SecurityRepository security;
    private String currentUserId;
    private String currentDisplayName = "";
    private boolean currentlyBlocked;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentUserProfileBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        String userId = UserProfileFragmentArgs.fromBundle(requireArguments()).getUserId();
        currentUserId = userId;
        var container = ((ChatApplication) requireActivity().getApplication()).container();
        callContainer = container;
        security = container.security();
        UserRepository repository = container.userRepository();
        UserProfileViewModel model = new ViewModelProvider(this, new ViewModelProvider.Factory() {
            @NonNull
            @Override
            public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
                return modelClass.cast(new UserProfileViewModel(repository, userId));
            }
        }).get(UserProfileViewModel.class);
        callModel = model;
        binding.buttonBack.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
        binding.buttonMessage.setOnClickListener(v -> {
            var conversations = container.chat();
            if (conversations == null) {
                NavHostFragment.findNavController(this).navigate(UserProfileFragmentDirections.actionUserProfileToChat());
                return;
            }
            binding.buttonMessage.setEnabled(false);
            model.openChat(conversations, result -> {
                if (binding == null) return;
                binding.buttonMessage.setEnabled(true);
                var nav = NavHostFragment.findNavController(this);
                if (nav.getCurrentDestination() == null || nav.getCurrentDestination().getId() != R.id.userProfileFragment) return;
                if (result instanceof ApiResult.Success<String> success) {
                    nav.navigate(UserProfileFragmentDirections.actionUserProfileToDirect(success.value()));
                } else Snackbar.make(binding.getRoot(), R.string.chat_action_error, Snackbar.LENGTH_SHORT).show();
            });
        });
        model.state().observe(getViewLifecycleOwner(), this::render);
        var currentAuthUser = container.isFirebaseConfigured() ? container.auth().getCurrentUser() : null;
        boolean viewingSelf = currentAuthUser != null && currentUserId.equals(currentAuthUser.getUid());
        if (security != null && !viewingSelf) {
            binding.layoutSafetyActions.setVisibility(View.VISIBLE);
            security.observeBlockedUids().observe(getViewLifecycleOwner(), blocked -> {
                if (binding == null) return;
                currentlyBlocked = blocked != null && blocked.contains(currentUserId);
                binding.buttonBlock.setText(currentlyBlocked ? R.string.unblock_user : R.string.block_user);
                binding.buttonMessage.setEnabled(!currentlyBlocked);
            });
            binding.buttonBlock.setOnClickListener(v -> confirmBlockToggle());
            binding.buttonReport.setOnClickListener(v -> showReportDialog());
        }
    }

    private void confirmBlockToggle() {
        if (security == null || currentUserId == null) return;
        String name = currentDisplayName.isEmpty() ? currentUserId : currentDisplayName;
        int titleRes = currentlyBlocked ? R.string.unblock_confirm_title : R.string.block_confirm_title;
        int msgRes = currentlyBlocked ? R.string.unblock_confirm_message : R.string.block_confirm_message;
        int actionRes = currentlyBlocked ? R.string.unblock_user : R.string.block_user;
        boolean willUnblock = currentlyBlocked;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(titleRes, name))
                .setMessage(msgRes)
                .setPositiveButton(actionRes, (dialog, which) -> {
                    if (willUnblock) {
                        security.unblockUser(currentUserId, res -> showSafetyResult(res, R.string.user_unblocked_notice));
                    } else {
                        security.blockUser(currentUserId, res -> showSafetyResult(res, R.string.user_blocked_notice));
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showReportDialog() {
        if (security == null || currentUserId == null) return;
        String name = currentDisplayName.isEmpty() ? currentUserId : currentDisplayName;
        String[] labels = {
                getString(R.string.report_reason_spam),
                getString(R.string.report_reason_harassment),
                getString(R.string.report_reason_scam),
                getString(R.string.report_reason_inappropriate),
                getString(R.string.report_reason_other)
        };
        String[] codes = {"SPAM", "HARASSMENT", "SCAM", "INAPPROPRIATE", "OTHER"};
        final int[] selected = {0};

        EditText detailsInput = new EditText(requireContext());
        detailsInput.setHint(R.string.report_details_hint);
        detailsInput.setMaxLines(3);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(detailsInput);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.report_dialog_title, name))
                .setSingleChoiceItems(labels, 0, (dialog, which) -> selected[0] = which)
                .setView(container)
                .setPositiveButton(R.string.report_submit, (dialog, which) -> {
                    String details = detailsInput.getText() == null ? "" : detailsInput.getText().toString().trim();
                    security.reportUser(currentUserId, codes[selected[0]], details, null,
                            res -> showSafetyResult(res, R.string.report_submitted));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showSafetyResult(ApiResult<Void> result, int successMsg) {
        if (binding == null) return;
        int msg = result instanceof ApiResult.Success<?> ? successMsg : R.string.safety_action_error;
        Snackbar.make(binding.getRoot(), msg, Snackbar.LENGTH_LONG).show();
    }

    private void render(UiState<User> state) {
        binding.progressProfile.setVisibility(state instanceof UiState.Loading ? View.VISIBLE : View.GONE);
        binding.profileError.setVisibility(state instanceof UiState.Error ? View.VISIBLE : View.GONE);
        binding.profileContent.setVisibility(state instanceof UiState.Content ? View.VISIBLE : View.GONE);
        if (state instanceof UiState.Content<?> content) {
            User user = (User) content.data();
            String name = user.displayName();
            currentDisplayName = name == null ? "" : name;
            String phone = user.phone() == null ? "" : user.phone().trim();
            vn.edu.lwd7071.androidfinalproject.ui.AvatarImage.bind(binding.textProfileAvatar, user.avatarUrl());
            binding.textProfileName.setText(name);
            binding.textProfilePhone.setText(phone);
            binding.textProfilePhone.setVisibility(phone.isEmpty() ? View.GONE : View.VISIBLE);
            binding.buttonCall.setVisibility(View.VISIBLE);
            binding.buttonCall.setOnClickListener(v -> {
                if (callContainer.chat() == null) return;
                callModel.openChat(callContainer.chat(), result -> {
                    if (!(result instanceof ApiResult.Success<String> success) || binding == null) return;
                    new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.call_contact)
                            .setItems(new String[]{getString(R.string.convo_voice_call), getString(R.string.convo_video_call)}, (dialog, choice) ->
                                    startActivity(new Intent(requireContext(),
                                            vn.edu.lwd7071.androidfinalproject.ui.call.CallActivity.class)
                                            .putExtra(vn.edu.lwd7071.androidfinalproject.ui.call.CallActivity.CONVERSATION_ID,
                                                    success.value())
                                            .putExtra(vn.edu.lwd7071.androidfinalproject.ui.call.CallActivity.RECIPIENT_UID,
                                                    currentUserId)
                                            .putExtra(vn.edu.lwd7071.androidfinalproject.ui.call.CallActivity.KIND,
                                                    choice == 0 ? "AUDIO" : "VIDEO"))).show();
                });
            });
        }
    }

    private void dial(String phone) {
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone)));
        } catch (ActivityNotFoundException missing) {
            if (binding != null) {
                Snackbar.make(binding.getRoot(), R.string.call_unavailable, Snackbar.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
