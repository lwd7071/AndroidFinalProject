package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.data.repository.FirebaseAccounts;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentProfileBinding;

public final class ProfileFragment extends Fragment {
    private FragmentProfileBinding binding;

    public ProfileFragment() { super(R.layout.fragment_profile); }

    @Override public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        binding = FragmentProfileBinding.bind(view);
        var container = ((ChatApplication) requireActivity().getApplication()).container();
        FirebaseAccounts repo;
        try { repo = BuildConfig.DEMO_INBOX ? null : container.accounts(); }
        catch (IllegalStateException missingConfiguration) { repo = null; }
        if (repo == null) {
            binding.profileProgress.setVisibility(View.GONE);
            binding.profileStatus.setText(BuildConfig.DEMO_INBOX
                    ? R.string.profile_pending : R.string.account_configuration);
            binding.profileStatus.setVisibility(View.VISIBLE);
            return;
        }
        FirebaseAccounts accounts = repo;

        var chat = container.chat();
        binding.accountSavedMessages.setVisibility(chat != null ? View.VISIBLE : View.GONE);
        binding.accountSavedMessages.setOnClickListener(v -> {
            if (chat == null) return;
            binding.accountSavedMessages.setEnabled(false);
            chat.getOrCreateSavedMessages(getString(R.string.saved_messages), result -> {
                if (binding == null) return;
                binding.accountSavedMessages.setEnabled(true);
                if (result instanceof vn.edu.lwd7071.androidfinalproject.core.ApiResult.Success<String> success) {
                    var args = new vn.edu.lwd7071.androidfinalproject.ui.chat.ChatFragmentArgs.Builder(success.value())
                            .build().toBundle();
                    NavHostFragment.findNavController(this).navigate(R.id.inboxChatFragment, args);
                } else {
                    com.google.android.material.snackbar.Snackbar.make(
                            binding.getRoot(), R.string.chat_action_error,
                            com.google.android.material.snackbar.Snackbar.LENGTH_SHORT).show();
                }
            });
        });
        binding.accountSecondary.setVisibility(accounts.canChangePassword() ? View.VISIBLE : View.GONE);
        binding.accountPrimary.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.editProfileFragment));
        binding.accountSecondary.setOnClickListener(v -> {
            var manager = getChildFragmentManager();
            if (manager.findFragmentByTag("change-password") == null) {
                new ChangePasswordDialog().showNow(manager, "change-password");
            }
        });
        binding.accountLanguage.setOnClickListener(v -> AccountUiActions.chooseLanguage(this));
        binding.accountTheme.setOnClickListener(v -> AccountUiActions.chooseTheme(this));
        binding.accountSignOut.setOnClickListener(v -> AccountUiActions.confirmSignOut(this, accounts));
        accounts.observeSelf().observe(getViewLifecycleOwner(), user -> {
            if (user == null || binding == null) return;
            vn.edu.lwd7071.androidfinalproject.ui.AvatarImage.bind(binding.profileAvatar, user.avatarUrl());
            binding.profileName.setText(user.displayName());
            binding.profileEmail.setText(user.email());
            binding.profilePhone.setText(user.phone());
            binding.profileProgress.setVisibility(View.GONE);
            binding.profileScroll.setVisibility(View.VISIBLE);
        });
    }

    @Override public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
