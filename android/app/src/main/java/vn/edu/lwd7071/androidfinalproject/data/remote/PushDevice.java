package vn.edu.lwd7071.androidfinalproject.data.remote;

import android.content.Context;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

public final class PushDevice {
    private PushDevice() {}

    public static synchronized DocumentReference reference(Context context, FirebaseFirestore firestore, String uid) {
        var preferences = context.getSharedPreferences("notifications", Context.MODE_PRIVATE);
        String id = preferences.getString("deviceId", null);
        if (id == null) {
            id = java.util.UUID.randomUUID().toString();
            preferences.edit().putString("deviceId", id).apply();
        }
        return firestore.collection("users").document(uid).collection("devices").document(id);
    }
}
