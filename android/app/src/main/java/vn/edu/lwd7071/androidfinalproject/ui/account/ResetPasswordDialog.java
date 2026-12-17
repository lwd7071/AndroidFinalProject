package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.app.Dialog;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.Validators;

public final class ResetPasswordDialog extends DialogFragment {
    @NonNull @Override public Dialog onCreateDialog(Bundle savedInstanceState) {
        return new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.settings_reset_password)
                .setMessage(R.string.account_session_expired)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.account_send_reset_link, null)
                .create();
    }

    @Override public void onStart() {
        super.onStart();
        var container = ((ChatApplication) requireActivity().getApplication()).container();
        var accounts = container.accounts();
        var auth = container.auth();
        var user = auth.getCurrentUser();
        String email = user == null ? null : user.getEmail();
        boolean canReset = accounts.canChangePassword() && Validators.isValidEmail(email);
        var vm = new ViewModelProvider(this).get(AccountViewModel.class);
        var dialog = (AlertDialog) requireDialog();
        var send = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        var cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);

        send.setOnClickListener(view -> {
            var currentUser = auth.getCurrentUser();
            if (!canReset || currentUser == null || !user.getUid().equals(currentUser.getUid())
                    || !email.equals(currentUser.getEmail()) || !accounts.canChangePassword()) {
                dialog.setMessage(getString(R.string.account_session_expired));
                send.setEnabled(false);
                return;
            }
            vm.<Void>perform(callback -> accounts.requestPasswordReset(email, callback),
                    false, false, R.string.account_reset_requested);
        });

        vm.state().removeObservers(this);
        vm.state().observe(this, state -> {
            boolean sent = state.notice() != 0;
            send.setVisibility(sent || !canReset ? View.GONE : View.VISIBLE);
            send.setEnabled(!state.busy());
            cancel.setEnabled(!state.busy());
            cancel.setText(sent || !canReset ? android.R.string.ok : android.R.string.cancel);
            setCancelable(!state.busy());

            if (sent) {
                dialog.setMessage(getString(state.notice()));
            } else if (state.busy()) {
                dialog.setMessage(getString(R.string.settings_reset_sending));
            } else if (state.error() != null) {
                int error = switch (state.error()) {
                    case "ERROR_NETWORK_REQUEST_FAILED" -> R.string.account_network;
                    case "ERROR_TOO_MANY_REQUESTS" -> R.string.account_rate_limited;
                    default -> R.string.account_error;
                };
                dialog.setMessage(getString(error));
            } else if (canReset) {
                dialog.setMessage(getString(R.string.settings_reset_confirmation, email));
            }
        });
    }
}
