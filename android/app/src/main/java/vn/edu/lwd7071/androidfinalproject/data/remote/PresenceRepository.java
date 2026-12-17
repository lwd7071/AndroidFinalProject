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
    private volatile boolean showOnlineStatus = true;

    public PresenceRepository(FirebaseAuth auth, FirebaseFirestore firestore) {
        this.auth = auth;
        this.firestore = firestore;
    }

    public void setShowOnlineStatus(boolean enabled) {
        this.showOnlineStatus = enabled;
        if (!enabled) writePresence(false);
    }

    public void setOnline(boolean online) {
        writePresence(online && showOnlineStatus);
    }

    private void writePresence(boolean online) {
        var user = auth.getCurrentUser();
        if (user == null) return;
        var data = new HashMap<String, Object>();
        data.put("online", online);
        data.put("lastSeenAt", FieldValue.serverTimestamp());
        firestore.collection("presence").document(user.getUid()).set(data);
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
