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
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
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
import org.webrtc.RendererCommon;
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
    private boolean cameraRequested = true;
    private boolean remoteAudioOnly;
    private boolean remoteVideoAvailable;
    private boolean reconnecting;
    private boolean restartInFlight;
    private final CallVideoQuality videoQuality = new CallVideoQuality();
    private CallVideoQuality.Level qualityLevel = CallVideoQuality.Level.HIGH;
    private TextView status;
    private TextView duration;
    private TextView peerName;
    private ImageView avatar;
    private View avatarHalo;
    private View incomingControls;
    private View activeControls;
    private View previewFrame;
    private String loadedPeer;
    private ImageView muteButton;
    private ImageView cameraButton;
    private ImageView speakerButton;
    private TextView muteLabel;
    private TextView cameraLabel;
    private TextView speakerLabel;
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
    private boolean foregroundStarted;
    private final Runnable unanswered = () -> {
        if (!closed && connectedAt == 0) finishCall(getString(R.string.convo_call_no_answer));
    };
    private AudioManager audioManager;
    private int previousAudioMode;
    private boolean previousSpeakerphone;
    private final Runnable sampleQuality = new Runnable() {
        @Override public void run() {
            if (closed || peer == null || !video) return;
            if (!reconnecting && videoSource != null) peer.getStats(report -> main.post(() -> {
                if (closed || reconnecting) return;
                var next = videoQuality.update(report);
                if (next == qualityLevel) return;
                boolean audioModeChanged = (qualityLevel == CallVideoQuality.Level.AUDIO_ONLY)
                        != (next == CallVideoQuality.Level.AUDIO_ONLY);
                qualityLevel = next;
                if (next != CallVideoQuality.Level.AUDIO_ONLY) videoSource.adaptOutputFormat(next.width, next.height, next.fps);
                updateCamera();
                updateRemoteVideo();
                if (audioModeChanged) signal("VIDEO_MODE", next == CallVideoQuality.Level.AUDIO_ONLY ? "AUDIO" : "VIDEO");
                showConnectionStatus();
            }));
            main.postDelayed(this, 2_000);
        }
    };
    private final Runnable reconnectDeadline = () -> {
        if (!reconnecting || peer == null) return;
        var state = peer.iceConnectionState();
        if (state == PeerConnection.IceConnectionState.CONNECTED || state == PeerConnection.IceConnectionState.COMPLETED) {
            reconnecting = false;
            restartInFlight = false;
            showConnectionStatus();
        } else finishCall(getString(R.string.convo_call_connection_failed));
    };
    private final Runnable restartMedia = () -> {
        if (!reconnecting || closed || peer == null) return;
        if (incoming) signal("ICE_RESTART", "");
        else restartIce();
    };
    private final Runnable timer = new Runnable() {
        @Override public void run() {
            if (closed || connectedAt == 0) return;
            long seconds = (android.os.SystemClock.elapsedRealtime() - connectedAt) / 1000;
            duration.setText(String.format(java.util.Locale.getDefault(), "%02d:%02d", seconds / 60, seconds % 60));
            duration.setVisibility(View.VISIBLE);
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
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                finishCall(getString(R.string.convo_call_ended));
            }
        });
        FirebaseAuth.getInstance().addAuthStateListener(authListener);
        if (incoming) {
            status.setText(R.string.convo_call_incoming);
            main.postDelayed(() -> { if (!closed && peer == null) finishCall(getString(R.string.convo_call_missed)); }, 45_000);
            if (getIntent().getBooleanExtra(ACCEPT, false)) checkPermissions();
            else listenCall();
        } else {
            main.postDelayed(unanswered, 45_000);
            checkPermissions();
        }
    }

    private void buildScreen() {
        getWindow().setStatusBarColor(getColor(R.color.call_background));
        getWindow().setNavigationBarColor(getColor(R.color.call_background));
        getWindow().getDecorView().setSystemUiVisibility(0);
        var root = new FrameLayout(this);
        root.setBackgroundResource(R.drawable.bg_call_backdrop);
        egl = EglBase.create();
        remoteView = new SurfaceViewRenderer(this);
        remoteView.init(egl.getEglBaseContext(), new RendererCommon.RendererEvents() {
            @Override public void onFirstFrameRendered() {
                main.post(() -> {
                    if (closed || remoteAudioOnly || qualityLevel == CallVideoQuality.Level.AUDIO_ONLY) return;
                    avatar.setVisibility(View.GONE);
                    avatarHalo.setVisibility(View.GONE);
                });
            }
            @Override public void onFrameResolutionChanged(int width, int height, int rotation) {}
        });
        remoteView.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);
        remoteView.setVisibility(View.GONE);
        root.addView(remoteView, new FrameLayout.LayoutParams(-1, -1));

        avatarHalo = new View(this);
        avatarHalo.setBackgroundResource(R.drawable.bg_call_avatar_halo);
        root.addView(avatarHalo, new FrameLayout.LayoutParams(dp(196), dp(196), Gravity.CENTER));
        avatar = new ImageView(this);
        avatar.setBackgroundResource(R.drawable.bg_call_avatar);
        avatar.setImageResource(R.drawable.ic_profile);
        avatar.setColorFilter(getColor(R.color.call_text));
        avatar.setPadding(dp(40), dp(40), dp(40), dp(40));
        root.addView(avatar, new FrameLayout.LayoutParams(dp(164), dp(164), Gravity.CENTER));

        var topScrim = new View(this);
        topScrim.setBackgroundResource(R.drawable.bg_call_top_scrim);
        root.addView(topScrim, new FrameLayout.LayoutParams(-1, dp(230), Gravity.TOP));
        var bottomScrim = new View(this);
        bottomScrim.setBackgroundResource(R.drawable.bg_call_bottom_scrim);
        root.addView(bottomScrim, new FrameLayout.LayoutParams(-1, dp(250), Gravity.BOTTOM));

        var header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER);
        var headerParams = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        headerParams.setMargins(dp(24), dp(28), dp(24), 0);
        root.addView(header, headerParams);
        var type = new TextView(this);
        type.setText(video ? R.string.convo_video_call : R.string.convo_voice_call);
        type.setTextColor(getColor(R.color.call_text_secondary));
        type.setTextSize(13);
        type.setLetterSpacing(0.08f);
        type.setGravity(Gravity.CENTER);
        header.addView(type);
        peerName = new TextView(this);
        peerName.setTextColor(getColor(R.color.call_text));
        peerName.setTextSize(29);
        peerName.setMaxLines(1);
        peerName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        peerName.setGravity(Gravity.CENTER);
        peerName.setPadding(0, dp(9), 0, 0);
        peerName.setText(R.string.app_name);
        header.addView(peerName);
        status = new TextView(this);
        status.setTextColor(getColor(R.color.call_text_secondary));
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(6), 0, 0);
        status.setText(R.string.convo_call_connecting);
        header.addView(status);
        duration = new TextView(this);
        duration.setTextColor(getColor(R.color.call_text_secondary));
        duration.setGravity(Gravity.CENTER);
        duration.setTextSize(14);
        duration.setPadding(0, dp(4), 0, 0);
        duration.setVisibility(View.GONE);
        header.addView(duration);

        previewFrame = new FrameLayout(this);
        previewFrame.setBackgroundResource(R.drawable.bg_call_preview);
        previewFrame.setClipToOutline(true);
        var preview = new FrameLayout.LayoutParams(dp(106), dp(144), Gravity.TOP | Gravity.END);
        preview.setMargins(0, dp(156), dp(18), 0);
        root.addView(previewFrame, preview);
        localView = new SurfaceViewRenderer(this);
        localView.init(egl.getEglBaseContext(), null);
        localView.setZOrderMediaOverlay(true);
        localView.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);
        ((FrameLayout) previewFrame).addView(localView, new FrameLayout.LayoutParams(-1, -1));
        previewFrame.setVisibility(View.GONE);

        incomingControls = new LinearLayout(this);
        ((LinearLayout) incomingControls).setGravity(Gravity.CENTER);
        var bottom = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        bottom.setMargins(dp(16), 0, dp(16), dp(34));
        root.addView(incomingControls, bottom);
        addControl((LinearLayout) incomingControls, R.drawable.ic_call_phone_end, R.string.convo_call_decline,
                R.drawable.bg_call_end, v -> finishCall(getString(R.string.convo_call_ended)));
        addControl((LinearLayout) incomingControls, R.drawable.ic_call_phone_answer, R.string.convo_call_accept,
                R.drawable.bg_call_accept, v -> checkPermissions());
        incomingControls.setVisibility(incoming ? View.VISIBLE : View.GONE);

        activeControls = new LinearLayout(this);
        ((LinearLayout) activeControls).setGravity(Gravity.CENTER);
        var activeBottom = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        activeBottom.setMargins(dp(12), 0, dp(12), dp(34));
        root.addView(activeControls, activeBottom);
        var mute = addControl((LinearLayout) activeControls, R.drawable.ic_call_mic, R.string.convo_call_mute,
                R.drawable.bg_call_control, v -> {
            if (audioTrack != null) {
                boolean enabled = !audioTrack.enabled();
                audioTrack.setEnabled(enabled);
                muteButton.setImageResource(enabled ? R.drawable.ic_call_mic : R.drawable.ic_call_mic_off);
                muteButton.setBackgroundResource(enabled ? R.drawable.bg_call_control : R.drawable.bg_call_control_active);
                muteLabel.setText(enabled ? R.string.convo_call_mute : R.string.convo_call_unmute);
                muteButton.setContentDescription(muteLabel.getText());
            }
        });
        muteButton = mute.icon;
        muteLabel = mute.label;
        if (video) {
            var camera = addControl((LinearLayout) activeControls, R.drawable.ic_call_camera,
                    R.string.convo_call_camera_off, R.drawable.bg_call_control, v -> {
            if (videoTrack != null) {
                cameraRequested = !cameraRequested;
                boolean enabled = cameraRequested;
                updateCamera();
                cameraButton.setImageResource(enabled ? R.drawable.ic_call_camera : R.drawable.ic_call_camera_off);
                cameraButton.setBackgroundResource(enabled ? R.drawable.bg_call_control : R.drawable.bg_call_control_active);
                cameraLabel.setText(enabled ? R.string.convo_call_camera_off : R.string.convo_call_camera_on);
                cameraButton.setContentDescription(cameraLabel.getText());
            }
        });
            cameraButton = camera.icon;
            cameraLabel = camera.label;
            addControl((LinearLayout) activeControls, R.drawable.ic_call_flip, R.string.convo_call_flip,
                    R.drawable.bg_call_control, v -> { if (capturer != null) capturer.switchCamera(null); });
        } else {
            var speaker = addControl((LinearLayout) activeControls, R.drawable.ic_call_speaker,
                    R.string.convo_call_speaker_on, R.drawable.bg_call_control, v -> {
                if (audioManager != null) {
                    boolean enabled = !audioManager.isSpeakerphoneOn();
                    audioManager.setSpeakerphoneOn(enabled);
                    speakerButton.setBackgroundResource(enabled ? R.drawable.bg_call_control_active : R.drawable.bg_call_control);
                    speakerLabel.setText(enabled ? R.string.convo_call_speaker_off : R.string.convo_call_speaker_on);
                    speakerButton.setContentDescription(speakerLabel.getText());
                }
            });
            speakerButton = speaker.icon;
            speakerLabel = speaker.label;
        }
        addControl((LinearLayout) activeControls, R.drawable.ic_call_phone_end, R.string.convo_call_end,
                R.drawable.bg_call_end, v -> finishCall(getString(R.string.convo_call_ended)));
        activeControls.setVisibility(incoming ? View.GONE : View.VISIBLE);
        setContentView(root);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private record Control(ImageView icon, TextView label) {}

    private Control addControl(LinearLayout parent, int iconId, int labelId, int backgroundId,
                               View.OnClickListener listener) {
        var column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        parent.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        var icon = new ImageView(this);
        icon.setImageResource(iconId);
        icon.setBackgroundResource(backgroundId);
        icon.setPadding(dp(18), dp(18), dp(18), dp(18));
        icon.setContentDescription(getString(labelId));
        icon.setOnClickListener(listener);
        icon.setFocusable(true);
        column.addView(icon, new LinearLayout.LayoutParams(dp(64), dp(64)));
        var label = new TextView(this);
        label.setText(labelId);
        label.setTextColor(getColor(R.color.call_text));
        label.setTextSize(12);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        var labelParams = new LinearLayout.LayoutParams(-1, -2);
        labelParams.topMargin = dp(10);
        column.addView(label, labelParams);
        return new Control(icon, label);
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
        showInCallControls();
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

    void showInCallControls() {
        incomingControls.setVisibility(View.GONE);
        activeControls.setVisibility(View.VISIBLE);
        status.setText(R.string.convo_call_connecting);
    }

    private void setupPeer(JSONObject ice) {
        if (closed) return;
        startForegroundService(new Intent(this, CallService.class).putExtra(CALL_ID, callId)
                .putExtra(KIND, video ? "VIDEO" : "AUDIO"));
        foregroundStarted = true;
        getSystemService(NotificationManager.class).cancel(callId.hashCode());
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        previousAudioMode = audioManager.getMode();
        previousSpeakerphone = audioManager.isSpeakerphoneOn();
        audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
        audioManager.setSpeakerphoneOn(video);
        if (video) previewFrame.setVisibility(View.VISIBLE);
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
                        reconnecting = false;
                        restartInFlight = false;
                        main.removeCallbacks(restartMedia);
                        main.removeCallbacks(reconnectDeadline);
                        showConnectionStatus();
                        if (connectedAt == 0) {
                            connectedAt = android.os.SystemClock.elapsedRealtime();
                            main.removeCallbacks(unanswered);
                            timer.run();
                            if (video) sampleQuality.run();
                        }
                    } else if (connectedAt != 0 && (state == PeerConnection.IceConnectionState.DISCONNECTED
                            || state == PeerConnection.IceConnectionState.FAILED)) {
                        if (!reconnecting) {
                            reconnecting = true;
                            showConnectionStatus();
                            main.postDelayed(restartMedia, 2_000);
                            main.postDelayed(reconnectDeadline, 30_000);
                        }
                    } else if (state == PeerConnection.IceConnectionState.FAILED
                            || state == PeerConnection.IceConnectionState.CLOSED) {
                        finishCall(getString(R.string.convo_call_connection_failed));
                    } else if (!reconnecting) status.setText(R.string.convo_call_connecting);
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
                if (receiver.track() instanceof VideoTrack track) main.post(() -> {
                    if (closed) return;
                    remoteVideoAvailable = true;
                    updateRemoteVideo();
                    track.addSink(remoteView);
                });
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
                } else if ("ICE_RESTART".equals(row.getString("type")) && !incoming && connectedAt != 0) {
                    restartIce();
                } else if ("VIDEO_MODE".equals(row.getString("type")) && video) {
                    remoteAudioOnly = "AUDIO".equals(value);
                    updateCamera();
                    updateRemoteVideo();
                    showConnectionStatus();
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

    private void restartIce() {
        if (restartInFlight || peer.signalingState() != PeerConnection.SignalingState.STABLE) return;
        restartInFlight = true;
        remoteSet = false;
        if (!reconnecting) {
            reconnecting = true;
            showConnectionStatus();
            main.postDelayed(reconnectDeadline, 30_000);
        }
        peer.restartIce();
        peer.createOffer(sdpObserver(description -> setLocal(description, "OFFER")), new MediaConstraints());
    }

    private void updateCamera() {
        if (videoTrack == null) return;
        boolean enabled = cameraRequested && !remoteAudioOnly && qualityLevel != CallVideoQuality.Level.AUDIO_ONLY;
        videoTrack.setEnabled(enabled);
        previewFrame.setVisibility(enabled ? View.VISIBLE : View.GONE);
    }

    private void updateRemoteVideo() {
        boolean visible = remoteVideoAvailable && !remoteAudioOnly && qualityLevel != CallVideoQuality.Level.AUDIO_ONLY;
        remoteView.setVisibility(visible ? View.VISIBLE : View.GONE);
        avatar.setVisibility(visible ? View.GONE : View.VISIBLE);
        avatarHalo.setVisibility(visible ? View.GONE : View.VISIBLE);
    }

    private void showConnectionStatus() {
        if (reconnecting) status.setText(R.string.convo_call_reconnecting);
        else if (remoteAudioOnly || qualityLevel == CallVideoQuality.Level.AUDIO_ONLY) {
            status.setText(R.string.convo_call_audio_only_network);
        } else status.setText(R.string.convo_call_connected);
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
            @Override public void onCreateSuccess(SessionDescription description) {
                main.post(() -> { if (!closed) success.accept(description); });
            }
            @Override public void onSetSuccess() {
                main.post(() -> { if (!closed) success.accept(null); });
            }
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
                            if (url != null && !url.isEmpty()) {
                                avatar.clearColorFilter();
                                avatar.setPadding(0, 0, 0, 0);
                                Glide.with(this).load(url).circleCrop().into(avatar);
                            }
                        });
            }
            String state = snapshot.getString("state");
            if ("DECLINED".equals(state) || "ENDED".equals(state) || "MISSED".equals(state)) {
                finishCall(getString(R.string.convo_call_ended));
            } else if ("ACTIVE".equals(state)) {
                if (connectedAt == 0) status.setText(R.string.convo_call_connecting);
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
        main.removeCallbacks(unanswered);
        main.removeCallbacks(timer);
        main.removeCallbacks(heartbeat);
        main.removeCallbacks(sampleQuality);
        main.removeCallbacks(restartMedia);
        main.removeCallbacks(reconnectDeadline);
        status.setText(reason);
        if (callId != null) worker.execute(() -> {
            try { CallApi.action(incoming && !accepted ? "decline" : "end", callId); }
            catch (Exception ignored) {}
        });
        if (foregroundStarted) stopService(new Intent(this, CallService.class));
        finish();
    }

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
