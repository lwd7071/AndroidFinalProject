package vn.edu.lwd7071.androidfinalproject.core;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import vn.edu.lwd7071.androidfinalproject.R;

/**
 * Helper class for managing Android runtime permissions using the modern Activity Result API.
 * <p>
 * Implements the standard flow:
 * Check -> Rationale (if applicable) -> Launch system dialog -> Open Settings (if permanently denied).
 * </p>
 * <p>
 * Must be instantiated during {@code onCreate} or {@code onAttach} in an {@link Activity} or {@link Fragment}.
 * </p>
 */
public final class PermissionRequester {

    /**
     * Callback for permission request outcomes.
     */
    public interface Callback {
        /**
         * Called when all requested permissions (or an acceptable subset) have been granted.
         */
        void onGranted();

        /**
         * Called when one or more permissions are denied, but can still be re-requested.
         *
         * @param deniedPermissions List of denied permission names.
         */
        default void onDenied(@NonNull List<String> deniedPermissions) {}

        /**
         * Called when one or more permissions are permanently denied ("Don't ask again").
         *
         * @param permanentlyDeniedPermissions List of permanently denied permission names.
         */
        default void onPermanentlyDenied(@NonNull List<String> permanentlyDeniedPermissions) {}
    }

    private final ActivityResultLauncher<String[]> launcher;
    private final ActivityProvider activityProvider;

    @Nullable
    private Callback pendingCallback;
    @Nullable
    private String[] pendingPermissions;

    private interface ActivityProvider {
        @Nullable
        Activity getActivity();
    }

