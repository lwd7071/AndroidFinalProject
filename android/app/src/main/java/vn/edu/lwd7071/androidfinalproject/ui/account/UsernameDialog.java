package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.app.Dialog;
import android.os.Bundle;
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
    private FragmentAccountBinding binding;

    @NonNull @Override public Dialog onCreateDialog(Bundle savedInstanceState) {
        binding = FragmentAccountBinding.inflate(getLayoutInflater());
        binding.accountPrimary.setVisibility(View.GONE);
        binding.accountSecondary.setVisibility(View.GONE);
        binding.fieldName.setVisibility(View.VISIBLE);
        binding.fieldName.setHint(R.string.account_username);
        binding.fieldName.setHelperText(getString(R.string.account_username_format));
        binding.inputName.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        return new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.account_username)
                .setView(binding.getRoot())
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.account_save, null)
                .create();
    }

    @Override public void onStart() {
        super.onStart();
        var accounts = ((ChatApplication) requireActivity().getApplication()).container().accounts();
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
            vm.<String>perform(cb -> accounts.saveUsername(username, cb), true, false);
        });
        vm.state().removeObservers(this);
        vm.state().observe(this, state -> {
            if (binding != layout) return;
            save.setEnabled(!state.busy());
            cancel.setEnabled(!state.busy());
            setCancelable(!state.busy());
            layout.fieldName.setEnabled(!state.busy());
            layout.accountProgress.setVisibility(state.busy() ? View.VISIBLE : View.GONE);
            layout.accountStatus.setVisibility(View.GONE);
            if (state.error() != null) showError(state.error());
            if (state.close()) {
                vm.clear();
                Snackbar.make(requireActivity().findViewById(android.R.id.content),
                        R.string.account_done, Snackbar.LENGTH_SHORT).show();
                dismiss();
            }
        });
        if (!vm.state().getValue().busy() && layout.inputName.length() == 0) {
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
            case "ERROR_OPERATION_NOT_ALLOWED" -> R.string.account_service_unavailable;
            default -> R.string.account_error;
        };
        binding.accountStatus.setText(message);
        binding.accountStatus.setVisibility(View.VISIBLE);
    }

    @Override public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
