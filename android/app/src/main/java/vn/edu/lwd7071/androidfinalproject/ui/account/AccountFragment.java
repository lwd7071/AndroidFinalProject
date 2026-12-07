package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.content.Context;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.View;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.ClearCredentialException;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.core.os.LocaleListCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputLayout;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.core.Validators;
import vn.edu.lwd7071.androidfinalproject.data.repository.FirebaseAccounts;
import vn.edu.lwd7071.androidfinalproject.data.repository.ResultCallback;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentAccountBinding;
import vn.edu.lwd7071.androidfinalproject.model.User;

public final class AccountFragment extends Fragment {
    private FragmentAccountBinding binding;
    private AccountViewModel vm;
    private int screen;
    private boolean seeded;
    private Runnable cancelGooglePicker;

    public AccountFragment() { super(R.layout.fragment_account); }

    @Override public void onViewCreated(View view, Bundle saved) {
        binding = FragmentAccountBinding.bind(view);
        NavController nav = NavHostFragment.findNavController(this);
        screen = nav.getCurrentDestination().getId();
        vm = new ViewModelProvider(this).get(AccountViewModel.class);
        var container = ((ChatApplication) requireActivity().getApplication()).container();
        FirebaseAccounts accounts;
        try { accounts = BuildConfig.DEMO_INBOX ? null : container.accounts(); }
        catch (IllegalStateException missingConfiguration) { accounts = null; }
        if (accounts == null) {
            show(binding.accountPrimary, false);
            show(binding.accountSecondary, false);
            status(BuildConfig.DEMO_INBOX ? R.string.profile_pending : R.string.account_configuration);
            return;
        }
        FirebaseAccounts repo = accounts;
        if (screen == R.id.sessionFragment) {
            status(R.string.account_checking);
            show(binding.accountProgress, true);
            action(binding.accountPrimary, R.string.account_retry, repo::retrySession);
            action(binding.accountSecondary, R.string.account_sign_out, () -> signOut(repo));
        } else if (screen == R.id.loginFragment || screen == R.id.registerFragment) {
            boolean register = screen == R.id.registerFragment;
            show(binding.fieldEmail, true);
            show(binding.fieldPassword, true);
            show(binding.fieldName, register);
            show(binding.fieldPhone, register);
            action(binding.accountPrimary, register ? R.string.account_create : R.string.login_title, () -> {
                String email = text(binding.fieldEmail), password = text(binding.fieldPassword);
                if (!validate(binding.fieldEmail, Validators.isValidEmail(email), R.string.account_invalid_email)
                        | !validate(binding.fieldPassword, register ? Validators.isValidPassword(password) : !password.isEmpty(),
                        register ? R.string.account_short_password : R.string.account_required)) return;
                if (register) {
                    if (!profileValid()) return;
                    vm.<User>perform(cb -> repo.register(email, password, text(binding.fieldName), text(binding.fieldPhone), cb), false, false);
                } else vm.<User>perform(cb -> repo.signIn(email, password, cb), false, false);
            });
            if (register) show(binding.accountSecondary, false);
            else action(binding.accountSecondary, R.string.register_title, () -> nav.navigate(R.id.registerFragment));
            if (!register && !BuildConfig.USE_FIREBASE_EMULATORS) {
                show(binding.accountGoogle, true);
                binding.accountGoogle.setOnClickListener(v ->
                        vm.<User>perform(cb -> requestGoogleSignIn(repo, cb), false, false));
            }
            binding.inputPassword.setOnEditorActionListener((v, id, event) -> {
                if (id != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) return false;
                binding.accountPrimary.performClick();
                return true;
            });
        } else if (screen == R.id.completeProfileFragment || screen == R.id.editProfileFragment) {
            boolean complete = screen == R.id.completeProfileFragment;
            show(binding.fieldName, true);
            show(binding.fieldPhone, true);
            if (complete) {
                show(binding.accountInfo, true);
                binding.accountInfo.setText(repo.currentEmail());
                if (saved == null && repo.registrationDraft() != null) {
                    var draft = repo.registrationDraft();
                    binding.inputName.setText(draft.name());
                    binding.inputPhone.setText(draft.phone());
                }
                action(binding.accountSecondary, R.string.account_sign_out, () -> confirmSignOut(repo));
            } else {
                show(binding.accountSecondary, false);
                show(binding.accountAvatar, true);
                show(binding.accountInfo, true);
                binding.accountInfo.setText(repo.currentEmail());
                seeded = false;
                repo.observeSelf().observe(getViewLifecycleOwner(), user -> {
                    if (user != null && !seeded) {
                        seeded = true;
                        binding.inputName.setText(user.displayName());
                        binding.inputPhone.setText(user.phone());
                    }
                });
            }
            action(binding.accountPrimary, complete ? R.string.account_continue : R.string.account_save, () -> {
                if (!profileValid()) return;
                String name = text(binding.fieldName), phone = text(binding.fieldPhone);
                if (complete) vm.<User>perform(cb -> repo.completeProfile(name, phone, cb), false, false);
                else vm.<Void>perform(cb -> repo.updateProfile(name, phone, cb), true, false);
            });
        } else if (screen == R.id.addContactFragment) {
            show(binding.searchByName, true);
            show(binding.fieldPhone, true);
            show(binding.accountSecondary, false);
            action(binding.accountPrimary, R.string.account_find, () -> {
                if (binding.searchByName.isChecked()) {
                    String name = text(binding.fieldName).trim();
                    vm.search(cb -> repo.searchByNamePrefix(name, cb));
                } else {
                    String phone = Validators.normalizePhone(text(binding.fieldPhone));
                    if (validate(binding.fieldPhone, phone != null, R.string.account_invalid_phone)) {
                        vm.<User>perform(cb -> repo.findByPhone(phone, cb), false, true);
                    }
                }
            });
        } else {
            show(binding.accountAvatar, true);
            show(binding.accountInfo, true);
            show(binding.accountLanguage, true);
            show(binding.accountTheme, true);
            show(binding.accountSignOut, true);
            repo.observeSelf().observe(getViewLifecycleOwner(), user -> {
                if (user != null) binding.accountInfo.setText(getString(R.string.account_profile_info,
                        user.displayName(), user.email(), user.phone()));
            });
            action(binding.accountPrimary, R.string.edit_profile_title, () -> nav.navigate(R.id.editProfileFragment));
            show(binding.accountSecondary, repo.canChangePassword());
            action(binding.accountSecondary, R.string.change_password_title, () -> {
                var manager = getChildFragmentManager();
                if (manager.findFragmentByTag("change-password") == null) {
                    new ChangePasswordDialog().showNow(manager, "change-password");
                }
            });
            binding.accountLanguage.setOnClickListener(v -> language());
            binding.accountTheme.setOnClickListener(v -> theme());
            binding.accountSignOut.setOnClickListener(v -> confirmSignOut(repo));
        }
        if (screen != R.id.sessionFragment) vm.state().observe(getViewLifecycleOwner(), state -> render(repo, nav, state));
    }

