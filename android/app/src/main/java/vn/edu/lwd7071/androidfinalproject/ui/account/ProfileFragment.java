package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.core.view.ViewCompat;

import com.google.android.material.snackbar.Snackbar;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.repository.FirebaseAccounts;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentProfileBinding;

public final class ProfileFragment extends Fragment {
    private FragmentProfileBinding binding;
    private FirebaseAccounts accounts;

    public ProfileFragment() { super(R.layout.fragment_profile); }

    @Override public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        binding = FragmentProfileBinding.bind(view);
        ViewCompat.setAccessibilityHeading(binding.profileAccountLabel, true);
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
        accounts = repo;
        FragmentProfileBinding profile = binding;
        renderEmailVerification();
        profile.accountResendVerification.setOnClickListener(v -> {
            v.setEnabled(false);
            accounts.resendEmailVerification(result -> {
                if (binding != profile) return;
                v.setEnabled(true);
                renderEmailVerification();
                if (result instanceof ApiResult.Success<Boolean> success && !success.value()) return;
                int message = R.string.account_verification_sent;
                if (result instanceof ApiResult.Failure<?> error) {
                    message = switch (error.code()) {
                        case "ERROR_NETWORK_REQUEST_FAILED" -> R.string.account_network;
                        case "ERROR_TOO_MANY_REQUESTS" -> R.string.account_rate_limited;
                        default -> R.string.account_verification_send_error;
                    };
                }
                Snackbar.make(profile.getRoot(), message, Snackbar.LENGTH_LONG).show();
            });
        });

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
        binding.accountPrimary.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.editProfileFragment));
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

    @Override public void onResume() {
        super.onResume();
        if (accounts == null || !accounts.canChangePassword() || accounts.isEmailVerified()) return;
        FragmentProfileBinding profile = binding;
        accounts.refreshEmailVerification(result -> {
            if (binding == profile) renderEmailVerification();
        });
    }

    private void renderEmailVerification() {
        boolean hasPassword = accounts.canChangePassword();
        boolean verified = accounts.isEmailVerified();
        binding.profileEmailVerification.setText(verified ? R.string.account_email_verified : R.string.account_email_unverified);
        binding.profileEmailVerification.setVisibility(hasPassword ? View.VISIBLE : View.GONE);
        binding.accountResendVerification.setVisibility(hasPassword && !verified ? View.VISIBLE : View.GONE);
    }

    @Override public void onDestroyView() {
        binding = null;
        accounts = null;
        super.onDestroyView();
    }
}
