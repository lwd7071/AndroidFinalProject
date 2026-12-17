package vn.edu.lwd7071.androidfinalproject.data.remote;

import android.content.Context;
import android.os.Build;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

public final class PushDevice {
    private PushDevice() {}

    public static synchronized String currentDeviceId(Context context) {
        var preferences = context.getApplicationContext()
                .getSharedPreferences("notifications", Context.MODE_PRIVATE);
        String id = preferences.getString("deviceId", null);
        if (id == null) {
            id = java.util.UUID.randomUUID().toString();
            preferences.edit().putString("deviceId", id).apply();
        }
        return id;
    }

    public static String currentDeviceName() {
        String manufacturer = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        String model = Build.MODEL == null ? "" : Build.MODEL.trim();
        String combined = model.toLowerCase(java.util.Locale.ROOT)
                .startsWith(manufacturer.toLowerCase(java.util.Locale.ROOT))
                ? model : (manufacturer + " " + model).trim();
        if (combined.isEmpty()) return "Android";
        return combined.length() > 100 ? combined.substring(0, 100) : combined;
    }

    public static synchronized DocumentReference reference(Context context, FirebaseFirestore firestore, String uid) {
        return firestore.collection("users").document(uid)
                .collection("devices").document(currentDeviceId(context));
    }
}
