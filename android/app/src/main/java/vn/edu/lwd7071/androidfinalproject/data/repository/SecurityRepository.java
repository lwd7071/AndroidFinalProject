package vn.edu.lwd7071.androidfinalproject.data.repository;

import android.content.Context;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.remote.PushDevice;
import vn.edu.lwd7071.androidfinalproject.data.remote.SafetyApi;
import vn.edu.lwd7071.androidfinalproject.model.ActiveDevice;
import vn.edu.lwd7071.androidfinalproject.model.PrivacySettings;
import vn.edu.lwd7071.androidfinalproject.model.User;

/** Coordinates privacy settings, block/report actions, and active device sessions. */
public final class SecurityRepository {
    private final Context context;
    private final FirebaseAuth auth;
    private final FirebaseFirestore firestore;
    private final SafetyApi safetyApi;
    private final Executor network;
    private final Executor main;

    private final MutableLiveData<PrivacySettings> privacy = new MutableLiveData<>(null);
    private final MutableLiveData<Set<String>> blockedUids = new MutableLiveData<>(Collections.emptySet());
    private final MutableLiveData<List<User>> blockedUsers = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<List<ActiveDevice>> activeDevices = new MutableLiveData<>(Collections.emptyList());

    private String attachedUid;
    private ListenerRegistration privacyListener;
    private ListenerRegistration blockedListener;
    private ListenerRegistration devicesListener;

    public SecurityRepository(Context context, FirebaseAuth auth, FirebaseFirestore firestore,
            SafetyApi safetyApi, Executor network, Executor main) {
        this.context = context.getApplicationContext();
        this.auth = auth;
        this.firestore = firestore;
        this.safetyApi = safetyApi;
        this.network = network;
        this.main = main;
    }

    public synchronized void setOwner(@Nullable String uid) {
        if (uid != null && uid.equals(attachedUid)) return;
        detach();
        attachedUid = uid;
        privacy.setValue(null);
        if (uid == null) {
            blockedUids.postValue(Collections.emptySet());
            blockedUsers.postValue(Collections.emptyList());
            activeDevices.postValue(Collections.emptyList());
            return;
        }
        privacyListener = firestore.collection("users").document(uid)
                .collection("settings").document("privacy")
                .addSnapshotListener(MetadataChanges.INCLUDE, (doc, error) -> {
                    if (error != null || doc == null || !uid.equals(attachedUid)) return;
                    if (doc.getMetadata().isFromCache() && privacy.getValue() == null) return;
                    if (!doc.exists()) {
                        privacy.setValue(PrivacySettings.defaults());
                        return;
                    }
                    boolean showOnline = !Boolean.FALSE.equals(doc.getBoolean("showOnlineStatus"));
                    boolean readReceipts = !Boolean.FALSE.equals(doc.getBoolean("sendReadReceipts"));
                    boolean discoverable = !Boolean.FALSE.equals(doc.getBoolean("discoverableByName"));
                    String policy = doc.getString("groupInvitePolicy");
                    privacy.setValue(PrivacySettings.of(showOnline, readReceipts, discoverable, policy));
                });

        blockedListener = firestore.collection("users").document(uid).collection("blocked")
                .addSnapshotListener((snap, error) -> {
                    if (error != null || snap == null) return;
                    Set<String> ids = new HashSet<>();
                    for (DocumentSnapshot doc : snap.getDocuments()) ids.add(doc.getId());
                    blockedUids.postValue(Collections.unmodifiableSet(ids));
                    loadBlockedProfiles(uid, ids);
                });

        String myDeviceId = PushDevice.currentDeviceId(context);
        devicesListener = firestore.collection("users").document(uid).collection("devices")
                .addSnapshotListener((snap, error) -> {
                    if (error != null || snap == null) return;
                    List<ActiveDevice> list = new ArrayList<>();
                    for (DocumentSnapshot doc : snap.getDocuments()) {
                        var lastTs = doc.getTimestamp("lastActiveAt");
                        if (lastTs == null) lastTs = doc.getTimestamp("updatedAt");
                        long lastMs = lastTs == null ? 0L : lastTs.toDate().getTime();
                        list.add(new ActiveDevice(
                                doc.getId(),
                                doc.getString("deviceName"),
                                doc.getString("platform"),
                                lastMs,
                                doc.getId().equals(myDeviceId)));
                    }
                    list.sort(Comparator.comparing(ActiveDevice::currentDevice).reversed()
                            .thenComparing(Comparator.comparingLong(ActiveDevice::lastActiveMs).reversed()));
                    activeDevices.postValue(Collections.unmodifiableList(list));
                });
    }

    private void loadBlockedProfiles(String ownerUid, Set<String> ids) {
        if (ids.isEmpty()) {
            blockedUsers.postValue(Collections.emptyList());
            return;
        }
        var tasks = new ArrayList<com.google.android.gms.tasks.Task<DocumentSnapshot>>();
        for (String id : ids) {
            tasks.add(firestore.collection("users").document(id).get());
        }
        Tasks.<DocumentSnapshot>whenAllSuccess(tasks).addOnSuccessListener(docs -> {
            if (!ownerUid.equals(attachedUid)) return;
            List<User> list = new ArrayList<>();
            for (DocumentSnapshot doc : docs) {
                if (!doc.exists()) continue;
                String name = doc.getString("displayName");
                if (name == null || name.isBlank()) continue;
                list.add(new User(doc.getId(), null, "", name, doc.getString("avatarUrl"), 0L));
            }
            list.sort(Comparator.comparing(User::displayName, String.CASE_INSENSITIVE_ORDER));
            blockedUsers.postValue(Collections.unmodifiableList(list));
        });
    }

