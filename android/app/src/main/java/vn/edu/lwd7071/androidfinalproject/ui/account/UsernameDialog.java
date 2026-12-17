package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.app.Dialog;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.text.InputType;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.core.Validators;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentAccountBinding;

public final class UsernameDialog extends DialogFragment {
    static final String PASSWORD_LINKED = "convo-password-linked";
    private FragmentAccountBinding binding;
    private Runnable cancelGooglePicker;

    @NonNull @Override public Dialog onCreateDialog(Bundle savedInstanceState) {
        binding = FragmentAccountBinding.inflate(getLayoutInflater());
        binding.accountPrimary.setVisibility(View.GONE);
        binding.accountSecondary.setVisibility(View.GONE);
        binding.fieldName.setVisibility(View.VISIBLE);
        binding.fieldName.setHint(R.string.account_username);
        binding.fieldName.setHelperText(getString(R.string.account_username_format));
        binding.inputName.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        binding.fieldPassword.setHint(R.string.account_new_password);
        binding.fieldNewPassword.setHint(R.string.account_confirm_new_password);
        binding.inputPassword.setAutofillHints("newPassword");
        binding.inputNewPassword.setAutofillHints("newPassword");
        return new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.account_username)
                .setView(binding.getRoot())
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.account_save, null)
                .create();
    }

    @Override public void onStart() {
        super.onStart();
        var container = ((ChatApplication) requireActivity().getApplication()).container();
        var accounts = container.accounts();
        var user = container.auth().getCurrentUser();
        String owner = user == null ? null : user.getUid();
        var dialog = (AlertDialog) requireDialog();
        var vm = new ViewModelProvider(this).get(AccountViewModel.class);
        var save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        var cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        var layout = binding;
        save.setOnClickListener(v -> {
            String username = layout.inputName.getText().toString();
            layout.fieldName.setError(null);
            if (!Validators.isValidUsername(username)) {
                layout.fieldName.setError(getString(R.string.account_username_format));
                return;
            }
            if (accounts.canChangePassword()) {
                vm.<String>perform(cb -> accounts.saveUsername(username, cb), true, false);
                return;
            }
            String password = layout.inputPassword.getText().toString();
            boolean valid = Validators.isValidPassword(password);
            boolean matches = password.contentEquals(layout.inputNewPassword.getText());
            layout.fieldPassword.setError(valid ? null : getString(R.string.account_short_password));
            layout.fieldNewPassword.setError(matches ? null : getString(R.string.account_passwords_do_not_match));
            if (!valid || !matches || owner == null || !accounts.canCreateConvoPassword()) return;
            vm.<String>perform(cb -> {
                var signal = new CancellationSignal();
                cancelGooglePicker = () -> {
                    signal.cancel();
                    cb.onResult(new ApiResult.Failure<>("GOOGLE_SETUP_CANCELLED", null));
                };
                AccountUiActions.pickGoogleIdToken(this, signal, result -> {
                    cancelGooglePicker = null;
                    if (result instanceof ApiResult.Failure<?> error) {
                        cb.onResult(new ApiResult.Failure<>(error.code(), null));
                        return;
                    }
                    String idToken = ((ApiResult.Success<String>) result).value();
                    if (idToken == null) {
                        cb.onResult(new ApiResult.Failure<>("GOOGLE_SETUP_CANCELLED", null));
                        return;
                    }
                    accounts.createConvoPassword(owner, idToken, password, linked -> {
                        if (linked instanceof ApiResult.Failure<?> error) {
                            cb.onResult(new ApiResult.Failure<>(error.code(), null));
                        } else {
                            accounts.saveUsername(username, cb);
                        }
                    });
                });
            }, true, false);
        });
        vm.state().removeObservers(this);
        vm.state().observe(this, state -> {
            if (binding != layout) return;
            save.setEnabled(!state.busy());
            cancel.setEnabled(!state.busy());
            setCancelable(!state.busy());
            layout.fieldName.setEnabled(!state.busy());
            layout.fieldPassword.setEnabled(!state.busy());
            layout.fieldNewPassword.setEnabled(!state.busy());
            layout.accountProgress.setVisibility(state.busy() ? View.VISIBLE : View.GONE);
            layout.accountStatus.setVisibility(View.GONE);
            boolean needsPassword = accounts.canCreateConvoPassword();
            boolean justLinked = layout.fieldPassword.getVisibility() == View.VISIBLE && accounts.canChangePassword();
            layout.fieldPassword.setVisibility(needsPassword ? View.VISIBLE : View.GONE);
            layout.fieldNewPassword.setVisibility(needsPassword ? View.VISIBLE : View.GONE);
            dialog.setTitle(needsPassword ? R.string.account_username_setup : R.string.account_username);
            save.setText(needsPassword ? R.string.account_confirm_with_google : R.string.account_save);
            if (justLinked) {
                layout.inputPassword.setText(null);
                layout.inputNewPassword.setText(null);
                getParentFragmentManager().setFragmentResult(PASSWORD_LINKED, new Bundle());
            }
            if (state.error() != null && !"GOOGLE_SETUP_CANCELLED".equals(state.error())) {
                showError(state.error());
                if (justLinked) {
                    layout.accountStatus.setText(getString(R.string.account_password_linked_retry,
                            layout.accountStatus.getText()));
                }
            }
            if (state.close()) {
                vm.clear();
                Snackbar.make(requireActivity().findViewById(android.R.id.content),
                        R.string.account_done, Snackbar.LENGTH_SHORT).show();
                dismiss();
            }
        });
        if (accounts.canChangePassword() && !vm.state().getValue().busy() && layout.inputName.length() == 0) {
            accounts.readUsername(result -> {
                if (binding != layout || vm.state().getValue().busy() || layout.inputName.length() != 0) return;
                if (result instanceof ApiResult.Success<String> success) {
                    layout.inputName.setText(success.value());
                } else if (result instanceof ApiResult.Failure<?> error) showError(error.code());
            });
        }
    }

    private void showError(String code) {
        int message = switch (code) {
            case "USERNAME_TAKEN" -> R.string.account_username_taken;
            case "INVALID_USERNAME" -> R.string.account_username_format;
            case "ERROR_NETWORK_REQUEST_FAILED" -> R.string.account_network;
            case "ERROR_TOO_MANY_REQUESTS" -> R.string.account_rate_limited;
            case "UNAUTHENTICATED" -> R.string.account_session_expired;
            case "INVALID_PASSWORD", "ERROR_WEAK_PASSWORD" -> R.string.account_short_password;
            case "ERROR_USER_MISMATCH", "ERROR_INVALID_CREDENTIAL", "ERROR_REQUIRES_RECENT_LOGIN",
                    "GOOGLE_SIGN_IN_FAILED", "GOOGLE_SIGN_IN_NO_CREDENTIAL" -> R.string.account_confirm_google_failed;
            case "GOOGLE_SIGN_IN_CONFIGURATION" -> R.string.account_google_configuration;
            case "ERROR_EMAIL_ALREADY_IN_USE", "ERROR_CREDENTIAL_ALREADY_IN_USE",
                    "ERROR_PROVIDER_ALREADY_LINKED" -> R.string.account_google_conflict;
            case "ERROR_OPERATION_NOT_ALLOWED" -> R.string.account_service_unavailable;
            default -> R.string.account_error;
        };
        binding.accountStatus.setText(message);
        binding.accountStatus.setVisibility(View.VISIBLE);
    }

    @Override public void onDestroyView() {
        binding = null;
        if (cancelGooglePicker != null) {
            Runnable cancel = cancelGooglePicker;
            cancelGooglePicker = null;
            cancel.run();
        }
        super.onDestroyView();
    }
}