    private void render(FirebaseAccounts repo, NavController nav, AccountViewModel.State state) {
        show(binding.accountProgress, state.busy());
        updatePrimary(state.busy());
        binding.accountSecondary.setEnabled(!state.busy());
        binding.accountGoogle.setEnabled(!state.busy());
        binding.searchByName.setEnabled(!state.busy());
        binding.accountResults.setEnabled(!state.busy());
        for (TextInputLayout input : new TextInputLayout[]{binding.fieldName, binding.fieldEmail,
                binding.fieldPhone, binding.fieldPassword, binding.fieldNewPassword}) input.setEnabled(!state.busy());
        status(0);
        if (state.error() != null) showError(state.error());
        if (screen == R.id.addContactFragment) {
            User match = state.match();
            boolean byName = binding.searchByName.isChecked();
            boolean visible = match != null && (byName || match.phone().equals(Validators.normalizePhone(text(binding.fieldPhone))));
            show(binding.accountResults, byName && !state.results().isEmpty());
            binding.accountResults.setOnClickListener(view -> {
                var people = state.results();
                String[] labels = people.stream().map(user -> getString(R.string.account_contact_info,
                        user.displayName(), user.phone())).toArray(String[]::new);
                new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.account_choose_result)
                        .setItems(labels, (dialog, which) -> vm.select(people.get(which)))
                        .setNegativeButton(android.R.string.cancel, null).show();
            });
            show(binding.accountInfo, visible);
            show(binding.accountAvatar, visible);
            show(binding.accountSecondary, visible);
            if (visible) {
                binding.accountInfo.setText(getString(R.string.account_contact_info, match.displayName(), match.phone()));
                action(binding.accountSecondary, R.string.add_contact_title,
                        () -> vm.<Void>perform(cb -> repo.addContact(match.uid(), cb), true, false));
            }
        }
        if (state.close()) {
            vm.clear();
            Snackbar.make(requireActivity().findViewById(android.R.id.content), R.string.account_done, Snackbar.LENGTH_SHORT).show();
            nav.popBackStack();
        }
    }

    @Override public void onViewStateRestored(Bundle state) {
        super.onViewStateRestored(state);
        if (screen == R.id.sessionFragment) return;
        if (screen == R.id.editProfileFragment && (present(binding.fieldName) || present(binding.fieldPhone))) seeded = true;
        if (screen == R.id.addContactFragment) {
            updateSearchMode(binding.searchByName.isChecked());
            binding.searchByName.setOnCheckedChangeListener((button, checked) -> {
                updateSearchMode(checked);
                vm.clear();
            });
        }
        for (TextInputLayout field : new TextInputLayout[]{binding.fieldName, binding.fieldEmail,
                binding.fieldPhone, binding.fieldPassword}) {
            field.getEditText().addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    field.setError(null);
                    if (field == binding.fieldName && screen != R.id.addContactFragment
                            && s.length() > 0 && s.toString().trim().isEmpty())
                        field.setError(getString(R.string.account_invalid_name));
                    if (screen == R.id.addContactFragment && !vm.state().getValue().busy()) vm.clear();
                    updatePrimary(vm.state().getValue().busy());
                }
                @Override public void afterTextChanged(android.text.Editable s) {}
            });
        }
        updatePrimary(vm.state().getValue().busy());
    }

    private void updateSearchMode(boolean byName) {
        show(binding.fieldName, byName);
        show(binding.fieldPhone, !byName);
    }

    private void updatePrimary(boolean busy) {
        boolean required = true;
        if (screen == R.id.loginFragment || screen == R.id.registerFragment) {
            required = present(binding.fieldEmail) && binding.inputPassword.length() > 0;
        }
        if (screen == R.id.registerFragment || screen == R.id.editProfileFragment || screen == R.id.completeProfileFragment) {
            required &= present(binding.fieldName) && present(binding.fieldPhone);
        }
        if (screen == R.id.addContactFragment) {
            required = present(binding.searchByName.isChecked() ? binding.fieldName : binding.fieldPhone);
        }
        binding.accountPrimary.setEnabled(!busy && required);
    }

    private static boolean present(TextInputLayout field) { return !text(field).trim().isEmpty(); }

    private void showError(String code) {
        switch (code) {
            case "INVALID_NAME" -> binding.fieldName.setError(getString(R.string.account_invalid_name));
            case "INVALID_PHONE" -> binding.fieldPhone.setError(getString(R.string.account_invalid_phone));
            case "INVALID_EMAIL", "ERROR_INVALID_EMAIL" ->
                    binding.fieldEmail.setError(getString(R.string.account_invalid_email));
            case "INVALID_PASSWORD", "ERROR_WEAK_PASSWORD" -> binding.fieldPassword.setError(getString(
                    screen == R.id.loginFragment ? R.string.account_required : R.string.account_short_password));
            case "PHONE_ALREADY_EXISTS" -> binding.fieldPhone.setError(getString(R.string.account_phone_taken));
            case "ERROR_EMAIL_ALREADY_IN_USE" -> binding.fieldEmail.setError(getString(R.string.account_email_taken));
            case "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND", "ERROR_INVALID_LOGIN_CREDENTIALS" -> status(R.string.account_bad_credentials);
            case "ERROR_NETWORK_REQUEST_FAILED", "UNAVAILABLE", "DEADLINE_EXCEEDED" -> status(R.string.account_network);
            case "BUSY", "ABORTED" -> status(R.string.account_busy);
            case "UNAUTHENTICATED", "ERROR_USER_TOKEN_EXPIRED", "ERROR_INVALID_USER_TOKEN" ->
                    status(R.string.account_session_expired);
            case "PERMISSION_DENIED" -> status(R.string.account_permission_denied);
            case "ERROR_TOO_MANY_REQUESTS", "RESOURCE_EXHAUSTED" -> status(R.string.account_rate_limited);
            case "ERROR_USER_DISABLED" -> status(R.string.account_disabled);
            case "ERROR_OPERATION_NOT_ALLOWED", "FAILED_PRECONDITION" -> status(R.string.account_service_unavailable);
            case "INDEX_MISMATCH" -> status(R.string.account_profile_out_of_sync);
            case "NOT_READY" -> status(R.string.account_not_ready);
            case "NOT_FOUND" -> status(R.string.account_not_found);
            case "NAME_NOT_FOUND" -> status(R.string.account_name_not_found);
            case "SELF_CONTACT" -> status(R.string.account_self_contact);
            case "CONTACT_EXISTS" -> status(R.string.account_contact_exists);
            case "ROLLBACK_INCOMPLETE" -> status(R.string.account_rollback);
            case "GOOGLE_SIGN_IN_CONFIGURATION" -> status(R.string.account_google_configuration);
            case "GOOGLE_SIGN_IN_FAILED" -> status(R.string.account_google_failed);
            case "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL", "ERROR_CREDENTIAL_ALREADY_IN_USE" ->
                    status(R.string.account_google_conflict);
            case "PROFILE_REQUIRED" -> {
                if (screen != R.id.loginFragment && screen != R.id.completeProfileFragment)
                    status(R.string.account_profile_required);
            }
            default -> status(R.string.account_error);
        }
    }

    @android.annotation.SuppressLint("DiscouragedApi")
    private void requestGoogleSignIn(FirebaseAccounts repo, ResultCallback<User> callback) {
        var activity = requireActivity();
        // Google Services generates the resource only for configs that contain a Web OAuth client.
        int clientId = getResources().getIdentifier("default_web_client_id", "string", activity.getPackageName());
        if (clientId == 0 || getString(clientId).trim().isEmpty()) {
            callback.onResult(new ApiResult.Failure<>("GOOGLE_SIGN_IN_CONFIGURATION", null));
            return;
        }
        var credentials = CredentialManager.create(activity);
        var request = new GetCredentialRequest.Builder()
                .addCredentialOption(new GetSignInWithGoogleOption.Builder(getString(clientId)).build())
                .build();
        var signal = new CancellationSignal();
        Runnable cancel = () -> {
            signal.cancel();
            callback.onResult(new ApiResult.Success<>(null));
        };
        cancelGooglePicker = cancel;
        credentials.getCredentialAsync(activity, request, signal, ContextCompat.getMainExecutor(activity),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override public void onResult(GetCredentialResponse response) {
                        if (cancelGooglePicker != cancel) return;
                        cancelGooglePicker = null;
                        if (response.getCredential() instanceof CustomCredential credential
                                && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
                            GoogleIdTokenCredential token;
                            try {
                                token = GoogleIdTokenCredential.createFrom(credential.getData());
                            } catch (Exception invalidToken) {
                                // googleid 1.1.1 throws a checked exception without a Java throws declaration.
                                callback.onResult(new ApiResult.Failure<>("GOOGLE_SIGN_IN_FAILED", null));
                                return;
                            }
                            repo.signInWithGoogle(token.getIdToken(), result -> {
                                if (result instanceof ApiResult.Failure<?> error
                                        && "ERROR_INVALID_CREDENTIAL".equals(error.code())) {
                                    callback.onResult(new ApiResult.Failure<>("GOOGLE_SIGN_IN_FAILED", null));
                                } else callback.onResult(result);
                            });
                            return;
                        }
                        callback.onResult(new ApiResult.Failure<>("GOOGLE_SIGN_IN_FAILED", null));
                    }

                    @Override public void onError(GetCredentialException error) {
                        if (cancelGooglePicker != cancel) return;
                        cancelGooglePicker = null;
                        if (error instanceof GetCredentialCancellationException) {
                            callback.onResult(new ApiResult.Success<>(null));
                        } else callback.onResult(new ApiResult.Failure<>("GOOGLE_SIGN_IN_FAILED", null));
                    }
                });
    }

    private void signOut(FirebaseAccounts repo) {
        Context context = requireContext().getApplicationContext();
        repo.signOut(result -> {
            if (!(result instanceof ApiResult.Success<?>) || BuildConfig.USE_FIREBASE_EMULATORS) return;
            CredentialManager.create(context).clearCredentialStateAsync(new ClearCredentialStateRequest(),
                    null, ContextCompat.getMainExecutor(context),
                    new CredentialManagerCallback<Void, ClearCredentialException>() {
                        @Override public void onResult(Void ignored) {}
                        @Override public void onError(ClearCredentialException ignored) {}
                    });
        });
    }

    private void confirmSignOut(FirebaseAccounts repo) {
        new MaterialAlertDialogBuilder(requireContext()).setMessage(R.string.account_confirm_sign_out)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.account_sign_out, (d, which) -> signOut(repo)).show();
    }
    private void language() {
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.account_language)
                .setItems(new CharSequence[]{"English", "Tiếng Việt"}, (d, index) ->
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(index == 0 ? "en" : "vi"))).show();
    }
    private void theme() {
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.account_theme)
                .setItems(new CharSequence[]{getString(R.string.account_theme_system), getString(R.string.account_theme_light),
                        getString(R.string.account_theme_dark)}, (d, index) -> {
                    int mode = new int[]{AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, AppCompatDelegate.MODE_NIGHT_NO,
                            AppCompatDelegate.MODE_NIGHT_YES}[index];
                    requireContext().getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putInt("theme", mode).apply();
                    AppCompatDelegate.setDefaultNightMode(mode);
                }).show();
    }
    private boolean profileValid() {
        return validate(binding.fieldName, !text(binding.fieldName).trim().isEmpty(), R.string.account_invalid_name)
                & validate(binding.fieldPhone, Validators.normalizePhone(text(binding.fieldPhone)) != null, R.string.account_invalid_phone);
    }
    private boolean validate(TextInputLayout field, boolean valid, int message) {
        field.setError(valid ? null : getString(message));
        return valid;
    }
    private static String text(TextInputLayout field) { return field.getEditText().getText().toString(); }
    private static void show(View view, boolean visible) { view.setVisibility(visible ? View.VISIBLE : View.GONE); }
    private static void action(android.widget.Button button, int title, Runnable action) {
        button.setText(title);
        button.setOnClickListener(v -> action.run());
    }
    private void status(int text) {
        show(binding.accountStatus, text != 0);
        if (text != 0) binding.accountStatus.setText(text);
    }
    @Override public void onDestroyView() {
        if (cancelGooglePicker != null) {
            Runnable cancel = cancelGooglePicker;
            cancelGooglePicker = null;
            cancel.run();
        }
        binding = null;
        super.onDestroyView();
    }
}