    /**
     * Creates a {@link PermissionRequester} bound to a {@link ComponentActivity}.
     *
     * @param activity The host Activity. Must be called during initialization or {@code onCreate}.
     */
    public PermissionRequester(@NonNull ComponentActivity activity) {
        this.activityProvider = () -> activity;
        this.launcher = activity.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                this::handleResult
        );
    }

    /**
     * Creates a {@link PermissionRequester} bound to a {@link Fragment}.
     *
     * @param fragment The host Fragment. Must be called during initialization or {@code onAttach}/{@code onCreate}.
     */
    public PermissionRequester(@NonNull Fragment fragment) {
        this.activityProvider = fragment::getActivity;
        this.launcher = fragment.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                this::handleResult
        );
    }

    // =========================================================================
    // Static Permission Checking Helpers
    // =========================================================================

    /**
     * Checks if a single permission is granted.
     */
    public static boolean hasPermission(@NonNull Context context, @NonNull String permission) {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Checks if all specified permissions are granted.
     */
    public static boolean hasPermissions(@NonNull Context context, @NonNull String... permissions) {
        for (String permission : permissions) {
            if (!hasPermission(context, permission)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks if at least one of the specified permissions is granted (e.g. COARSE or FINE location).
     */
    public static boolean hasAnyPermission(@NonNull Context context, @NonNull String... permissions) {
        for (String permission : permissions) {
            if (hasPermission(context, permission)) {
                return true;
            }
        }
        return false;
    }

    // =========================================================================
    // Request Methods
    // =========================================================================

    /**
     * Requests a single permission.
     */
    public void request(@NonNull String permission, @NonNull Callback callback) {
        request(new String[]{permission}, null, callback);
    }

    /**
     * Requests multiple permissions.
     */
    public void request(@NonNull String[] permissions, @NonNull Callback callback) {
        request(permissions, null, callback);
    }

    /**
     * Requests permissions, optionally displaying a rationale message dialog first if needed.
     *
     * @param permissions Array of permissions to request.
     * @param rationaleMessage Optional message explaining why permissions are required.
     * @param callback Result callback.
     */
    public void request(
            @NonNull String[] permissions,
            @Nullable String rationaleMessage,
            @NonNull Callback callback
    ) {
        Activity activity = activityProvider.getActivity();
        if (activity == null) {
            callback.onDenied(Collections.unmodifiableList(Arrays.asList(permissions.clone())));
            return;
        }

        // 1. Check if all permissions are already granted
        if (hasPermissions(activity, permissions)) {
            callback.onGranted();
            return;
        }

        this.pendingCallback = callback;
        String[] requestedPermissions = permissions.clone();
        this.pendingPermissions = requestedPermissions;

        // 2. Check if rationale is needed for any permission
        boolean shouldShowRationale = false;
        for (String perm : permissions) {
            if (ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)) {
                shouldShowRationale = true;
                break;
            }
        }

        if (shouldShowRationale && rationaleMessage != null && !rationaleMessage.isEmpty()) {
            showRationaleDialog(activity, rationaleMessage, () -> launcher.launch(requestedPermissions), () -> {
                this.pendingCallback = null;
                this.pendingPermissions = null;
                List<String> denied = new ArrayList<>();
                for (String permission : requestedPermissions) {
                    if (!hasPermission(activity, permission)) {
                        denied.add(permission);
                    }
                }
                if (denied.isEmpty()) {
                    callback.onGranted();
                } else {
                    callback.onDenied(Collections.unmodifiableList(denied));
                }
            });
        } else {
            launcher.launch(requestedPermissions);
        }
    }

    /**
     * Shows a rationale dialog with an explanation before requesting permissions.
     */
    private void showRationaleDialog(
            @NonNull Context context,
            @NonNull String message,
            @NonNull Runnable onContinue,
            @NonNull Runnable onCancel
    ) {
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.permission_dialog_title)
                .setMessage(message)
                .setPositiveButton(R.string.permission_action_continue, (d, w) -> onContinue.run())
                .setNegativeButton(R.string.permission_action_cancel, (d, w) -> onCancel.run())
                .setCancelable(false)
                .show();
    }

    /**
     * Displays a dialog advising the user to grant permissions in App Settings, with a direct button.
     *
     * @param context Host context.
     * @param message Description of why the feature cannot proceed without permissions.
     */
    public static void showSettingsDialog(@NonNull Context context, @NonNull String message) {
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.permission_settings_title)
                .setMessage(message)
                .setPositiveButton(R.string.permission_action_settings, (dialog, which) -> openAppSettings(context))
                .setNegativeButton(R.string.permission_action_cancel, null)
                .show();
    }

    /**
     * Navigates directly to the Application Details Settings page for this app.
     *
     * @param context Host context.
     */
    public static void openAppSettings(@NonNull Context context) {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        Uri uri = Uri.fromParts("package", context.getPackageName(), null);
        intent.setData(uri);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    // =========================================================================
    // Internal Result Handling
    // =========================================================================

    private void handleResult(@NonNull Map<String, Boolean> results) {
        Callback callback = pendingCallback;
        String[] permissions = pendingPermissions;

        this.pendingCallback = null;
        this.pendingPermissions = null;

        if (callback == null) {
            return;
        }

        List<String> denied = new ArrayList<>();
        for (Map.Entry<String, Boolean> entry : results.entrySet()) {
            if (!Boolean.TRUE.equals(entry.getValue())) {
                denied.add(entry.getKey());
            }
        }

        if (denied.isEmpty()) {
            callback.onGranted();
            return;
        }

        Activity activity = activityProvider.getActivity();
        List<String> permanentlyDenied = new ArrayList<>();
        List<String> normalDenied = new ArrayList<>();

        if (activity != null) {
            for (String perm : denied) {
                // If shouldShowRequestPermissionRationale returns false after denial,
                // the user selected "Don't ask again" / permanently denied.
                if (!ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)) {
                    permanentlyDenied.add(perm);
                } else {
                    normalDenied.add(perm);
                }
            }
        } else {
            normalDenied.addAll(denied);
        }

        if (!permanentlyDenied.isEmpty()) {
            callback.onPermanentlyDenied(Collections.unmodifiableList(permanentlyDenied));
        } else {
            callback.onDenied(Collections.unmodifiableList(normalDenied));
        }
    }
}
