package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.content.Context;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.os.LocaleListCompat;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.exceptions.ClearCredentialException;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.repository.FirebaseAccounts;

final class AccountUiActions {
    private AccountUiActions() {}

    static void signOut(Context context, FirebaseAccounts repo) {
        Context app = context.getApplicationContext();
        repo.signOut(result -> {
            if (!(result instanceof ApiResult.Success<?>) || BuildConfig.USE_FIREBASE_EMULATORS) return;
            CredentialManager.create(app).clearCredentialStateAsync(new ClearCredentialStateRequest(),
                    null, ContextCompat.getMainExecutor(app),
                    new CredentialManagerCallback<Void, ClearCredentialException>() {
                        @Override public void onResult(Void ignored) {}
                        @Override public void onError(ClearCredentialException ignored) {}
                    });
        });
    }

    static void confirmSignOut(Fragment host, FirebaseAccounts repo) {
        new MaterialAlertDialogBuilder(host.requireContext()).setMessage(R.string.account_confirm_sign_out)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.account_sign_out,
                        (dialog, which) -> signOut(host.requireContext(), repo)).show();
    }

    static void chooseLanguage(Fragment host) {
        new MaterialAlertDialogBuilder(host.requireContext()).setTitle(R.string.account_language)
                .setItems(new CharSequence[]{"English", "Tiếng Việt"}, (dialog, index) ->
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(
                                index == 0 ? "en" : "vi"))).show();
    }

    static void chooseTheme(Fragment host) {
        new MaterialAlertDialogBuilder(host.requireContext()).setTitle(R.string.account_theme)
                .setItems(new CharSequence[]{host.getString(R.string.account_theme_system),
                        host.getString(R.string.account_theme_light), host.getString(R.string.account_theme_dark)},
                        (dialog, index) -> {
                            int mode = new int[]{AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                                    AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES}[index];
                            host.requireContext().getSharedPreferences("appearance", Context.MODE_PRIVATE)
                                    .edit().putInt("theme", mode).apply();
                            AppCompatDelegate.setDefaultNightMode(mode);
                        }).show();
    }
}
