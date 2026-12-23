package vn.edu.lwd7071.androidfinalproject.ui.call

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import io.livekit.android.LiveKit
import io.livekit.android.RoomOptions
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.participant.ConnectionQuality
import io.livekit.android.room.participant.Participant
import io.livekit.android.room.track.RemoteTrackPublication
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import livekit.org.webrtc.RendererCommon
import vn.edu.lwd7071.androidfinalproject.BuildConfig
import vn.edu.lwd7071.androidfinalproject.R

class GroupCallActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mediaChanges = Mutex()
    private lateinit var conversationId: String
    private var callId: String? = null
    private var room: Room? = null
    private var permissionPending = false
    private var joining = false
    private var foreground = false
    private var microphone = true
    private var camera = true
    private var audioOnly = false
    private var reconnecting = false
    private lateinit var callType: TextView
    private lateinit var titleView: TextView
    private lateinit var status: TextView
    private lateinit var stage: FrameLayout
    private lateinit var waiting: View
    private lateinit var grid: LinearLayout
    private lateinit var controls: LinearLayout
    private var sideControls = false
    private val tiles = linkedMapOf<Participant.Sid, Tile>()
    private var displayedTiles = emptyList<Tile>()
    private var displayedColumns = 0
    private val authListener = FirebaseAuth.AuthStateListener { auth ->
        if (auth.currentUser == null) finish()
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionPending = false
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            camera = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            join()
        } else {
            fail(R.string.convo_call_permission_denied)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val group = intent.getStringExtra(CallActivity.CONVERSATION_ID)
        if (!BuildConfig.GROUP_VIDEO_CALLS || group == null) {
            finish()
            return
        }
        conversationId = group
        callId = intent.getStringExtra(CallActivity.CALL_ID)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildScreen()
        FirebaseAuth.getInstance().addAuthStateListener(authListener)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = finish()
        })
        val invitation = callId
        if (invitation == null || intent.getBooleanExtra(CallActivity.ACCEPT, false)) {
            requestPermissions()
        } else {
            status.setText(R.string.convo_call_incoming)
            getSystemService(NotificationManager::class.java).cancel(invitation.hashCode())
            scope.launch {
                val details = request("groupInvite", invitation) ?: return@launch
                showTitle(details.optString("title"))
                control(R.drawable.ic_call_phone_end, R.string.convo_call_decline, R.drawable.bg_call_end) {
                    sendAfterClose("groupDecline", invitation)
                    finish()
                }
                control(R.drawable.ic_call_phone_answer, R.string.convo_call_accept, R.drawable.bg_call_accept) {
                    requestPermissions()
                }
                delay(details.getLong("remainingMs").coerceAtLeast(0))
                if (!joining) finish()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getStringExtra(CallActivity.CALL_ID) == callId &&
            intent.getBooleanExtra(CallActivity.ACCEPT, false)) requestPermissions()
    }

    private fun requestPermissions() {
        if (joining || permissionPending) return
        permissionPending = true
        permissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA))
    }

    private fun join() {
        if (joining) return
        joining = true
        controls.removeAllViews()
        control(R.drawable.ic_call_phone_end, R.string.convo_call_end, R.drawable.bg_call_end) { finish() }
        status.setText(R.string.convo_call_connecting)
        scope.launch {
            val credentials = request("groupJoin", callId) ?: return@launch
            val joinedId = credentials.getString("callId")
            callId = joinedId
            CallSession.trackGroup(joinedId, conversationId)
            getSystemService(NotificationManager::class.java).cancel(joinedId.hashCode())
            showTitle(credentials.optString("title"))
            val service = Intent(this@GroupCallActivity, CallService::class.java)
                .putExtra(CallActivity.CALL_ID, joinedId)
                .putExtra(CallActivity.CONVERSATION_ID, conversationId)
                .putExtra(CallActivity.KIND, if (camera) "VIDEO" else "AUDIO")
            try {
                startForegroundService(service)
                foreground = true
                val active = LiveKit.create(applicationContext, RoomOptions(adaptiveStream = true, dynacast = true))
                room = active
                launch { active.events.collect { handleEvent(active, it) } }
                active.connect(credentials.getString("url"), credentials.getString("token"))
                if (!active.localParticipant.setMicrophoneEnabled(microphone)) {
                    fail(R.string.convo_call_permission_denied)
                    return@launch
                }
                if (camera && !active.localParticipant.setCameraEnabled(true)) camera = false
                buildCallControls(active)
                refreshTiles(active)
                renderStatus()
                while (true) {
                    delay(25_000)
                    try {
                        withContext(Dispatchers.IO) { CallApi.group("groupHeartbeat", conversationId, joinedId) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (error.message in setOf("EXPIRED", "NOT_PARTICIPANT", "UNAUTHENTICATED")) {
                            fail(R.string.convo_call_ended)
                            break
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                fail(R.string.convo_call_connection_failed)
            }
        }
    }

    private suspend fun request(action: String, id: String?) = try {
        withContext(NonCancellable) {
            val response = withContext(Dispatchers.IO) { CallApi.group(action, conversationId, id) }
            if (isFinishing || isDestroyed) {
                if (action == "groupJoin") sendAfterClose("groupLeave", response.getString("callId"))
                null
            } else {
                response
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        fail(when (error.message) {
            "GROUP_CALL_FULL" -> R.string.convo_group_call_full
            "EXPIRED" -> R.string.convo_call_missed
            "GROUP_CALL_UNAVAILABLE" -> R.string.convo_group_call_unavailable
            else -> R.string.convo_call_connection_failed
        })
        null
    }

    private fun buildCallControls(active: Room) {
        controls.removeAllViews()
        control(R.drawable.ic_call_mic, R.string.convo_call_mute) {
            val toggle = this
            scope.launch {
                mediaChanges.withLock {
                    if (active.localParticipant.setMicrophoneEnabled(!microphone)) microphone = !microphone
                    toggle.update(
                        if (microphone) R.drawable.ic_call_mic else R.drawable.ic_call_mic_off,
                        if (microphone) R.string.convo_call_mute else R.string.convo_call_unmute,
                        selected = !microphone
                    )
                }
            }
        }
        val cameraIcon = if (camera) R.drawable.ic_call_camera else R.drawable.ic_call_camera_off
        val cameraLabel = if (camera) R.string.convo_call_camera_off else R.string.convo_call_camera_on
        val cameraToggle = control(cameraIcon, cameraLabel) {
            val toggle = this
            scope.launch {
                mediaChanges.withLock {
                    if (audioOnly) camera = !camera
                    else if (active.localParticipant.setCameraEnabled(!camera)) camera = !camera
                    toggle.update(
                        if (camera) R.drawable.ic_call_camera else R.drawable.ic_call_camera_off,
                        if (camera) R.string.convo_call_camera_off else R.string.convo_call_camera_on,
                        selected = !camera
                    )
                    refreshTiles(active)
                }
            }
        }
        cameraToggle.update(cameraIcon, cameraLabel, selected = !camera)
        cameraToggle.setEnabled(checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        control(R.drawable.ic_call_phone_end, R.string.convo_call_end, R.drawable.bg_call_end) { finish() }
    }

    private suspend fun handleEvent(active: Room, event: RoomEvent) {
        when (event) {
            is RoomEvent.Reconnecting -> { reconnecting = true; renderStatus() }
            is RoomEvent.Reconnected -> { reconnecting = false; renderStatus(); refreshTiles(active) }
            is RoomEvent.Disconnected -> fail(R.string.convo_call_ended)
            is RoomEvent.ConnectionQualityChanged -> if (event.participant == active.localParticipant) {
                val weak = event.quality == ConnectionQuality.POOR || event.quality == ConnectionQuality.LOST
                val good = event.quality == ConnectionQuality.GOOD || event.quality == ConnectionQuality.EXCELLENT
                if (weak || good) scheduleQualityCheck(active, weak)
            }
            is RoomEvent.ParticipantConnected, is RoomEvent.ParticipantDisconnected,
            is RoomEvent.TrackPublished, is RoomEvent.TrackUnpublished,
            is RoomEvent.TrackSubscribed, is RoomEvent.TrackUnsubscribed,
            is RoomEvent.TrackMuted, is RoomEvent.TrackUnmuted,
            is RoomEvent.ActiveSpeakersChanged -> refreshTiles(active)
            else -> Unit
        }
    }

    private var qualityCheck: kotlinx.coroutines.Job? = null
    private var pendingWeak: Boolean? = null
    private fun scheduleQualityCheck(active: Room, weak: Boolean) {
        if (pendingWeak == weak) return
        qualityCheck?.cancel()
        pendingWeak = weak
        qualityCheck = scope.launch {
            delay(if (weak) 6_000 else 12_000)
            pendingWeak = null
            if (audioOnly == weak) return@launch
            mediaChanges.withLock {
                audioOnly = weak
                val enableCamera = camera && !audioOnly
                active.localParticipant.setCameraEnabled(enableCamera)
                renderStatus()
                refreshTiles(active)
            }
        }
    }

    private fun renderStatus() {
        val state = getString(when {
            reconnecting -> R.string.convo_call_reconnecting
            audioOnly -> R.string.convo_call_audio_only_network
            else -> R.string.convo_call_connected
        })
        val count = tiles.size
        val label = if (count == 0) state else getString(
            R.string.convo_group_call_status, state,
            resources.getQuantityString(R.plurals.convo_group_call_participants, count, count)
        )
        if (status.text.toString() != label) status.text = label
    }

    private fun refreshTiles(active: Room) {
        val participants = listOf(active.localParticipant) + active.remoteParticipants.values
        val existing = participants.mapTo(hashSetOf()) { it.sid }
        tiles.keys.filterNot(existing::contains).forEach { tiles.remove(it)?.release() }
        val speakers = active.activeSpeakers.mapTo(hashSetOf()) { it.sid }
        participants.forEach { participant ->
            val publication = participant.getTrackPublication(Track.Source.CAMERA)
            if (publication is RemoteTrackPublication) publication.setEnabled(!audioOnly)
            val tile = tiles.getOrPut(participant.sid) { Tile(active, participant === active.localParticipant) }
            tile.update(
                participant.name?.takeUnless { it.isBlank() } ?: getString(
                    if (participant === active.localParticipant) R.string.convo_group_call_you else R.string.convo_group_call_member),
                publication?.track.takeIf { !audioOnly && publication?.muted == false } as? VideoTrack,
                participant.sid in speakers
            )
        }
        layoutTiles()
        renderStatus()
    }

    private fun layoutTiles() {
        val participants = tiles.values.toList()
        val wide = sideControls || stage.width >= dp(560) ||
            (stage.width >= dp(400) && stage.width > stage.height * 2)
        val columns = when {
            wide -> participants.size.coerceIn(1, 4)
            participants.size > 2 -> 2
            else -> 1
        }
        if (displayedTiles == participants && displayedColumns == columns) return
        displayedTiles = participants
        displayedColumns = columns
        waiting.visibility = if (participants.isEmpty()) View.VISIBLE else View.GONE
        participants.forEach { (it.view.parent as? LinearLayout)?.removeView(it.view) }
        grid.removeAllViews()
        participants.chunked(columns).forEach { row ->
            val line = LinearLayout(this)
            grid.addView(line, LinearLayout.LayoutParams(-1, 0, 1f))
            val sideWeight = (columns - row.size) / 2f
            if (sideWeight > 0) line.addView(View(this), LinearLayout.LayoutParams(0, 1, sideWeight))
            row.forEach { tile ->
                line.addView(tile.view, LinearLayout.LayoutParams(0, -1, 1f).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                })
            }
            if (sideWeight > 0) line.addView(View(this), LinearLayout.LayoutParams(0, 1, sideWeight))
        }
    }

    private inner class Tile(active: Room, isLocal: Boolean) {
        val view = FrameLayout(this@GroupCallActivity)
        private val corners = dp(16).toFloat()
        private val surface = GradientDrawable().apply {
            cornerRadius = corners
            setColor(getColor(R.color.call_surface))
        }
        private val outline = GradientDrawable().apply {
            cornerRadius = corners
            setColor(Color.TRANSPARENT)
        }
        private val renderer = TextureViewRenderer(this@GroupCallActivity)
        private val avatar = avatar(R.drawable.ic_profile, 10)
        private val label = text(13f).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        private val speaker = ImageView(this@GroupCallActivity).apply {
            setImageResource(R.drawable.ic_call_mic)
            visibility = View.GONE
        }
        private var track: VideoTrack? = null

        init {
            view.background = surface
            view.foreground = outline
            view.clipToOutline = true
            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            ViewCompat.setScreenReaderFocusable(view, true)
            view.addView(avatar, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))
            active.initVideoRenderer(renderer)
            renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            renderer.setMirror(isLocal)
            renderer.visibility = View.INVISIBLE
            renderer.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            view.addView(renderer, FrameLayout.LayoutParams(-1, -1))
            val caption = LinearLayout(this@GroupCallActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(14), dp(10), dp(8))
                setBackgroundResource(R.drawable.bg_call_bottom_scrim)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            caption.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
            caption.addView(speaker, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(4) })
            view.addView(caption, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        }

        fun update(name: String, video: VideoTrack?, speaking: Boolean) {
            if (label.text != name) label.text = name
            val visibility = if (speaking) View.VISIBLE else View.GONE
            if (speaker.visibility != visibility) {
                speaker.visibility = visibility
                outline.setStroke(dp(if (speaking) 3 else 0), getColor(R.color.call_surface_active))
            }
            val description = if (speaking) getString(R.string.convo_group_call_speaking, name) else name
            if (view.contentDescription != description) view.contentDescription = description
            if (track === video) return
            track?.removeRenderer(renderer)
            track = video
            avatar.visibility = if (video == null) View.VISIBLE else View.INVISIBLE
            renderer.visibility = if (video == null) View.INVISIBLE else View.VISIBLE
            video?.addRenderer(renderer)
        }

        fun release() {
            track?.removeRenderer(renderer)
            renderer.release()
        }
    }

    private fun buildScreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundResource(R.drawable.bg_call_backdrop)
        }
        ViewCompat.setOnApplyWindowInsetsListener(page) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left + dp(12), bars.top + dp(8), bars.right + dp(12), bars.bottom + dp(12))
            insets
        }
        callType = text(13f, R.color.call_text_secondary).apply {
            setText(R.string.convo_group_video_call)
            letterSpacing = 0.08f
            visibility = View.GONE
        }
        titleView = text(29f).apply {
            setText(R.string.convo_group_video_call)
            setPadding(dp(4), dp(4), dp(4), 0)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            ViewCompat.setAccessibilityHeading(this, true)
        }
        status = text(15f, R.color.call_text_secondary).apply {
            setText(R.string.convo_call_connecting)
            setPadding(dp(4), dp(4), dp(4), 0)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        stage = FrameLayout(this)
        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        waiting = FrameLayout(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            setBackgroundResource(R.drawable.bg_call_avatar_halo)
            addView(avatar(R.drawable.ic_call_camera, 24),
                FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER))
        }
        stage.addView(waiting, FrameLayout.LayoutParams(dp(120), dp(120), Gravity.CENTER))
        stage.addView(grid, FrameLayout.LayoutParams(-1, -1))
        stage.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> layoutTiles() }
        controls = LinearLayout(this).apply { gravity = Gravity.CENTER }
        controls.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitControlLabels() }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(stage, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(12) })
            addView(controls, LinearLayout.LayoutParams(-1, -2))
        }
        page.addView(callType, LinearLayout.LayoutParams(-1, -2))
        page.addView(titleView, LinearLayout.LayoutParams(-1, -2))
        page.addView(status, LinearLayout.LayoutParams(-1, -2))
        page.addView(body, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })
        page.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            val contentWidth = view.width - view.paddingLeft - view.paddingRight
            val side = view.width > view.height && contentWidth >= dp(500)
            if (side != sideControls) {
                sideControls = side
                body.orientation = if (side) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                titleView.textSize = if (side) 24f else 29f
                stage.layoutParams = if (side) {
                    LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(8) }
                } else {
                    LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(12) }
                }
                controls.orientation = if (side) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                controls.layoutParams = LinearLayout.LayoutParams(-1, if (side) -1 else -2)
                for (index in 0 until controls.childCount) {
                    (controls.getChildAt(index).tag as Control).arrange()
                }
                controls.post { fitControlLabels() }
            }
            val width = minOf(contentWidth, dp(if (sideControls) 104 else 312))
            if (width > 0 && controls.layoutParams.width != width) {
                controls.layoutParams = controls.layoutParams.apply { this.width = width }
            }
        }
        setContentView(page)
        ViewCompat.requestApplyInsets(page)
    }

    private fun showTitle(title: String) {
        val fallback = getString(R.string.convo_group_video_call)
        titleView.text = title.ifBlank { fallback }
        callType.visibility = if (titleView.text == fallback) View.GONE else View.VISIBLE
    }

    private fun fitControlLabels() {
        val count = controls.childCount
        if (!sideControls || count == 0 || controls.height == 0) return
        val slotHeight = controls.height / count
        for (index in 0 until count) {
            (controls.getChildAt(index).tag as Control).fitLabel(slotHeight)
        }
    }

    private inner class Control(private val background: Int) {
        val view = LinearLayout(this@GroupCallActivity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val button = ImageButton(this@GroupCallActivity).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            isFocusable = true
        }
        private val label = text(12f).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        init {
            view.tag = this
            view.addView(button, LinearLayout.LayoutParams(dp(64), dp(64)))
            view.addView(label, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }

        fun arrange() {
            view.layoutParams = if (sideControls) {
                LinearLayout.LayoutParams(-1, 0, 1f)
            } else LinearLayout.LayoutParams(0, -2, 1f)
            view.gravity = if (sideControls) Gravity.CENTER else Gravity.CENTER_HORIZONTAL
            val buttonSize = dp(if (sideControls) 48 else 64)
            button.layoutParams = LinearLayout.LayoutParams(buttonSize, buttonSize)
            label.maxLines = if (sideControls) 1 else 2
            label.visibility = View.VISIBLE
            label.layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(if (sideControls) 4 else 8)
            }
        }

        fun fitLabel(slotHeight: Int) {
            // Keep the button and its TalkBack label available in very short or large-text layouts.
            label.visibility = if (slotHeight >= dp(54) + label.lineHeight) View.VISIBLE else View.GONE
        }

        fun update(icon: Int, title: Int, selected: Boolean = false) {
            button.setImageResource(icon)
            button.setBackgroundResource(if (selected) R.drawable.bg_call_control_active else background)
            button.isSelected = selected
            label.setText(title)
            button.contentDescription = label.text
        }

        fun setEnabled(enabled: Boolean) {
            button.isEnabled = enabled
            view.alpha = if (enabled) 1f else 0.48f
        }
    }

    private fun control(
        icon: Int,
        label: Int,
        background: Int = R.drawable.bg_call_control,
        tap: Control.() -> Unit
    ) = Control(background).apply {
        update(icon, label)
        button.setOnClickListener { tap() }
        arrange()
        controls.addView(view)
        controls.post { fitControlLabels() }
    }

    private fun avatar(icon: Int, padding: Int) = ImageView(this).apply {
        setImageResource(icon)
        setColorFilter(getColor(R.color.call_text))
        setBackgroundResource(R.drawable.bg_call_avatar)
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun text(size: Float, color: Int = R.color.call_text) = TextView(this).apply {
        textSize = size
        setTextColor(getColor(color))
        gravity = Gravity.CENTER
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value + .5f).toInt()

    private fun fail(message: Int) {
        if (!isFinishing) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun sendAfterClose(action: String, id: String) {
        val group = conversationId
        Thread({
            try { CallApi.group(action, group, id) } catch (_: Exception) { }
        }, "ConvoGroupCallCleanup").start()
    }

    override fun onDestroy() {
        FirebaseAuth.getInstance().removeAuthStateListener(authListener)
        scope.cancel()
        tiles.values.forEach { it.release() }
        room?.disconnect()
        room?.release()
        if (foreground) stopService(Intent(this, CallService::class.java))
        val id = callId
        if (id != null && joining) {
            CallSession.clear(id)
            sendAfterClose("groupLeave", id)
        }
        super.onDestroy()
    }
}
