package vn.edu.lwd7071.androidfinalproject.ui.chat;

import java.util.Objects;

/** Quy tắc kiểm tra và khóa chống trùng khi cập nhật giao diện cuộc trò chuyện. */
final class AppearanceSelection {
    private AppearanceSelection() {}

    static boolean canApply(String wallpaperMode, boolean hasNewPhoto, String existingAssetId) {
        if (!"PHOTO".equals(wallpaperMode)) return true;
        return hasNewPhoto || (existingAssetId != null && !existingAssetId.isBlank());
    }

    static String resolvedAsset(String wallpaperMode, String existingAssetId) {
        return "PHOTO".equals(wallpaperMode) ? existingAssetId : null;
    }

    static String signature(String preset, String wallpaperMode, String accessPolicy, String photoOperation) {
        return Objects.toString(preset, "") + "|" + Objects.toString(wallpaperMode, "")
                + "|" + Objects.toString(accessPolicy, "") + "|" + Objects.toString(photoOperation, "");
    }
}
