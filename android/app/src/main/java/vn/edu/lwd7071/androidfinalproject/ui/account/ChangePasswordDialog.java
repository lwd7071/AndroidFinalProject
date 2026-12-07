package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.app.Dialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.Validators;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentAccountBinding;

public final class ChangePasswordDialog extends DialogFragment {
    private FragmentAccountBinding binding;
    private TextWatcher watcher;

    @NonNull @Override public Dialog onCreateDialog(Bundle savedInstanceState) {
        binding = FragmentAccountBinding.inflate(LayoutInflater.from(requireContext()));
        binding.fieldPassword.setVisibility(View.VISIBLE);
        binding.fieldPassword.setHint(getString(R.string.account_current_password));
        binding.fieldNewPassword.setVisibility(View.VISIBLE);
        binding.accountPrimary.setVisibility(View.GONE);
        binding.accountSecondary.setVisibility(View.GONE);
        return new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.change_password_title)
                .setView(binding.getRoot()).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.change_password_title, null).create();
    }

    @Override public void onStart() {
        super.onStart();
        var dialog = (AlertDialog) requireDialog();
        var vm = new ViewModelProvider(this).get(AccountViewModel.class);
        var repo = ((ChatApplication) requireActivity().getApplication()).container().accounts();
        var submit = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        submit.setOnClickListener(view -> {
            String previous = binding.inputPassword.getText().toString();
            String next = binding.inputNewPassword.getText().toString();
            if (!Validators.isValidPassword(next)) {
                binding.fieldNewPassword.setError(getString(R.string.account_short_password));
                return;
            }
            vm.<Void>perform(cb -> repo.changePassword(previous, next, cb), true, false);
        });
        watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                binding.fieldPassword.setError(null);
                binding.fieldNewPassword.setError(null);
                binding.accountStatus.setVisibility(View.GONE);
                submit.setEnabled(!vm.state().getValue().busy() && fieldsPresent());
            }
            @Override public void afterTextChanged(Editable s) {}
        };
        binding.inputPassword.addTextChangedListener(watcher);
        binding.inputNewPassword.addTextChangedListener(watcher);
        vm.state().removeObservers(this);
        vm.state().observe(this, state -> {
            if (binding == null) return;
            submit.setEnabled(!state.busy() && fieldsPresent());
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!state.busy());
            setCancelable(!state.busy());
            binding.fieldPassword.setEnabled(!state.busy());
            binding.fieldNewPassword.setEnabled(!state.busy());
            binding.accountProgress.setVisibility(state.busy() ? View.VISIBLE : View.GONE);
            binding.fieldPassword.setError(null);
            binding.accountStatus.setVisibility(View.GONE);
            if (state.error() != null) {
                switch (state.error()) {
                    case "WRONG_CURRENT_PASSWORD" ->
                        binding.fieldPassword.setError(getString(R.string.account_bad_current_password));
                    case "INVALID_CURRENT_PASSWORD" ->
                        binding.fieldPassword.setError(getString(R.string.account_required));
                    case "INVALID_PASSWORD", "ERROR_WEAK_PASSWORD" ->
                        binding.fieldNewPassword.setError(getString(R.string.account_short_password));
                    case "ERROR_NETWORK_REQUEST_FAILED", "UNAVAILABLE", "DEADLINE_EXCEEDED" -> status(R.string.account_network);
                    case "ERROR_TOO_MANY_REQUESTS", "RESOURCE_EXHAUSTED" -> status(R.string.account_rate_limited);
                    case "ERROR_REQUIRES_RECENT_LOGIN" -> status(R.string.account_reauth_required);
                    case "UNAUTHENTICATED", "ERROR_USER_TOKEN_EXPIRED", "ERROR_INVALID_USER_TOKEN" ->
                        status(R.string.account_session_expired);
                    case "PERMISSION_DENIED" -> status(R.string.account_permission_denied);
                    case "ERROR_USER_DISABLED" -> status(R.string.account_disabled);
                    case "BUSY", "ABORTED" -> status(R.string.account_busy);
                    default -> status(R.string.account_error);
                }
            }
            if (state.close()) {
                vm.clear();
                Snackbar.make(requireActivity().findViewById(android.R.id.content), R.string.account_done, Snackbar.LENGTH_SHORT).show();
                dismiss();
            }
        });
    }

    private boolean fieldsPresent() {
        return binding.inputPassword.length() > 0 && binding.inputNewPassword.length() > 0;
    }
    private void status(int text) {
        binding.accountStatus.setText(text);
        binding.accountStatus.setVisibility(View.VISIBLE);
    }
    @Override public void onStop() {
        if (binding != null && watcher != null) {
            binding.inputPassword.removeTextChangedListener(watcher);
            binding.inputNewPassword.removeTextChangedListener(watcher);
            watcher = null;
        }
        super.onStop();
    }
    @Override public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
