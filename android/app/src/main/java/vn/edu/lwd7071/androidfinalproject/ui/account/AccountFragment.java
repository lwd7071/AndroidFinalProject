package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;

import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.material.color.MaterialColors;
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
    private Snackbar avatarConfirmation;

    private final androidx.activity.result.ActivityResultLauncher<androidx.activity.result.PickVisualMediaRequest> avatarPicker =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(), this::previewAvatar);

    void previewAvatar(android.net.Uri uri) {
        if (uri == null || binding == null || vm.state().getValue().busy()) return;
        if (avatarConfirmation != null) avatarConfirmation.dismiss();
        var preview = new android.widget.ImageView(requireContext());
        preview.setMinimumHeight((int) (200 * getResources().getDisplayMetrics().density));
        preview.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        com.bumptech.glide.Glide.with(this).load(uri).fitCenter().into(preview);
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.account_change_avatar)
                .setMessage(R.string.account_avatar_visibility).setView(preview)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.account_save, (dialog, which) -> {
                    var app = (ChatApplication) requireActivity().getApplication();
                    var media = new vn.edu.lwd7071.androidfinalproject.data.repository.AvatarMediaRepository(
                            app, app.container().auth(), app.container().executors());
                    vm.<Void>perform(cb -> media.upload(uri, result -> {
                        cb.onResult(result);
                        if (binding != null && result instanceof ApiResult.Success<?>) {
                            avatarConfirmation = Snackbar.make(binding.getRoot(), R.string.account_done, Snackbar.LENGTH_SHORT);
                            avatarConfirmation.show();
                        }
                    }), false, false);
                }).show();
    }

    public AccountFragment() { super(R.layout.fragment_account); }

    @Override public void onViewCreated(View view, Bundle saved) {
        binding = FragmentAccountBinding.bind(view);
        NavController nav = NavHostFragment.findNavController(this);
        screen = nav.getCurrentDestination().getId();
        vm = new ViewModelProvider(this).get(AccountViewModel.class);
        if (screen == R.id.loginFragment || screen == R.id.registerFragment || screen == R.id.resetPasswordFragment) {
            applyAuthAppearance(screen == R.id.registerFragment);
        } else if (screen == R.id.editProfileFragment || screen == R.id.completeProfileFragment) {
            applyProfileAppearance(screen == R.id.completeProfileFragment);
        } else if (screen == R.id.addContactFragment) {
            applyAddContactAppearance();
        }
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
            action(binding.accountSecondary, R.string.account_sign_out,
                    () -> AccountUiActions.signOut(requireContext(), repo));
        } else if (screen == R.id.resetPasswordFragment) {
            show(binding.fieldEmail, true);
            if (saved == null) binding.inputEmail.setText(AccountFragmentArgs.fromBundle(requireArguments()).getEmail());
            binding.inputEmail.setImeOptions(EditorInfo.IME_ACTION_DONE);
            binding.inputEmail.setOnEditorActionListener((v, id, event) -> {
                if (id != EditorInfo.IME_ACTION_DONE) return false;
                if (binding.accountPrimary.isEnabled()) binding.accountPrimary.performClick();
                return true;
            });
            action(binding.accountPrimary, R.string.account_send_reset_link, () -> {
                String email = text(binding.fieldEmail);
                if (validate(binding.fieldEmail, Validators.isValidEmail(email), R.string.account_invalid_email)) {
                    vm.<Void>perform(cb -> repo.requestPasswordReset(email, cb), false, false,
                            R.string.account_reset_requested);
                }
            });
            action(binding.accountSecondary, R.string.login_title, nav::popBackStack);
        } else if (screen == R.id.loginFragment || screen == R.id.registerFragment) {
            boolean register = screen == R.id.registerFragment;
            show(binding.fieldEmail, true);
            show(binding.fieldPassword, true);
            show(binding.fieldName, register);
            show(binding.fieldPhone, register);
            boolean usernameEnabled = !register && repo.supportsUsernameSignIn();
            if (usernameEnabled) {
                binding.fieldEmail.setHint(R.string.account_email_or_username);
                binding.inputEmail.setAutofillHints(View.AUTOFILL_HINT_USERNAME);
            }
            action(binding.accountPrimary, register ? R.string.account_create : R.string.login_title, () -> {
                String email = text(binding.fieldEmail), password = text(binding.fieldPassword);
                boolean isEmail = Validators.isValidEmail(email);
                if (!validate(binding.fieldEmail, isEmail || usernameEnabled && Validators.isValidUsername(email),
                        usernameEnabled ? R.string.account_invalid_login_identifier : R.string.account_invalid_email)
                        | !validate(binding.fieldPassword, register ? Validators.isValidPassword(password) : !password.isEmpty(),
                        register ? R.string.account_short_password : R.string.account_required)) return;
                if (register) {
                    if (!profileValid()) return;
                    vm.<User>perform(cb -> repo.register(email, password, text(binding.fieldName), text(binding.fieldPhone), cb), false, false);
                } else if (isEmail) {
                    vm.<User>perform(cb -> repo.signIn(email, password, cb), false, false);
                } else {
                    vm.<User>perform(cb -> repo.signInWithUsername(email, password, cb), false, false);
                }
            });
            if (register) {
                action(binding.accountSecondary, R.string.auth_switch_to_login, () -> {
                    if (!nav.popBackStack()) nav.navigate(R.id.loginFragment);
                });
            } else {
                action(binding.accountSecondary, R.string.auth_switch_to_register,
                        () -> nav.navigate(R.id.registerFragment));
                show(binding.accountForgotPassword, true);
                action(binding.accountForgotPassword, R.string.account_forgot_password, () -> {
                    String email = text(binding.fieldEmail).trim();
                    var args = new AccountFragmentArgs.Builder(Validators.isValidEmail(email) ? email : "").build();
                    nav.navigate(R.id.resetPasswordFragment, args.toBundle());
                });
            }
            boolean showGoogle = !register && !BuildConfig.USE_FIREBASE_EMULATORS;
            show(binding.authDivider, showGoogle);
            show(binding.accountGoogle, showGoogle);
            if (showGoogle) {
                binding.accountGoogle.setOnClickListener(v ->
                        vm.<User>perform(cb -> requestGoogleSignIn(repo, cb), false, false));
            }
            binding.inputPassword.setOnEditorActionListener((v, id, event) -> {
                if (id != EditorInfo.IME_ACTION_DONE) return false;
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
                action(binding.accountSecondary, R.string.account_sign_out,
                        () -> AccountUiActions.confirmSignOut(this, repo));
            } else {
                show(binding.accountSecondary, !BuildConfig.USE_FIREBASE_EMULATORS || BuildConfig.PHASE2_LOCAL_API);
                action(binding.accountSecondary, R.string.account_change_avatar, () -> avatarPicker.launch(
                        new androidx.activity.result.PickVisualMediaRequest.Builder().setMediaType(
                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build()));
                show(binding.accountAvatar, true);
                show(binding.accountInfo, true);
                binding.accountInfo.setText(repo.currentEmail());
                seeded = false;
                repo.observeSelf().observe(getViewLifecycleOwner(), user -> {
                    if (user != null) vn.edu.lwd7071.androidfinalproject.ui.AvatarImage.bind(binding.accountAvatar, user.avatarUrl());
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
        }
        if (screen != R.id.sessionFragment) vm.state().observe(getViewLifecycleOwner(), state -> render(repo, nav, state));
    }

    private void applyAuthAppearance(boolean register) {
        var context = requireContext();
        var resources = getResources();
        // Dùng chung nền @color/convo_canvas để liền mạch với Toolbar.
        binding.getRoot().setBackgroundColor(ContextCompat.getColor(context, R.color.convo_canvas));
        show(binding.loginBrand, true);
        show(binding.authSubtitle, true);
        binding.authSubtitle.setText(screen == R.id.resetPasswordFragment ? R.string.account_reset_description
                : register ? R.string.auth_register_subtitle : R.string.auth_login_subtitle);

        var outline = AppCompatResources.getColorStateList(context, R.color.convo_login_outline);
        var hint = AppCompatResources.getColorStateList(context, R.color.convo_login_hint);
        var secondary = ContextCompat.getColorStateList(context, R.color.convo_secondary);
        int radius = resources.getDimensionPixelSize(R.dimen.login_input_radius);
        int textColor = ContextCompat.getColor(context, R.color.convo_text);
        int mutedColor = ContextCompat.getColor(context, R.color.convo_muted);

        for (TextInputLayout field : new TextInputLayout[]{
                binding.fieldName, binding.fieldEmail, binding.fieldPhone, binding.fieldPassword}) {
            field.setBoxBackgroundColor(mutedColor);
            field.setBoxStrokeColorStateList(outline);
            field.setBoxStrokeWidthResource(R.dimen.login_input_outline);
            field.setBoxStrokeWidthFocusedResource(R.dimen.login_input_outline_focused);
            field.setBoxCornerRadii(radius, radius, radius, radius);
            field.setDefaultHintTextColor(hint);
            field.setHintTextColor(hint);
            field.setHelperTextColor(secondary);
            if (field.getEditText() != null) field.getEditText().setTextColor(textColor);
        }
        binding.fieldPassword.setEndIconTintList(secondary);

        // Nối luồng Next/Done và gắn autofill chuẩn WCAG 2.2 AA.
        binding.inputName.setAutofillHints(View.AUTOFILL_HINT_NAME);
        binding.inputName.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        binding.inputName.setNextFocusForwardId(R.id.input_email);

        binding.inputEmail.setAutofillHints(View.AUTOFILL_HINT_EMAIL_ADDRESS);
        binding.inputEmail.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        binding.inputEmail.setNextFocusForwardId(register ? R.id.input_phone : R.id.input_password);

        binding.inputPhone.setAutofillHints(View.AUTOFILL_HINT_PHONE);
        binding.inputPhone.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        binding.inputPhone.setNextFocusForwardId(R.id.input_password);

        binding.inputPassword.setAutofillHints(register ? "newPassword" : View.AUTOFILL_HINT_PASSWORD);
        binding.inputPassword.setImeOptions(EditorInfo.IME_ACTION_DONE);

        int primaryHeight = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 52, resources.getDisplayMetrics()));
        binding.accountPrimary.setCornerRadius(radius);
        binding.accountPrimary.setMinHeight(primaryHeight);
        binding.accountPrimary.setBackgroundTintList(
                AppCompatResources.getColorStateList(context, R.color.convo_login_button_background));
        binding.accountPrimary.setTextColor(
                AppCompatResources.getColorStateList(context, R.color.convo_login_button_text));

        int googleHeight = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 50, resources.getDisplayMetrics()));
        binding.accountGoogle.setCornerRadius(radius);
        binding.accountGoogle.setMinHeight(googleHeight);
        binding.accountGoogle.setBackgroundTintList(
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.convo_card)));
        binding.accountGoogle.setStrokeColor(
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.floating_nav_outline)));
        binding.accountGoogle.setStrokeWidth(resources.getDimensionPixelSize(R.dimen.login_input_outline));
        binding.accountGoogle.setTextColor(textColor);

        binding.accountSecondary.setStrokeWidth(0);
        binding.accountSecondary.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        binding.accountSecondary.setTextColor(ContextCompat.getColor(context, R.color.convo_accent));

        int gap4 = resources.getDimensionPixelSize(R.dimen.spacing_4);
        int gap12 = resources.getDimensionPixelSize(R.dimen.spacing_12);
        int gap20 = resources.getDimensionPixelSize(R.dimen.spacing_20);
        setTopMargin(binding.fieldName, 0);
        setTopMargin(binding.fieldEmail, register ? gap12 : 0);
        setTopMargin(binding.fieldPhone, gap12);
        setTopMargin(binding.fieldPassword, gap12);
        setTopMargin(binding.accountStatus, gap4);
        setTopMargin(binding.accountPrimary, gap20);
        setTopMargin(binding.accountSecondary, gap12);
    }

    // Thiết kế lại màn Edit Profile / Complete Profile theo Convo Design System & UI/UX Pro Max.
    private void applyProfileAppearance(boolean complete) {
        var context = requireContext();
        var resources = getResources();
        var dm = resources.getDisplayMetrics();

        // Nền canvas liền mạch với Toolbar ở cả Light và Dark mode.
        binding.getRoot().setBackgroundColor(ContextCompat.getColor(context, R.color.convo_canvas));

        // Header căn giữa gồm avatar 72dp (đồng bộ ProfileFragment) và email badge.
        binding.profileHeader.setGravity(Gravity.CENTER_HORIZONTAL);
        binding.profileHeader.setPadding(0, dp(8), 0, dp(4));

        int avatarSize = resources.getDimensionPixelSize(R.dimen.compact_profile_avatar);
        var avatarParams = binding.accountAvatar.getLayoutParams();
        avatarParams.width = avatarSize;
        avatarParams.height = avatarSize;
        binding.accountAvatar.setLayoutParams(avatarParams);
        binding.accountAvatar.setBackgroundResource(R.drawable.avatar_default);
        binding.accountAvatar.setImageResource(R.drawable.ic_profile);
        int avatarPad = dp(20);
        binding.accountAvatar.setPadding(avatarPad, avatarPad, avatarPad, avatarPad);
        int onPrimaryContainer = MaterialColors.getColor(
                binding.accountAvatar, com.google.android.material.R.attr.colorOnPrimaryContainer);
        ImageViewCompat.setImageTintList(binding.accountAvatar, ColorStateList.valueOf(onPrimaryContainer));

        // Email hiển thị dạng pill gọn gàng, vẫn giữ nguyên text email cho accessibility & smoke tests.
        var infoParams = (ViewGroup.MarginLayoutParams) binding.accountInfo.getLayoutParams();
        infoParams.width = ViewGroup.LayoutParams.WRAP_CONTENT;
        infoParams.topMargin = complete ? 0 : dp(12);
        binding.accountInfo.setLayoutParams(infoParams);
        binding.accountInfo.setGravity(Gravity.CENTER);
        binding.accountInfo.setBackgroundResource(R.drawable.bg_profile_email_pill);
        binding.accountInfo.setPadding(dp(14), dp(6), dp(14), dp(6));
        binding.accountInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        binding.accountInfo.setTextColor(ContextCompat.getColor(context, R.color.convo_secondary));

        // Nhóm các trường thông tin vào card bề mặt nổi (@drawable/bg_convo_settings).
        show(binding.profileSectionLabel, true);
        binding.profileFormCard.setBackgroundResource(R.drawable.bg_convo_settings);
        int cardPad = resources.getDimensionPixelSize(R.dimen.spacing_16);
        binding.profileFormCard.setPadding(cardPad, cardPad, cardPad, cardPad);
        setTopMargin(binding.profileFormCard, resources.getDimensionPixelSize(R.dimen.spacing_8));

        var outline = AppCompatResources.getColorStateList(context, R.color.convo_login_outline);
        var hint = AppCompatResources.getColorStateList(context, R.color.convo_login_hint);
        var secondary = ContextCompat.getColorStateList(context, R.color.convo_secondary);
        int radius = resources.getDimensionPixelSize(R.dimen.login_input_radius);
        int textColor = ContextCompat.getColor(context, R.color.convo_text);
        int mutedColor = ContextCompat.getColor(context, R.color.convo_muted);

        for (TextInputLayout field : new TextInputLayout[]{binding.fieldName, binding.fieldPhone}) {
            field.setBoxBackgroundColor(mutedColor);
            field.setBoxStrokeColorStateList(outline);
            field.setBoxStrokeWidthResource(R.dimen.login_input_outline);
            field.setBoxStrokeWidthFocusedResource(R.dimen.login_input_outline_focused);
            field.setBoxCornerRadii(radius, radius, radius, radius);
            field.setDefaultHintTextColor(hint);
            field.setHintTextColor(hint);
            field.setHelperTextColor(secondary);
            if (field.getEditText() != null) field.getEditText().setTextColor(textColor);
        }
        setTopMargin(binding.fieldName, 0);
        setTopMargin(binding.fieldPhone, resources.getDimensionPixelSize(R.dimen.spacing_16));

        // Gắn autofill, luồng Next -> Done trên bàn phím và inline validation khi blur.
        binding.inputName.setAutofillHints(View.AUTOFILL_HINT_NAME);
        binding.inputName.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        binding.inputName.setNextFocusForwardId(R.id.input_phone);
        binding.inputName.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus && binding != null && binding.inputName.length() > 0) {
                validate(binding.fieldName, !text(binding.fieldName).trim().isEmpty(), R.string.account_invalid_name);
            }
        });

        binding.inputPhone.setAutofillHints(View.AUTOFILL_HINT_PHONE);
        binding.inputPhone.setImeOptions(EditorInfo.IME_ACTION_DONE);
        binding.inputPhone.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus && binding != null && !text(binding.fieldPhone).trim().isEmpty()) {
                validate(binding.fieldPhone, Validators.normalizePhone(text(binding.fieldPhone)) != null,
                        R.string.account_invalid_phone);
            }
        });
        binding.inputPhone.setOnEditorActionListener((v, id, event) -> {
            if (id != EditorInfo.IME_ACTION_DONE) return false;
            if (binding.accountPrimary.isEnabled()) binding.accountPrimary.performClick();
            return true;
        });

        // Nút Save / Continue chuẩn touch target 52dp, bo góc 14dp đồng bộ Convo.
        int primaryHeight = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 52, dm));
        binding.accountPrimary.setCornerRadius(radius);
        binding.accountPrimary.setMinHeight(primaryHeight);
        binding.accountPrimary.setBackgroundTintList(
                AppCompatResources.getColorStateList(context, R.color.convo_login_button_background));
        binding.accountPrimary.setTextColor(
                AppCompatResources.getColorStateList(context, R.color.convo_login_button_text));

        setTopMargin(binding.accountStatus, resources.getDimensionPixelSize(R.dimen.spacing_8));
        setTopMargin(binding.accountPrimary, resources.getDimensionPixelSize(R.dimen.spacing_20));

        if (complete) {
            binding.accountSecondary.setStrokeWidth(0);
            binding.accountSecondary.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
            int errorColor = MaterialColors.getColor(
                    binding.accountSecondary, androidx.appcompat.R.attr.colorError);
            binding.accountSecondary.setTextColor(errorColor);
            setTopMargin(binding.accountSecondary, resources.getDimensionPixelSize(R.dimen.spacing_8));
        }
    }

    // Thiết kế lại các trạng thái màn Thêm liên hệ theo Convo Design System & UI/UX Pro Max.
    private void applyAddContactAppearance() {
        var context = requireContext();
        var resources = getResources();
        var dm = resources.getDisplayMetrics();

        // Nền canvas liền mạch với Toolbar ở cả Light và Dark mode.
        binding.getRoot().setBackgroundColor(ContextCompat.getColor(context, R.color.convo_canvas));
        show(binding.addContactHeader, true);
        show(binding.addContactModeDivider, true);

        // Card tìm kiếm bề mặt nổi đồng bộ Convo.
        binding.profileFormCard.setBackgroundResource(R.drawable.bg_convo_settings);
        int cardPad = resources.getDimensionPixelSize(R.dimen.spacing_16);
        binding.profileFormCard.setPadding(cardPad, dp(12), cardPad, cardPad);
        setTopMargin(binding.profileFormCard, 0);

        var outline = AppCompatResources.getColorStateList(context, R.color.convo_login_outline);
        var hint = AppCompatResources.getColorStateList(context, R.color.convo_login_hint);
        var secondary = ContextCompat.getColorStateList(context, R.color.convo_secondary);
        var accent = ContextCompat.getColor(context, R.color.convo_accent);
        int radius = resources.getDimensionPixelSize(R.dimen.login_input_radius);
        int textColor = ContextCompat.getColor(context, R.color.convo_text);
        int mutedColor = ContextCompat.getColor(context, R.color.convo_muted);

        for (TextInputLayout field : new TextInputLayout[]{binding.fieldName, binding.fieldPhone}) {
            field.setBoxBackgroundColor(mutedColor);
            field.setBoxStrokeColorStateList(outline);
            field.setBoxStrokeWidthResource(R.dimen.login_input_outline);
            field.setBoxStrokeWidthFocusedResource(R.dimen.login_input_outline_focused);
            field.setBoxCornerRadii(radius, radius, radius, radius);
            field.setDefaultHintTextColor(hint);
            field.setHintTextColor(hint);
            field.setHelperTextColor(secondary);
            field.setStartIconTintList(secondary);
            field.setEndIconMode(TextInputLayout.END_ICON_CLEAR_TEXT);
            field.setEndIconTintList(secondary);
            if (field.getEditText() != null) field.getEditText().setTextColor(textColor);
        }
        binding.fieldPhone.setStartIconDrawable(R.drawable.ic_call_phone);
        binding.fieldName.setStartIconDrawable(R.drawable.ic_convo_search);
        binding.fieldName.setHelperText(getString(R.string.add_contact_name_helper));
        setTopMargin(binding.fieldName, 0);
        setTopMargin(binding.fieldPhone, 0);

        // Nối phím Search trên bàn phím ảo và inline validation khi blur số điện thoại.
        binding.inputPhone.setAutofillHints(View.AUTOFILL_HINT_PHONE);
        binding.inputPhone.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        binding.inputPhone.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus && binding != null && !binding.searchByName.isChecked()
                    && !text(binding.fieldPhone).trim().isEmpty()) {
                validate(binding.fieldPhone, Validators.normalizePhone(text(binding.fieldPhone)) != null,
                        R.string.account_invalid_phone);
            }
        });
        binding.inputName.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        android.widget.TextView.OnEditorActionListener searchSubmit = (v, id, event) -> {
            if (id != EditorInfo.IME_ACTION_SEARCH && id != EditorInfo.IME_ACTION_DONE) return false;
            if (binding.accountPrimary.isEnabled()) binding.accountPrimary.performClick();
            return true;
        };
        binding.inputPhone.setOnEditorActionListener(searchSubmit);
        binding.inputName.setOnEditorActionListener(searchSubmit);

        // Nút Tìm chuẩn touch target 52dp, bo góc 14dp, kèm icon tìm kiếm.
        int primaryHeight = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 52, dm));
        var primaryBg = AppCompatResources.getColorStateList(context, R.color.convo_login_button_background);
        var primaryText = AppCompatResources.getColorStateList(context, R.color.convo_login_button_text);
        binding.accountPrimary.setCornerRadius(radius);
        binding.accountPrimary.setMinHeight(primaryHeight);
        binding.accountPrimary.setBackgroundTintList(primaryBg);
        binding.accountPrimary.setTextColor(primaryText);
        binding.accountPrimary.setIconResource(R.drawable.ic_convo_search);
        binding.accountPrimary.setIconSize(dp(18));
        binding.accountPrimary.setIconPadding(dp(8));
        binding.accountPrimary.setIconGravity(com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START);
        binding.accountPrimary.setIconTint(primaryText);
        setTopMargin(binding.accountPrimary, resources.getDimensionPixelSize(R.dimen.spacing_16));

        setTopMargin(binding.accountStatus, resources.getDimensionPixelSize(R.dimen.spacing_12));
        binding.accountStatus.setPadding(dp(4), 0, dp(4), 0);

        // Nút chọn danh sách kết quả khi tìm theo tên.
        int secondaryHeight = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 50, dm));
        binding.accountResults.setCornerRadius(radius);
        binding.accountResults.setMinHeight(secondaryHeight);
        binding.accountResults.setBackgroundTintList(
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.convo_card)));
        binding.accountResults.setStrokeColor(ColorStateList.valueOf(accent));
        binding.accountResults.setStrokeWidth(resources.getDimensionPixelSize(R.dimen.login_input_outline));
        binding.accountResults.setTextColor(accent);
        binding.accountResults.setIconResource(R.drawable.ic_contacts);
        binding.accountResults.setIconSize(dp(18));
        binding.accountResults.setIconPadding(dp(8));
        binding.accountResults.setIconGravity(com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START);
        binding.accountResults.setIconTint(ColorStateList.valueOf(accent));
        setTopMargin(binding.accountResults, resources.getDimensionPixelSize(R.dimen.spacing_12));

        // Gom avatar, thông tin người dùng và nút Thêm liên hệ vào thẻ kết quả thống nhất.
        reparent(binding.profileHeader, binding.addContactResultCard);
        binding.profileHeader.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        binding.profileHeader.setGravity(Gravity.CENTER_VERTICAL);
        binding.profileHeader.setPadding(0, 0, 0, 0);

        int avatarSize = dp(56);
        var avatarParams = binding.accountAvatar.getLayoutParams();
        avatarParams.width = avatarSize;
        avatarParams.height = avatarSize;
        binding.accountAvatar.setLayoutParams(avatarParams);

        var infoParams = new android.widget.LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        infoParams.setMarginStart(dp(12));
        binding.accountInfo.setLayoutParams(infoParams);
        binding.accountInfo.setPadding(0, 0, 0, 0);
        binding.accountInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        binding.accountInfo.setLineSpacing(0f, 1.3f);
        binding.accountInfo.setTextColor(textColor);

        reparent(binding.accountSecondary, binding.addContactResultCard);
        binding.accountSecondary.setCornerRadius(radius);
        binding.accountSecondary.setMinHeight(secondaryHeight);
        binding.accountSecondary.setStrokeWidth(0);
        binding.accountSecondary.setBackgroundTintList(primaryBg);
        binding.accountSecondary.setTextColor(primaryText);
        binding.accountSecondary.setIconResource(R.drawable.ic_convo_add_contact);
        binding.accountSecondary.setIconSize(dp(18));
        binding.accountSecondary.setIconPadding(dp(8));
        binding.accountSecondary.setIconGravity(com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START);
        binding.accountSecondary.setIconTint(primaryText);
        setTopMargin(binding.accountSecondary, resources.getDimensionPixelSize(R.dimen.spacing_16));
    }

    private static void reparent(View child, ViewGroup target) {
        if (child.getParent() instanceof ViewGroup parent) {
            if (parent == target) return;
            parent.removeView(child);
        }
        target.addView(child);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private static void setTopMargin(View view, int topMargin) {
        var params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        params.topMargin = topMargin;
        view.setLayoutParams(params);
    }

    private void render(FirebaseAccounts repo, NavController nav, AccountViewModel.State state) {
        show(binding.accountProgress, state.busy());
        updatePrimary(state.busy());
        binding.accountSecondary.setEnabled(!state.busy());
        binding.accountForgotPassword.setEnabled(!state.busy());
        binding.accountGoogle.setEnabled(!state.busy());
        binding.searchByName.setEnabled(!state.busy());
        binding.accountResults.setEnabled(!state.busy());
        for (TextInputLayout input : new TextInputLayout[]{binding.fieldName, binding.fieldEmail,
                binding.fieldPhone, binding.fieldPassword, binding.fieldNewPassword}) input.setEnabled(!state.busy());
        status(state.notice());
        binding.accountStatus.setTextColor(state.notice() != 0
                ? ContextCompat.getColor(requireContext(), R.color.convo_secondary)
                : MaterialColors.getColor(binding.accountStatus, androidx.appcompat.R.attr.colorError));
        if (state.error() != null) showError(state.error());
        if (screen == R.id.addContactFragment) {
            User match = state.match();
            boolean byName = binding.searchByName.isChecked();
            boolean visible = match != null && (byName || match.phone().equals(Validators.normalizePhone(text(binding.fieldPhone))));
            boolean hasResults = byName && !state.results().isEmpty();
            show(binding.accountResults, hasResults);
            if (hasResults) {
                binding.accountResults.setText(getString(R.string.account_choose_result_count, state.results().size()));
            }
            binding.accountResults.setOnClickListener(view -> {
                var people = state.results();
                String[] labels = people.stream().map(user -> getString(R.string.account_contact_info,
                        user.displayName(), user.phone())).toArray(String[]::new);
                new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.account_choose_result)
                        .setItems(labels, (dialog, which) -> vm.select(people.get(which)))
                        .setNegativeButton(android.R.string.cancel, null).show();
            });
            show(binding.addContactResultCard, visible);
            show(binding.accountInfo, visible);
            show(binding.accountAvatar, visible);
            show(binding.accountSecondary, visible);
            if (visible) {
                vn.edu.lwd7071.androidfinalproject.ui.AvatarImage.bind(binding.accountAvatar, match.avatarUrl());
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
        if (screen == R.id.loginFragment) binding.inputPassword.setText(vm.takeLoginPassword());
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
                    if (screen == R.id.resetPasswordFragment && vm.state().getValue().notice() != 0) vm.clear();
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
        binding.addContactSubtitle.setText(
                byName ? R.string.add_contact_subtitle_name : R.string.add_contact_subtitle_phone);
        if (byName) binding.fieldPhone.setError(null);
        else binding.fieldName.setError(null);
    }

    private void updatePrimary(boolean busy) {
        boolean required = true;
        if (screen == R.id.loginFragment || screen == R.id.registerFragment) {
            required = present(binding.fieldEmail) && binding.inputPassword.length() > 0;
        }
        if (screen == R.id.resetPasswordFragment) required = present(binding.fieldEmail);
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
            case "INVALID_AVATAR" -> status(R.string.account_invalid_avatar);
            case "AVATAR_NOT_CONFIGURED" -> status(R.string.account_avatar_unavailable);
            case "AVATAR_SIGN_IN" -> status(R.string.account_avatar_sign_in);
            case "INVALID_NAME" -> binding.fieldName.setError(getString(R.string.account_invalid_name));
            case "INVALID_PHONE" -> binding.fieldPhone.setError(getString(R.string.account_invalid_phone));
            case "INVALID_EMAIL", "ERROR_INVALID_EMAIL" ->
                    binding.fieldEmail.setError(getString(R.string.account_invalid_email));
            case "INVALID_PASSWORD", "ERROR_WEAK_PASSWORD" -> binding.fieldPassword.setError(getString(
                    screen == R.id.loginFragment ? R.string.account_required : R.string.account_short_password));
            case "PHONE_ALREADY_EXISTS" -> binding.fieldPhone.setError(getString(R.string.account_phone_taken));
            case "ERROR_EMAIL_ALREADY_IN_USE" -> binding.fieldEmail.setError(getString(R.string.account_email_taken));
            case "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND", "ERROR_INVALID_LOGIN_CREDENTIALS" ->
                    status(screen == R.id.loginFragment && Validators.isValidUsername(text(binding.fieldEmail))
                            ? R.string.account_bad_username_credentials : R.string.account_bad_credentials);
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
            case "GOOGLE_SIGN_IN_NO_CREDENTIAL" -> status(R.string.account_google_no_credential);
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
                        } else if (error instanceof NoCredentialException) {
                            callback.onResult(new ApiResult.Failure<>("GOOGLE_SIGN_IN_NO_CREDENTIAL", null));
                        } else callback.onResult(new ApiResult.Failure<>("GOOGLE_SIGN_IN_FAILED", null));
                    }
                });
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
        if (avatarConfirmation != null) { avatarConfirmation.dismiss(); avatarConfirmation = null; }
        if (screen == R.id.loginFragment && binding != null && requireActivity().isChangingConfigurations()) {
            vm.retainLoginPassword(text(binding.fieldPassword));
        }
        if (cancelGooglePicker != null) {
            Runnable cancel = cancelGooglePicker;
            cancelGooglePicker = null;
            cancel.run();
        }
        binding = null;
        super.onDestroyView();
    }
}
