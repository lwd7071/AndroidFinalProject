package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.biometric.BiometricManager;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.core.AppLockManager;
import vn.edu.lwd7071.androidfinalproject.data.repository.SecurityRepository;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentPrivacySecurityBinding;
import vn.edu.lwd7071.androidfinalproject.model.PrivacySettings;

/** Privacy controls, blocked users entry, biometric app lock, and active devices. */
public final class PrivacySecurityFragment extends Fragment {
    private FragmentPrivacySecurityBinding binding;
    private SecurityRepository security;
    private AppLockManager appLock;
    private PrivacySettings currentPrivacy = PrivacySettings.defaults();
    private boolean bindingPrivacy;

    public PrivacySecurityFragment() {
        super(R.layout.fragment_privacy_security);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding = FragmentPrivacySecurityBinding.bind(view);
        var container = ((ChatApplication) requireActivity().getApplication()).container();
        security = container.security();
        appLock = container.appLock();

        bindAppLockControls();

        binding.buttonBlockedUsers.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.blockedUsersFragment));
        binding.buttonActiveDevices.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.activeDevicesFragment));

        if (security == null) {
            binding.switchOnlineStatus.setEnabled(false);
            binding.switchReadReceipts.setEnabled(false);
            binding.switchDiscoverableName.setEnabled(false);
            binding.buttonGroupInvitePolicy.setEnabled(false);
            return;
        }

        security.observePrivacy().observe(getViewLifecycleOwner(), settings -> {
            if (binding == null) return;
            binding.switchOnlineStatus.setEnabled(settings != null);
            binding.switchReadReceipts.setEnabled(settings != null);
            binding.switchDiscoverableName.setEnabled(settings != null);
            binding.buttonGroupInvitePolicy.setEnabled(settings != null);
            if (settings == null) return;
            currentPrivacy = settings;
            bindingPrivacy = true;
            binding.switchOnlineStatus.setChecked(settings.showOnlineStatus());
            binding.switchReadReceipts.setChecked(settings.sendReadReceipts());
            binding.switchDiscoverableName.setChecked(settings.discoverableByName());
            updateGroupPolicyLabel(settings.groupInvitePolicy());
            bindingPrivacy = false;
        });

        security.observeBlockedUids().observe(getViewLifecycleOwner(), ids -> {
            if (binding == null) return;
            int count = ids == null ? 0 : ids.size();
            binding.buttonBlockedUsers.setText(count > 0
                    ? getString(R.string.blocked_users_count, count)
                    : getString(R.string.blocked_users_title));
        });

        binding.switchOnlineStatus.setOnCheckedChangeListener((btn, checked) -> {
            if (!bindingPrivacy) savePrivacy(PrivacySettings.of(
                    checked, currentPrivacy.sendReadReceipts(),
                    currentPrivacy.discoverableByName(), currentPrivacy.groupInvitePolicy()));
        });
        binding.switchReadReceipts.setOnCheckedChangeListener((btn, checked) -> {
            if (!bindingPrivacy) savePrivacy(PrivacySettings.of(
                    currentPrivacy.showOnlineStatus(), checked,
                    currentPrivacy.discoverableByName(), currentPrivacy.groupInvitePolicy()));
        });
        binding.switchDiscoverableName.setOnCheckedChangeListener((btn, checked) -> {
            if (!bindingPrivacy) savePrivacy(PrivacySettings.of(
                    currentPrivacy.showOnlineStatus(), currentPrivacy.sendReadReceipts(),
                    checked, currentPrivacy.groupInvitePolicy()));
        });
        binding.buttonGroupInvitePolicy.setOnClickListener(v -> chooseGroupInvitePolicy());
    }

    private void bindAppLockControls() {
        boolean enabled = appLock.isEnabled();
        binding.switchAppLock.setChecked(enabled);
        binding.buttonAppLockTimeout.setVisibility(enabled ? View.VISIBLE : View.GONE);
        updateTimeoutLabel(appLock.timeoutMs());

        binding.switchAppLock.setOnCheckedChangeListener((btn, checked) -> {
            if (checked) {
                int authenticators = AppLockManager.allowedAuthenticators(android.os.Build.VERSION.SDK_INT);
                int canAuth = BiometricManager.from(requireContext()).canAuthenticate(authenticators);
                if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
                    btn.setChecked(false);
                    Snackbar.make(binding.getRoot(), R.string.app_lock_unavailable, Snackbar.LENGTH_LONG).show();
                    return;
                }
            }
            appLock.setEnabled(checked);
            if (checked) appLock.onUnlocked(System.currentTimeMillis());
            binding.buttonAppLockTimeout.setVisibility(checked ? View.VISIBLE : View.GONE);
            updateWindowSecureFlag(checked);
        });

        binding.buttonAppLockTimeout.setOnClickListener(v -> chooseAppLockTimeout());
    }

    private void updateWindowSecureFlag(boolean secure) {
        var window = requireActivity().getWindow();
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    private void chooseGroupInvitePolicy() {
        String[] options = {
                getString(R.string.privacy_group_everyone),
                getString(R.string.privacy_group_contacts)
        };
        int selected = PrivacySettings.GROUP_CONTACTS_ONLY.equals(currentPrivacy.groupInvitePolicy()) ? 1 : 0;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.privacy_group_invite)
                .setSingleChoiceItems(options, selected, (dialog, which) -> {
                    String policy = which == 1 ? PrivacySettings.GROUP_CONTACTS_ONLY : PrivacySettings.GROUP_EVERYONE;
                    savePrivacy(PrivacySettings.of(
                            currentPrivacy.showOnlineStatus(),
                            currentPrivacy.sendReadReceipts(),
                            currentPrivacy.discoverableByName(),
                            policy));
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void chooseAppLockTimeout() {
        String[] labels = {
                getString(R.string.app_lock_timeout_immediate),
                getString(R.string.app_lock_timeout_1m),
                getString(R.string.app_lock_timeout_5m)
        };
        long[] values = {
                AppLockManager.TIMEOUT_IMMEDIATE_MS,
                AppLockManager.TIMEOUT_ONE_MINUTE_MS,
                AppLockManager.TIMEOUT_FIVE_MINUTES_MS
        };
        int selected = 1;
        long current = appLock.timeoutMs();
        for (int i = 0; i < values.length; i++) {
            if (values[i] == current) { selected = i; break; }
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.app_lock_timeout)
                .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                    appLock.setTimeoutMs(values[which]);
                    updateTimeoutLabel(values[which]);
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void updateGroupPolicyLabel(String policy) {
        String choice = PrivacySettings.GROUP_CONTACTS_ONLY.equals(policy)
                ? getString(R.string.privacy_group_contacts)
                : getString(R.string.privacy_group_everyone);
        binding.buttonGroupInvitePolicy.setText(getString(R.string.privacy_setting_value, getString(R.string.privacy_group_invite), choice));
    }

    private void updateTimeoutLabel(long timeoutMs) {
        int res = timeoutMs == AppLockManager.TIMEOUT_IMMEDIATE_MS
                ? R.string.app_lock_timeout_immediate
                : timeoutMs == AppLockManager.TIMEOUT_FIVE_MINUTES_MS
                        ? R.string.app_lock_timeout_5m
                        : R.string.app_lock_timeout_1m;
        binding.buttonAppLockTimeout.setText(getString(R.string.privacy_setting_value, getString(R.string.app_lock_timeout), getString(res)));
    }

    private void savePrivacy(PrivacySettings next) {
        if (security == null) return;
        security.updatePrivacy(next, result -> {
            if (binding == null) return;
            int msg = result instanceof ApiResult.Success<?> ? R.string.privacy_saved : R.string.privacy_save_error;
            Snackbar.make(binding.getRoot(), msg, Snackbar.LENGTH_SHORT).show();
        });
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
