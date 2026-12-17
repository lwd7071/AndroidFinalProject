package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewOutlineProvider;
import androidx.fragment.app.Fragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.local.entity.ConversationEntity;
import vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository;
import vn.edu.lwd7071.androidfinalproject.databinding.DialogChatAppearanceBinding;

/** Dialog tùy chỉnh chủ đề màu & hình nền với preview 2 chiều trực quan. */
final class ChatAppearanceDialog {
    private ChatAppearanceDialog() {}

    static void show(ChatFragment fragment, ConversationEntity room, boolean admin) {
        show(fragment, fragment.model().repository(), room, admin, fragment::pickWallpaper);
    }

    static void show(
            Fragment fragment,
            ChatRepository repository,
            ConversationEntity room,
            boolean admin,
            Consumer<Consumer<Uri>> wallpaperPicker) {
        var context = fragment.requireContext();
        var current = room.appearance();
        var b = DialogChatAppearanceBinding.inflate(LayoutInflater.from(context));

        // Bo góc 18dp cho khung preview hội thoại.
        float cornerPx = context.getResources().getDimension(R.dimen.compact_radius);
        b.appearancePreviewBox.setClipToOutline(true);
        b.appearancePreviewBox.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerPx);
            }
        });

        boolean photoEnabled = BuildConfig.PHOTO_WALLPAPERS;
        if (photoEnabled || current.assetId() != null) b.wallpaperPhoto.setVisibility(View.VISIBLE);
        if (photoEnabled) b.appearancePickPhoto.setVisibility(View.VISIBLE);
        if (admin) {
            b.appearanceAdminsOnly.setVisibility(View.VISIBLE);
            b.appearanceAdminsOnly.setChecked("ADMINS".equals(current.policy()));
        }

        b.appearanceThemeGroup.check(switch (current.preset()) {
            case "OCEAN" -> R.id.theme_ocean;
            case "PLUM" -> R.id.theme_plum;
            default -> R.id.theme_default;
        });
        b.appearanceWallpaperGroup.check(switch (current.wallpaper()) {
            case "SOLID" -> R.id.wallpaper_solid;
            case "PATTERN" -> R.id.wallpaper_pattern;
            case "PHOTO" -> R.id.wallpaper_photo;
            default -> R.id.wallpaper_default;
        });

        WallpaperPhoto[] photo = { null };
        String[] photoOperation = { null };

        Runnable refreshPreview = () -> {
            String preset = selectedPreset(b);
            String mode = selectedWallpaper(b);
            var colors = ChatAppearanceColors.from(b.appearancePreviewBox, preset);
            if ("PHOTO".equals(mode) && photo[0] != null) {
                var image = new BitmapDrawable(context.getResources(), photo[0].preview());
                image.setGravity(Gravity.FILL);
                image.setAlpha(122);
                b.appearancePreviewBox.setBackground(image);
            } else {
                var bg = colors.wallpaper(mode);
                if (bg != null) b.appearancePreviewBox.setBackground(bg);
                else b.appearancePreviewBox.setBackgroundResource(R.drawable.bg_convo_settings);
            }
            b.appearancePreviewIncoming.setBackgroundTintList(ColorStateList.valueOf(colors.incoming()));
            b.appearancePreviewIncoming.setTextColor(colors.text());
            b.appearancePreviewOutgoing.setBackgroundTintList(ColorStateList.valueOf(colors.outgoing()));
            b.appearancePreviewOutgoing.setTextColor(colors.text());
        };

        b.appearanceThemeGroup.setOnCheckedStateChangeListener((group, checkedIds) -> refreshPreview.run());
        b.appearanceWallpaperGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            b.appearanceError.setVisibility(View.GONE);
            refreshPreview.run();
        });
        refreshPreview.run();

        var dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.chat_appearance)
                .setView(b.getRoot())
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();

        if (photoEnabled) {
            b.appearancePickPhoto.setOnClickListener(v -> wallpaperPicker.accept(uri -> {
                b.appearancePickPhoto.setEnabled(false);
                var container = ((ChatApplication) context.getApplicationContext()).container();
                container.executors().networkIO().execute(() -> {
                    WallpaperPhoto loaded;
                    try { loaded = WallpaperPhoto.load(context.getContentResolver(), uri); }
                    catch (java.io.IOException | RuntimeException invalid) { loaded = null; }
                    var result = loaded;
                    container.executors().mainThread().execute(() -> {
                        if (!dialog.isShowing()) return;
                        b.appearancePickPhoto.setEnabled(true);
                        if (result == null) {
                            b.appearanceError.setVisibility(View.VISIBLE);
                            return;
                        }
                        photo[0] = result;
                        photoOperation[0] = UUID.randomUUID().toString();
                        b.appearanceWallpaperGroup.check(R.id.wallpaper_photo);
                        b.appearanceError.setVisibility(View.GONE);
                        refreshPreview.run();
                    });
                });
            }));
        }

        dialog.setOnShowListener(ignored -> {
            var apply = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
            String[] last = { null, null };
            apply.setOnClickListener(v -> {
                String preset = selectedPreset(b);
                String mode = selectedWallpaper(b);
                String access = admin ? b.appearanceAdminsOnly.isChecked() ? "ADMINS" : "MEMBERS" : null;
                if (!AppearanceSelection.canApply(mode, photo[0] != null, current.assetId())) {
                    b.appearanceError.setVisibility(View.VISIBLE);
                    return;
                }
                String key = AppearanceSelection.signature(preset, mode, access, photoOperation[0]);
                if (!Objects.equals(key, last[0])) {
                    last[0] = key;
                    last[1] = UUID.randomUUID().toString();
                }
                apply.setEnabled(false);
                b.appearanceError.setVisibility(View.GONE);
                Consumer<String> commit = assetId -> {
                    if (!dialog.isShowing()) return;
                    repository.changeAppearance(room.id(), preset, mode, access, assetId,
                            current.version(), last[1], result -> {
                                if (result instanceof ApiResult.Success<?>) dialog.dismiss();
                                else {
                                    b.appearanceError.setVisibility(View.VISIBLE);
                                    apply.setEnabled(true);
                                }
                            });
                };
                if ("PHOTO".equals(mode) && photo[0] != null) {
                    repository.uploadWallpaper(room.id(), photoOperation[0], photo[0].jpeg(), result -> {
                        if (result instanceof ApiResult.Success<String> success) commit.accept(success.value());
                        else {
                            b.appearanceError.setVisibility(View.VISIBLE);
                            apply.setEnabled(true);
                        }
                    });
                } else commit.accept(AppearanceSelection.resolvedAsset(mode, current.assetId()));
            });
        });
        dialog.show();
    }

    private static String selectedPreset(DialogChatAppearanceBinding b) {
        int id = b.appearanceThemeGroup.getCheckedChipId();
        if (id == R.id.theme_ocean) return "OCEAN";
        if (id == R.id.theme_plum) return "PLUM";
        return "DEFAULT";
    }

    private static String selectedWallpaper(DialogChatAppearanceBinding b) {
        int id = b.appearanceWallpaperGroup.getCheckedChipId();
        if (id == R.id.wallpaper_solid) return "SOLID";
        if (id == R.id.wallpaper_pattern) return "PATTERN";
        if (id == R.id.wallpaper_photo) return "PHOTO";
        return "DEFAULT";
    }
}