    private void detach() {
        if (privacyListener != null) { privacyListener.remove(); privacyListener = null; }
        if (blockedListener != null) { blockedListener.remove(); blockedListener = null; }
        if (devicesListener != null) { devicesListener.remove(); devicesListener = null; }
    }

    public LiveData<PrivacySettings> observePrivacy() { return privacy; }
    public LiveData<Set<String>> observeBlockedUids() { return blockedUids; }
    public LiveData<List<User>> observeBlockedUsers() { return blockedUsers; }
    public LiveData<List<ActiveDevice>> observeActiveDevices() { return activeDevices; }

    public boolean isBlocked(String targetUid) {
        Set<String> set = blockedUids.getValue();
        return set != null && set.contains(targetUid);
    }

    public void updatePrivacy(PrivacySettings next, ResultCallback<Void> cb) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            deliver(cb, new ApiResult.Failure<>("UNAUTHENTICATED", "Not signed in"));
            return;
        }
        Map<String, Object> fields = new HashMap<>();
        fields.put("showOnlineStatus", next.showOnlineStatus());
        fields.put("sendReadReceipts", next.sendReadReceipts());
        fields.put("discoverableByName", next.discoverableByName());
        fields.put("groupInvitePolicy", next.groupInvitePolicy());
        fields.put("updatedAt", FieldValue.serverTimestamp());

        firestore.collection("users").document(user.getUid())
                .collection("settings").document("privacy")
                .set(fields)
                .addOnSuccessListener(v -> deliver(cb, new ApiResult.Success<>(null)))
                .addOnFailureListener(e -> deliver(cb, new ApiResult.Failure<>("PRIVACY_UPDATE_FAILED", e.getMessage())));
    }

    public void blockUser(String targetUid, ResultCallback<Void> cb) {
        runSafetyCall(token -> safetyApi.block(token, targetUid), cb);
    }

    public void unblockUser(String targetUid, ResultCallback<Void> cb) {
        runSafetyCall(token -> safetyApi.unblock(token, targetUid), cb);
    }

    public void reportUser(String targetUid, String reason, @Nullable String details,
            @Nullable String conversationId, ResultCallback<Void> cb) {
        runSafetyCall(token -> safetyApi.report(token, targetUid, reason, details, conversationId), cb);
    }

    public void searchUsersByName(String query, ResultCallback<List<User>> cb) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            deliver(cb, new ApiResult.Failure<>("UNAUTHENTICATED", "Not signed in"));
            return;
        }
        if (!safetyApi.configured()) {
            deliver(cb, new ApiResult.Failure<>("SEARCH_UNAVAILABLE", "API base URL is not configured"));
            return;
        }
        network.execute(() -> {
            try {
                String token = Tasks.await(user.getIdToken(false), 10, TimeUnit.SECONDS).getToken();
                if (token == null) {
                    deliver(cb, new ApiResult.Failure<>("UNAUTHENTICATED", "Missing token"));
                    return;
                }
                List<User> results = safetyApi.searchUsersByName(token, query);
                deliver(cb, new ApiResult.Success<>(results));
            } catch (Exception e) {
                String code = e.getMessage() != null ? e.getMessage() : "SEARCH_FAILED";
                deliver(cb, new ApiResult.Failure<>(code, e.getMessage()));
            }
        });
    }

    public void revokeDevice(String deviceId, ResultCallback<Void> cb) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            deliver(cb, new ApiResult.Failure<>("UNAUTHENTICATED", "Not signed in"));
            return;
        }
        firestore.collection("users").document(user.getUid())
                .collection("devices").document(deviceId)
                .delete()
                .addOnSuccessListener(v -> deliver(cb, new ApiResult.Success<>(null)))
                .addOnFailureListener(e -> deliver(cb, new ApiResult.Failure<>("REVOKE_FAILED", e.getMessage())));
    }

    private interface SafetyCall {
        SafetyApi.Response execute(String token) throws Exception;
    }

    private void runSafetyCall(SafetyCall call, ResultCallback<Void> cb) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            deliver(cb, new ApiResult.Failure<>("UNAUTHENTICATED", "Not signed in"));
            return;
        }
        if (!safetyApi.configured()) {
            deliver(cb, new ApiResult.Failure<>("API_NOT_CONFIGURED", "Safety API not configured"));
            return;
        }
        network.execute(() -> {
            try {
                String token = Tasks.await(user.getIdToken(false), 10, TimeUnit.SECONDS).getToken();
                if (token == null) {
                    deliver(cb, new ApiResult.Failure<>("UNAUTHENTICATED", "Missing token"));
                    return;
                }
                SafetyApi.Response response = call.execute(token);
                if (response.isSuccess()) {
                    deliver(cb, new ApiResult.Success<>(null));
                } else {
                    String code = response.code() != null ? response.code() : "HTTP_" + response.status();
                    deliver(cb, new ApiResult.Failure<>(code, code));
                }
            } catch (Exception e) {
                deliver(cb, new ApiResult.Failure<>("NETWORK_ERROR", e.getMessage()));
            }
        });
    }

    private <T> void deliver(@Nullable ResultCallback<T> cb, ApiResult<T> result) {
        if (cb != null) main.execute(() -> cb.onResult(result));
    }
}
