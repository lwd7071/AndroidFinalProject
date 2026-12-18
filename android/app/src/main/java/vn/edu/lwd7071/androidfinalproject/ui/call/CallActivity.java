package vn.edu.lwd7071.androidfinalproject.ui.call;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import com.google.firebase.auth.FirebaseAuth;
import com.bumptech.glide.Glide;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;
import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.SurfaceViewRenderer;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;

public final class CallActivity extends AppCompatActivity {
    public static final String CALL_ID = "callId";
    public static final String CONVERSATION_ID = "conversationId";
    public static final String RECIPIENT_UID = "recipientUid";
    public static final String KIND = "kind";
    public static final String ACCEPT = "accept";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<IceCandidate> pendingCandidates = new ArrayList<>();
    private String callId;
    private boolean incoming;
    private boolean video;
    private boolean remoteSet;
    private boolean closed;
    private boolean accepted;
    private boolean heartbeatStarted;
    private TextView status;
    private TextView duration;
    private TextView peerName;
    private ImageView avatar;
    private String loadedPeer;
    private Button acceptButton;
    private Button endButton;
    private Button muteButton;
    private Button cameraButton;
    private Button flipButton;
    private SurfaceViewRenderer remoteView;
    private SurfaceViewRenderer localView;
    private EglBase egl;
    private PeerConnectionFactory factory;
    private PeerConnection peer;
    private AudioSource audioSource;
    private AudioTrack audioTrack;
    private VideoSource videoSource;
    private VideoTrack videoTrack;
    private SurfaceTextureHelper textureHelper;
    private CameraVideoCapturer capturer;
    private ListenerRegistration callListener;
    private ListenerRegistration signalsListener;
    private DocumentReference callRef;
    private final FirebaseAuth.AuthStateListener authListener = auth -> {
        if (auth.getCurrentUser() == null && !closed) finishCall(getString(R.string.convo_call_signed_out));
    };
    private long connectedAt;
    private AudioManager audioManager;
    private int previousAudioMode;
    private boolean previousSpeakerphone;
    private final Runnable timer = new Runnable() {
        @Override public void run() {
            if (closed || connectedAt == 0) return;
            long seconds = (android.os.SystemClock.elapsedRealtime() - connectedAt) / 1000;
            duration.setText(String.format(java.util.Locale.getDefault(), "%02d:%02d", seconds / 60, seconds % 60));
            main.postDelayed(this, 1000);
        }
    };
    private final Runnable heartbeat = new Runnable() {
        @Override public void run() {
            if (closed || callId == null) return;
            worker.execute(() -> {
                try { CallApi.action("heartbeat", callId); }
                catch (Exception error) {
                    if ("INVALID_STATE".equals(error.getMessage()) || "NOT_FOUND".equals(error.getMessage())) {
                        main.post(() -> finishCall(getString(R.string.convo_call_ended)));
                    }
                }
            });
            main.postDelayed(this, 30_000);
        }
    };

