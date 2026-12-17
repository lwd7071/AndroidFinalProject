package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.appcompat.widget.SwitchCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;

final class ChatAppearanceDialog {
    private static final List<String> PRESETS = java.util.Arrays.asList("DEFAULT", "OCEAN", "PLUM");
    private static final List<String> WALLPAPERS = java.util.Arrays.asList("DEFAULT", "SOLID", "PATTERN", "PHOTO");

    static void show(ChatFragment fragment, ConversationEntity room, boolean admin) {
        show(fragment, fragment.model().repository(), room, admin, fragment::pickWallpaper);
    }

    static void show(
            androidx.fragment.app.Fragment fragment,
            vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository repository,
            ConversationEntity room,
            boolean admin,
            java.util.function.Consumer<java.util.function.Consumer<android.net.Uri>> wallpaperPicker) {
        var context = fragment.requireContext();
        var current = room.appearance();
        int padding = context.getResources().getDimensionPixelSize(R.dimen.spacing_12);
        var box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(padding, padding, padding, padding);
        var theme = new Spinner(context);
        theme.setContentDescription(context.getString(R.string.chat_appearance));
        var wallpaper = new Spinner(context);
        wallpaper.setContentDescription(context.getString(R.string.chat_wallpaper));
        bind(theme, java.util.Arrays.asList(context.getString(R.string.chat_theme_default), context.getString(R.string.chat_theme_ocean),
                context.getString(R.string.chat_theme_plum)), PRESETS.indexOf(current.preset()));
        var wallpaperLabels = new java.util.ArrayList<>(java.util.Arrays.asList(context.getString(R.string.chat_wallpaper_default),
                context.getString(R.string.chat_wallpaper_solid), context.getString(R.string.chat_wallpaper_pattern)));
        boolean photoEnabled = vn.edu.lwd7071.androidfinalproject.BuildConfig.PHOTO_WALLPAPERS;
        if (photoEnabled || current.assetId() != null) wallpaperLabels.add(context.getString(R.string.chat_wallpaper_photo));
        bind(wallpaper, wallpaperLabels, WALLPAPERS.indexOf(current.wallpaper()));
        WallpaperPhoto[] photo = { null };
        String[] photoOperation = { null };
        var preview = new LinearLayout(context);
        preview.setPadding(padding, padding, padding, padding);
        var bubble = new TextView(context);
        bubble.setPadding(padding, padding, padding, padding);
        bubble.setText(R.string.chat_appearance_preview);
        preview.addView(bubble);
        box.addView(theme);
        box.addView(wallpaper);
        box.addView(preview);
        var policy = new SwitchCompat(context);
        if (admin) {
            policy.setText(R.string.chat_appearance_admins);
            policy.setChecked("ADMINS".equals(current.policy()));
            box.addView(policy);
        }
        var error = new TextView(context);
        error.setText(R.string.chat_appearance_apply_failed);
        error.setVisibility(View.GONE);
        box.addView(error);
        var listener = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                var colors = ChatAppearanceColors.from(preview, PRESETS.get(theme.getSelectedItemPosition()));
                String mode = WALLPAPERS.get(wallpaper.getSelectedItemPosition());
                if ("PHOTO".equals(mode) && photo[0] != null) {
                    var image = new android.graphics.drawable.BitmapDrawable(context.getResources(), photo[0].preview());
                    image.setGravity(android.view.Gravity.FILL);
                    image.setAlpha(122);
                    preview.setBackground(image);
                } else preview.setBackground(colors.wallpaper(mode));
                bubble.setBackgroundColor(colors.outgoing());
                bubble.setTextColor(colors.text());
            }

            @Override public void onNothingSelected(AdapterView<?> parent) { }
        };
        theme.setOnItemSelectedListener(listener);
        wallpaper.setOnItemSelectedListener(listener);
        var dialog = new MaterialAlertDialogBuilder(context).setTitle(R.string.chat_appearance).setView(box)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null).create();
        if (photoEnabled) {
            var pick = new com.google.android.material.button.MaterialButton(context);
            pick.setText(R.string.chat_wallpaper_pick);
            box.addView(pick);
            pick.setOnClickListener(v -> wallpaperPicker.accept(uri -> {
                pick.setEnabled(false);
                var container = ((vn.edu.lwd7071.androidfinalproject.ChatApplication)
                        context.getApplicationContext()).container();
                container.executors().networkIO().execute(() -> {
                    WallpaperPhoto loaded;
                    try { loaded = WallpaperPhoto.load(context.getContentResolver(), uri); }
                    catch (java.io.IOException | RuntimeException invalid) { loaded = null; }
                    var result = loaded;
                    container.executors().mainThread().execute(() -> {
                        if (!dialog.isShowing()) return;
                        pick.setEnabled(true);
                        if (result == null) { error.setVisibility(View.VISIBLE); return; }
                        photo[0] = result;
                        photoOperation[0] = UUID.randomUUID().toString();
                        wallpaper.setSelection(3);
                        listener.onItemSelected(wallpaper, null, 3, 3);
                        error.setVisibility(View.GONE);
                    });
                });
            }));
        }
        dialog.setOnShowListener(ignored -> {
            var apply = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
            String[] last = { null, null };
            apply.setOnClickListener(v -> {
                String preset = PRESETS.get(theme.getSelectedItemPosition());
                String mode = WALLPAPERS.get(wallpaper.getSelectedItemPosition());
                String access = admin ? policy.isChecked() ? "ADMINS" : "MEMBERS" : null;
                boolean usesPhoto = "PHOTO".equals(mode);
                if (usesPhoto && photo[0] == null && current.assetId() == null) {
                    error.setVisibility(View.VISIBLE);
                    return;
                }
                String key = preset + mode + access + photoOperation[0];
                if (!Objects.equals(key, last[0])) {
                    last[0] = key;
                    last[1] = UUID.randomUUID().toString();
                }
                apply.setEnabled(false);
                error.setVisibility(View.GONE);
                java.util.function.Consumer<String> commit = assetId -> {
                    if (!dialog.isShowing()) return;
                    repository.changeAppearance(room.id(), preset, mode, access, assetId,
                            current.version(), last[1], result -> {
                                if (result instanceof ApiResult.Success<?>) dialog.dismiss();
                                else {
                                    error.setVisibility(View.VISIBLE);
                                    apply.setEnabled(true);
                                }
                            });
                };
                if (usesPhoto && photo[0] != null) {
                    repository.uploadWallpaper(room.id(), photoOperation[0], photo[0].jpeg(), result -> {
                        if (result instanceof ApiResult.Success<String> success) commit.accept(success.value());
                        else {
                            error.setVisibility(View.VISIBLE);
                            apply.setEnabled(true);
                        }
                    });
                } else commit.accept(usesPhoto ? current.assetId() : null);
            });
        });
        dialog.show();
    }

    private static void bind(Spinner spinner, List<String> entries, int selected) {
        var adapter = new ArrayAdapter<>(spinner.getContext(), android.R.layout.simple_spinner_item, entries);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setMinimumHeight(spinner.getResources().getDimensionPixelSize(R.dimen.touch_target_min));
        spinner.setSelection(Math.max(0, selected));
    }
}
