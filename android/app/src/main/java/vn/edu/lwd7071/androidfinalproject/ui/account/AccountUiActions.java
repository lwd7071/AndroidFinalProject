package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.content.Context;
import android.os.CancellationSignal;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.os.LocaleListCompat;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.ClearCredentialException;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.repository.FirebaseAccounts;
import vn.edu.lwd7071.androidfinalproject.data.repository.ResultCallback;

final class AccountUiActions {
    private AccountUiActions() {}

    @android.annotation.SuppressLint("DiscouragedApi")
    static void pickGoogleIdToken(Fragment host, CancellationSignal signal, ResultCallback<String> callback) {
        var activity = host.requireActivity();
        int clientId = activity.getResources().getIdentifier("default_web_client_id", "string", activity.getPackageName());
        if (clientId == 0 || activity.getString(clientId).isBlank()) {
            callback.onResult(new ApiResult.Failure<>("GOOGLE_SIGN_IN_CONFIGURATION", null));
            return;
        }
        var request = new GetCredentialRequest.Builder()
                .addCredentialOption(new GetSignInWithGoogleOption.Builder(activity.getString(clientId)).build())
                .build();
        CredentialManager.create(activity).getCredentialAsync(activity, request, signal,
                ContextCompat.getMainExecutor(activity),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override public void onResult(GetCredentialResponse response) {
                        if (signal.isCanceled()) return;
                        if (response.getCredential() instanceof CustomCredential credential
                                && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
                            String idToken;
                            try {
                                idToken = GoogleIdTokenCredential.createFrom(credential.getData()).getIdToken();
                            } catch (Exception invalidToken) {
                                callback.onResult(new ApiResult.Failure<>("GOOGLE_SIGN_IN_FAILED", null));
                                return;
                            }
                            callback.onResult(new ApiResult.Success<>(idToken));
                            return;
                        }
                        callback.onResult(new ApiResult.Failure<>("GOOGLE_SIGN_IN_FAILED", null));
                    }

                    @Override public void onError(GetCredentialException error) {
                        if (signal.isCanceled()) return;
                        if (error instanceof GetCredentialCancellationException) {
                            callback.onResult(new ApiResult.Success<>(null));
                        } else {
                            String code = error instanceof NoCredentialException
                                    ? "GOOGLE_SIGN_IN_NO_CREDENTIAL" : "GOOGLE_SIGN_IN_FAILED";
                            callback.onResult(new ApiResult.Failure<>(code, null));
                        }
                    }
                });
    }

    static void signOut(Context context, FirebaseAccounts repo) {
        Context app = context.getApplicationContext();
        vn.edu.lwd7071.androidfinalproject.ui.call.CallSession.endBeforeSignOut(() -> repo.signOut(result -> {
            if (!(result instanceof ApiResult.Success<?>) || BuildConfig.USE_FIREBASE_EMULATORS) return;
            CredentialManager.create(app).clearCredentialStateAsync(new ClearCredentialStateRequest(),
                    null, ContextCompat.getMainExecutor(app),
                    new CredentialManagerCallback<Void, ClearCredentialException>() {
                        @Override public void onResult(Void ignored) {}
                        @Override public void onError(ClearCredentialException ignored) {}
                    });
        }));
    }

    static void confirmSignOut(Fragment host, FirebaseAccounts repo) {
        new MaterialAlertDialogBuilder(host.requireContext()).setMessage(R.string.account_confirm_sign_out)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.account_sign_out,
                        (dialog, which) -> signOut(host.requireContext(), repo)).show();
    }

    static void chooseLanguage(Fragment host) {
        String[] languageTags = {"en", "vi", "th", "id", "ja"};
        String[] languageNames = {"English", "Tiếng Việt", "ไทย", "Bahasa Indonesia", "日本語"};
        new MaterialAlertDialogBuilder(host.requireContext()).setTitle(R.string.account_language)
                .setItems(languageNames, (dialog, index) ->
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(
                                languageTags[index]))).show();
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
