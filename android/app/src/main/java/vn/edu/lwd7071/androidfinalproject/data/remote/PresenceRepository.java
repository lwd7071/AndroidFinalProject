package vn.edu.lwd7071.androidfinalproject.data.remote;

import androidx.annotation.Nullable;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import java.util.HashMap;
import java.util.function.Consumer;

/** Reads and updates lightweight user presence documents under presence/{uid}. */
public final class PresenceRepository {
    public record Snapshot(boolean online, @Nullable Long lastSeenMs) {}

    private final FirebaseAuth auth;
    private final FirebaseFirestore firestore;
    private boolean showOnlineStatus;
    private boolean foreground;
    private String publishedUid;

    public PresenceRepository(FirebaseAuth auth, FirebaseFirestore firestore) {
        this.auth = auth;
        this.firestore = firestore;
    }

    public void setShowOnlineStatus(boolean enabled) {
        this.showOnlineStatus = enabled;
        updatePresence();
    }

    public void setOnline(boolean online) {
        foreground = online;
        updatePresence();
    }

    private void updatePresence() {
        var user = auth.getCurrentUser();
        if (user == null) return;
        String uid = user.getUid();
        boolean online = foreground && showOnlineStatus;
        if (online == uid.equals(publishedUid)) return;
        publishedUid = online ? uid : null;
        var data = new HashMap<String, Object>();
        data.put("online", online);
        data.put("lastSeenAt", FieldValue.serverTimestamp());
        firestore.collection("presence").document(uid).set(data);
    }

    public Runnable watchPeer(String peerUid, Consumer<Snapshot> listener) {
        ListenerRegistration reg = firestore.collection("presence").document(peerUid)
                .addSnapshotListener((doc, error) -> {
                    if (error != null || doc == null || !doc.exists()) {
                        listener.accept(new Snapshot(false, null));
                        return;
                    }
                    boolean online = Boolean.TRUE.equals(doc.getBoolean("online"));
                    var ts = doc.getTimestamp("lastSeenAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE);
                    listener.accept(new Snapshot(online, ts == null ? null : ts.toDate().getTime()));
                });
        return reg::remove;
    }
}
