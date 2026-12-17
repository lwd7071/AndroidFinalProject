package vn.edu.lwd7071.androidfinalproject.model;

import androidx.annotation.Nullable;

/** Represents a registered device session under users/{uid}/devices/{deviceId}. */
public record ActiveDevice(
        String deviceId,
        String deviceName,
        String platform,
        long lastActiveMs,
        boolean currentDevice) {

    public ActiveDevice(String deviceId, @Nullable String deviceName, @Nullable String platform,
            long lastActiveMs, boolean currentDevice) {
        this.deviceId = deviceId;
        this.deviceName = (deviceName == null || deviceName.isBlank()) ? "Android" : deviceName.trim();
        this.platform = (platform == null || platform.isBlank()) ? "android" : platform.trim();
        this.lastActiveMs = lastActiveMs;
        this.currentDevice = currentDevice;
    }
}