    private final androidx.activity.result.ActivityResultLauncher<String[]> permissions =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), grants -> {
                if (Boolean.TRUE.equals(grants.get(Manifest.permission.RECORD_AUDIO))
                        && (!video || Boolean.TRUE.equals(grants.get(Manifest.permission.CAMERA)))) begin();
                else finishCall(getString(R.string.convo_call_permission_denied));
            });

    @Override protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        incoming = getIntent().hasExtra(CALL_ID);
        callId = getIntent().getStringExtra(CALL_ID);
        if (callId != null) CallSession.track(callId);
        video = "VIDEO".equals(getIntent().getStringExtra(KIND));
        buildScreen();
        FirebaseAuth.getInstance().addAuthStateListener(authListener);
        if (incoming) {
            status.setText(R.string.convo_call_incoming);
            acceptButton.setVisibility(View.VISIBLE);
            main.postDelayed(() -> { if (!closed && peer == null) finishCall(getString(R.string.convo_call_missed)); }, 45_000);
            if (getIntent().getBooleanExtra(ACCEPT, false)) checkPermissions();
            else listenCall();
        } else {
            main.postDelayed(() -> {
                var stateNow = peer == null ? null : peer.iceConnectionState();
                if (!closed && stateNow != PeerConnection.IceConnectionState.CONNECTED
                        && stateNow != PeerConnection.IceConnectionState.COMPLETED)
                    finishCall(getString(R.string.convo_call_no_answer));
            }, 45_000);
            checkPermissions();
        }
    }

    private void buildScreen() {
        var root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff111923);
        peerName = new TextView(this);
        peerName.setTextColor(0xffffffff);
        peerName.setTextSize(25);
        peerName.setGravity(Gravity.CENTER);
        peerName.setPadding(20, 20, 20, 0);
        peerName.setText("Convo");
        root.addView(peerName);
        status = new TextView(this);
        status.setTextColor(0xffffffff);
        status.setTextSize(22);
        status.setGravity(Gravity.CENTER);
        status.setPadding(20, 32, 20, 24);
        status.setText(R.string.convo_call_connecting);
        root.addView(status);
        duration = new TextView(this);
        duration.setTextColor(0xffffffff);
        duration.setGravity(Gravity.CENTER);
        duration.setTextSize(18);
        root.addView(duration);
        var stage = new FrameLayout(this);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        avatar = new ImageView(this);
        var avatarSize = (int) (180 * getResources().getDisplayMetrics().density);
        var avatarLayout = new FrameLayout.LayoutParams(avatarSize, avatarSize, Gravity.CENTER);
        stage.addView(avatar, avatarLayout);
        egl = EglBase.create();
        remoteView = new SurfaceViewRenderer(this);
        remoteView.init(egl.getEglBaseContext(), null);
        stage.addView(remoteView, new FrameLayout.LayoutParams(-1, -1));
        remoteView.setVisibility(video ? View.VISIBLE : View.GONE);
        localView = new SurfaceViewRenderer(this);
        localView.init(egl.getEglBaseContext(), null);
        localView.setZOrderMediaOverlay(true);
        var preview = new FrameLayout.LayoutParams(130, 180, Gravity.TOP | Gravity.END);
        preview.setMargins(12, 12, 12, 12);
        stage.addView(localView, preview);
        localView.setVisibility(video ? View.VISIBLE : View.GONE);
        avatar.setVisibility(video ? View.GONE : View.VISIBLE);
        var controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        root.addView(controls);
        acceptButton = button(controls, getString(R.string.convo_call_accept), v -> checkPermissions());
        acceptButton.setVisibility(View.GONE);
        muteButton = button(controls, getString(R.string.convo_call_mute), v -> {
            if (audioTrack != null) {
                boolean enabled = !audioTrack.enabled();
                audioTrack.setEnabled(enabled);
                muteButton.setText(enabled ? R.string.convo_call_mute : R.string.convo_call_unmute);
            }
        });
        cameraButton = button(controls, getString(R.string.convo_call_camera_off), v -> {
            if (videoTrack != null) {
                boolean enabled = !videoTrack.enabled();
                videoTrack.setEnabled(enabled);
                cameraButton.setText(enabled ? R.string.convo_call_camera_off : R.string.convo_call_camera_on);
            }
        });
        cameraButton.setVisibility(video ? View.VISIBLE : View.GONE);
        flipButton = button(controls, getString(R.string.convo_call_flip), v -> {
            if (capturer != null) capturer.switchCamera(null);
        });
        flipButton.setVisibility(video ? View.VISIBLE : View.GONE);
        endButton = button(controls, getString(incoming ? R.string.convo_call_decline : R.string.convo_call_end),
                v -> finishCall(getString(R.string.convo_call_ended)));
        setContentView(root);
    }

    private Button button(LinearLayout parent, String text, View.OnClickListener listener) {
        var button = new Button(this);
        button.setText(text);
        button.setOnClickListener(listener);
        parent.addView(button);
        return button;
    }

    private void checkPermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED || video && ContextCompat.checkSelfPermission(this,
                Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            permissions.launch(video ? new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA}
                    : new String[]{Manifest.permission.RECORD_AUDIO});
        } else begin();
    }

    private void begin() {
        acceptButton.setVisibility(View.GONE);
        worker.execute(() -> {
            try {
                if (!incoming) {
                    var body = new JSONObject().put("action", "start")
                            .put("conversationId", getIntent().getStringExtra(CONVERSATION_ID))
                            .put("recipientUid", getIntent().getStringExtra(RECIPIENT_UID))
                            .put("kind", video ? "VIDEO" : "AUDIO");
                    callId = CallApi.send(body).getString("callId");
                    CallSession.track(callId);
                } else {
                    CallApi.action("answer", callId);
                    accepted = true;
                    main.post(() -> endButton.setText(R.string.convo_call_end));
                }
                if (closed) {
                    CallSession.clear(callId);
                    CallApi.action("end", callId);
                    return;
                }
                var ice = CallApi.send(new JSONObject().put("action", "ice"));
                main.post(() -> setupPeer(ice));
            } catch (Exception error) {
                main.post(() -> finishCall(error.getMessage()));
            }
        });
    }

    private void setupPeer(JSONObject ice) {
        if (closed) return;
        startForegroundService(new Intent(this, CallService.class).putExtra(CALL_ID, callId)
                .putExtra(KIND, video ? "VIDEO" : "AUDIO"));
        getSystemService(NotificationManager.class).cancel(callId.hashCode());
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        previousAudioMode = audioManager.getMode();
        previousSpeakerphone = audioManager.isSpeakerphoneOn();
        audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
        audioManager.setSpeakerphoneOn(video);
        callRef = FirebaseFirestore.getInstance().collection("calls").document(callId);
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(this)
                .createInitializationOptions());
        factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(), true, true))
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext()))
                .createPeerConnectionFactory();
        var servers = new ArrayList<PeerConnection.IceServer>();
        var metered = ice.optJSONArray("iceServers");
        if (metered != null) {
            for (int i = 0; i < metered.length(); i++) {
                var entry = metered.optJSONObject(i);
                if (entry == null) continue;
                var urls = new ArrayList<String>();
                if (entry.optJSONArray("urls") != null) {
                    var values = entry.optJSONArray("urls");
                    for (int j = 0; j < values.length(); j++) urls.add(values.optString(j));
                } else if (!entry.optString("urls").isEmpty()) urls.add(entry.optString("urls"));
                if (urls.isEmpty()) continue;
                var builder = PeerConnection.IceServer.builder(urls);
                builder.setUsername(entry.optString("username"));
                builder.setPassword(entry.optString("credential"));
                servers.add(builder.createIceServer());
            }
        } else {
            var urls = new ArrayList<String>();
            var values = ice.optJSONArray("urls");
            for (int i = 0; values != null && i < values.length(); i++) urls.add(values.optString(i));
            var builder = PeerConnection.IceServer.builder(urls);
            if (ice.has("username")) builder.setUsername(ice.optString("username"));
            if (ice.has("credential")) builder.setPassword(ice.optString("credential"));
            servers.add(builder.createIceServer());
        }
        peer = factory.createPeerConnection(servers, new PeerConnection.Observer() {
            @Override public void onSignalingChange(PeerConnection.SignalingState state) {}
            @Override public void onIceConnectionChange(PeerConnection.IceConnectionState state) {
                main.post(() -> {
                    if (closed) return;
                    if (state == PeerConnection.IceConnectionState.CONNECTED
                            || state == PeerConnection.IceConnectionState.COMPLETED) {
                        status.setText(R.string.convo_call_connected);
                        if (connectedAt == 0) {
                            connectedAt = android.os.SystemClock.elapsedRealtime();
                            timer.run();
                        }
                    } else if (state == PeerConnection.IceConnectionState.FAILED
                            || state == PeerConnection.IceConnectionState.CLOSED)
                        finishCall(getString(R.string.convo_call_connection_failed));
                    else status.setText(R.string.convo_call_connecting);
                });
            }
            @Override public void onIceConnectionReceivingChange(boolean receiving) {}
            @Override public void onIceGatheringChange(PeerConnection.IceGatheringState state) {}
            @Override public void onIceCandidate(IceCandidate candidate) {
                try {
                    signal("CANDIDATE", new JSONObject().put("mid", candidate.sdpMid)
                            .put("index", candidate.sdpMLineIndex).put("sdp", candidate.sdp).toString());
                } catch (Exception ignored) {}
            }
            @Override public void onIceCandidatesRemoved(IceCandidate[] candidates) {}
            @Override public void onAddStream(MediaStream stream) {}
            @Override public void onRemoveStream(MediaStream stream) {}
            @Override public void onDataChannel(org.webrtc.DataChannel channel) {}
            @Override public void onRenegotiationNeeded() {}
            @Override public void onAddTrack(org.webrtc.RtpReceiver receiver, MediaStream[] streams) {
                if (receiver.track() instanceof VideoTrack track) main.post(() -> track.addSink(remoteView));
            }
        });
        audioSource = factory.createAudioSource(new MediaConstraints());
        audioTrack = factory.createAudioTrack("audio", audioSource);
        peer.addTrack(audioTrack, List.of("convo"));
        if (video) startCamera();
        listenCall();
        signalsListener = callRef.collection("signals").addSnapshotListener((snapshot, error) -> {
            if (snapshot == null || error != null || closed) return;
            String me = FirebaseAuth.getInstance().getUid();
            for (var change : snapshot.getDocumentChanges()) {
                if (change.getType() != com.google.firebase.firestore.DocumentChange.Type.ADDED
                        || me == null || me.equals(change.getDocument().getString("senderUid"))) continue;
                var row = change.getDocument();
                String value = row.getString("value");
                if (value == null) continue;
                if ("CANDIDATE".equals(row.getString("type"))) {
                    try {
                        var candidate = new JSONObject(value);
                        var iceCandidate = new IceCandidate(candidate.optString("mid"),
                                candidate.getInt("index"), candidate.getString("sdp"));
                        if (remoteSet) peer.addIceCandidate(iceCandidate);
                        else pendingCandidates.add(iceCandidate);
                    } catch (Exception ignored) {}
                } else if ("OFFER".equals(row.getString("type")) && incoming) {
                    setRemote(SessionDescription.Type.OFFER, value, true);
                } else if ("ANSWER".equals(row.getString("type")) && !incoming) {
                    setRemote(SessionDescription.Type.ANSWER, value, false);
                }
            }
        });
        if (!incoming) peer.createOffer(sdpObserver(description -> setLocal(description, "OFFER")),
                new MediaConstraints());
    }

    private void startCamera() {
        var cameras = new Camera2Enumerator(this);
        String[] cameraNames = cameras.getDeviceNames();
        for (String name : cameraNames) {
            if (cameras.isFrontFacing(name)) {
                capturer = cameras.createCapturer(name, null);
                if (capturer != null) break;
            }
        }
        if (capturer == null) {
            for (String name : cameraNames) {
                capturer = cameras.createCapturer(name, null);
                if (capturer != null) break;
            }
        }
        if (capturer == null) return;
        textureHelper = SurfaceTextureHelper.create("ConvoCamera", egl.getEglBaseContext());
        videoSource = factory.createVideoSource(false);
        capturer.initialize(textureHelper, this, videoSource.getCapturerObserver());
        capturer.startCapture(640, 480, 24);
        videoTrack = factory.createVideoTrack("video", videoSource);
        videoTrack.addSink(localView);
        peer.addTrack(videoTrack, List.of("convo"));
    }

    private void setLocal(SessionDescription description, String type) {
        peer.setLocalDescription(sdpObserver(ignored -> signal(type, description.description)), description);
    }

    private void setRemote(SessionDescription.Type type, String value, boolean answer) {
        peer.setRemoteDescription(sdpObserver(ignored -> {
            remoteSet = true;
            for (var candidate : pendingCandidates) peer.addIceCandidate(candidate);
            pendingCandidates.clear();
            if (answer) peer.createAnswer(sdpObserver(description -> setLocal(description, "ANSWER")),
                    new MediaConstraints());
        }), new SessionDescription(type, value));
    }

    private interface SdpSuccess { void accept(SessionDescription description); }

    private SdpObserver sdpObserver(SdpSuccess success) {
        return new SdpObserver() {
            @Override public void onCreateSuccess(SessionDescription description) { success.accept(description); }
            @Override public void onSetSuccess() { success.accept(null); }
            @Override public void onCreateFailure(String error) { main.post(() -> finishCall(error)); }
            @Override public void onSetFailure(String error) { main.post(() -> finishCall(error)); }
        };
    }

    private void signal(String type, String value) {
        if (callRef == null || closed) return;
        var fields = new java.util.HashMap<String, Object>();
        fields.put("senderUid", FirebaseAuth.getInstance().getUid());
        fields.put("type", type);
        fields.put("value", value);
        fields.put("createdAt", FieldValue.serverTimestamp());
        callRef.collection("signals").add(fields);
    }

    private void listenCall() {
        if (callId == null || callListener != null) return;
        if (callRef == null) callRef = FirebaseFirestore.getInstance().collection("calls").document(callId);
        callListener = callRef.addSnapshotListener((snapshot, error) -> {
            if (closed || error != null || snapshot == null || !snapshot.exists()) return;
            String myUid = FirebaseAuth.getInstance().getUid();
            String otherUid = java.util.Objects.equals(myUid, snapshot.getString("callerUid"))
                    ? snapshot.getString("recipientUid") : snapshot.getString("callerUid");
            if (otherUid != null && !otherUid.equals(loadedPeer)) {
                loadedPeer = otherUid;
                FirebaseFirestore.getInstance().collection("users").document(otherUid).get()
                        .addOnSuccessListener(profile -> {
                            if (closed) return;
                            String name = profile.getString("displayName");
                            if (name != null) peerName.setText(name);
                            String url = profile.getString("avatarUrl");
                            if (url != null && !url.isEmpty())
                                Glide.with(this).load(url).circleCrop().into(avatar);
                        });
            }
            String state = snapshot.getString("state");
            if ("DECLINED".equals(state) || "ENDED".equals(state) || "MISSED".equals(state)) {
                finishCall(getString(R.string.convo_call_ended));
            } else if ("ACTIVE".equals(state)) {
                status.setText(R.string.convo_call_connecting);
                if (!heartbeatStarted) {
                    heartbeatStarted = true;
                    main.postDelayed(heartbeat, 30_000);
                }
            }
        });
    }

    private void finishCall(String reason) {
        if (closed) return;
        closed = true;
        CallSession.clear(callId);
        main.removeCallbacks(timer);
        main.removeCallbacks(heartbeat);
        status.setText(reason);
        if (callId != null) worker.execute(() -> {
            try { CallApi.action(incoming && !accepted ? "decline" : "end", callId); }
            catch (Exception ignored) {}
        });
        stopService(new Intent(this, CallService.class));
        finish();
    }

    @Override public void onBackPressed() { finishCall(getString(R.string.convo_call_ended)); }

    @Override protected void onDestroy() {
        FirebaseAuth.getInstance().removeAuthStateListener(authListener);
        if (isFinishing()) finishCall(getString(R.string.convo_call_ended));
        if (callListener != null) callListener.remove();
        if (signalsListener != null) signalsListener.remove();
        if (capturer != null) {
            try { capturer.stopCapture(); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            capturer.dispose();
        }
        if (peer != null) peer.dispose();
        if (videoTrack != null) videoTrack.dispose();
        if (videoSource != null) videoSource.dispose();
        if (audioTrack != null) audioTrack.dispose();
        if (audioSource != null) audioSource.dispose();
        if (textureHelper != null) textureHelper.dispose();
        if (factory != null) factory.dispose();
        if (localView != null) localView.release();
        if (remoteView != null) remoteView.release();
        if (egl != null) egl.release();
        if (audioManager != null) {
            audioManager.setSpeakerphoneOn(previousSpeakerphone);
            audioManager.setMode(previousAudioMode);
        }
        worker.shutdown();
        super.onDestroy();
    }
}
