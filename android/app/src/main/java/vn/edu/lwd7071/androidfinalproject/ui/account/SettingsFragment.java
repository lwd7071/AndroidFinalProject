package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.auth.GoogleAuthProvider;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentSettingsBinding;

public final class SettingsFragment extends Fragment {
    public SettingsFragment() { super(R.layout.fragment_settings); }

    @Override public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        var binding = FragmentSettingsBinding.bind(view);
        binding.accountTheme.setOnClickListener(v -> AccountUiActions.chooseTheme(this));
        binding.accountLanguage.setOnClickListener(v -> AccountUiActions.chooseLanguage(this));
        binding.settingsNotifications.setOnClickListener(this::openNotificationSettings);
        binding.settingsVersion.setText(getString(R.string.settings_version, BuildConfig.VERSION_NAME));

        var container = ((ChatApplication) requireActivity().getApplication()).container();
        if (BuildConfig.DEMO_INBOX || !container.isFirebaseConfigured()) return;

        var accounts = container.accounts();
        binding.settingsAccount.setVisibility(View.VISIBLE);
        binding.settingsPrivacySecurity.setOnClickListener(v ->
                androidx.navigation.fragment.NavHostFragment.findNavController(this)
                        .navigate(R.id.privacySecurityFragment));
        var user = container.auth().getCurrentUser();
        boolean usesGoogle = user != null && user.getProviderData().stream()
                .anyMatch(provider -> GoogleAuthProvider.PROVIDER_ID.equals(provider.getProviderId()));
        binding.settingsSecurity.setVisibility(View.VISIBLE);
        Runnable updatePasswordRows = () -> {
            boolean hasPassword = accounts.canChangePassword();
            boolean canSetUpUsername = accounts.canCreateConvoPassword();
            binding.settingsChangePassword.setVisibility(hasPassword ? View.VISIBLE : View.GONE);
            binding.settingsResetPassword.setVisibility(hasPassword ? View.VISIBLE : View.GONE);
            binding.settingsUsername.setVisibility(accounts.supportsUsernameSignIn() && (hasPassword || canSetUpUsername)
                    ? View.VISIBLE : View.GONE);
            binding.settingsUsername.setText(hasPassword ? R.string.account_username : R.string.account_username_setup);
            binding.settingsSecurityInfo.setText(usesGoogle
                    ? R.string.settings_google_sign_in : R.string.settings_no_password);
            binding.settingsSecurityInfo.setVisibility(hasPassword ? View.GONE : View.VISIBLE);
            binding.settingsGoogleSecurity.setVisibility(usesGoogle && !hasPassword ? View.VISIBLE : View.GONE);
        };
        updatePasswordRows.run();
        getChildFragmentManager().setFragmentResultListener(UsernameDialog.PASSWORD_LINKED,
                getViewLifecycleOwner(), (key, result) -> updatePasswordRows.run());
        binding.settingsUsername.setOnClickListener(v -> {
            var manager = getChildFragmentManager();
            if (manager.findFragmentByTag("login-username") == null) {
                new UsernameDialog().showNow(manager, "login-username");
            }
        });
        binding.settingsGoogleSecurity.setOnClickListener(this::openGoogleSecurity);
        binding.settingsChangePassword.setOnClickListener(v -> {
            var manager = getChildFragmentManager();
            if (manager.findFragmentByTag("change-password") == null) {
                new ChangePasswordDialog().showNow(manager, "change-password");
            }
        });
        binding.settingsResetPassword.setOnClickListener(v -> {
            var manager = getChildFragmentManager();
            if (manager.findFragmentByTag("reset-password") == null) {
                new ResetPasswordDialog().showNow(manager, "reset-password");
            }
        });
        binding.accountSignOut.setOnClickListener(v -> AccountUiActions.confirmSignOut(this, accounts));
    }

    private void openGoogleSecurity(View view) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/security")));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Snackbar.make(view, R.string.settings_google_security_unavailable, Snackbar.LENGTH_SHORT).show();
        }
    }

    private void openNotificationSettings(View view) {
        String packageName = requireContext().getPackageName();
        try {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName));
            return;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            // Some devices only expose the app details screen.
        }
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Snackbar.make(view, R.string.settings_notifications_unavailable, Snackbar.LENGTH_SHORT).show();
        }
    }
}
