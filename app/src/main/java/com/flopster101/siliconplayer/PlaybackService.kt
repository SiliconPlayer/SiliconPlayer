package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.corePreferences

import android.app.Notification
import android.app.NotificationChannel
import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.net.wifi.WifiManager
import android.view.KeyEvent
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaybackService : Service() {
    private val prefs by lazy {
        corePreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val notificationManager by lazy {
        NotificationManagerCompat.from(this)
    }
    private val audioManager by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private val powerManager by lazy { getSystemService(Context.POWER_SERVICE) as PowerManager }
    private val wifiManager by lazy { applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager }
    private val smbWifiLock by lazy {
        @Suppress("DEPRECATION")
        wifiManager.createWifiLock(
            WifiManager.WIFI_MODE_FULL_HIGH_PERF,
            "SiliconPlayer:NetworkPlayback"
        ).apply {
            setReferenceCounted(false)
        }
    }

    private val wakeLock by lazy {
        powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SiliconPlayer:Playback").apply {
            setReferenceCounted(false)
        }
    }

    private var mediaSession: MediaSession? = null
    private var audioFocusRequest: AudioFocusRequest? = null // For Android O+
    private var audioFocusHeld = false
    private var resumeOnFocusGain = false
    private var isDucked = false
    private var originalMasterVolume = 0f
    private var isForegroundNotificationShown = false
    private var currentAudioEffectSessionId = -1
    private var attachedAudioEffect: AudioEffect? = null

    private fun openAudioEffectControlSession(sessionId: Int) {
        if (sessionId <= 0 || sessionId == currentAudioEffectSessionId) return
        if (currentAudioEffectSessionId > 0) {
            closeAudioEffectControlSession(currentAudioEffectSessionId)
        }
        currentAudioEffectSessionId = sessionId
        try {
            val intent = Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioAttributes.CONTENT_TYPE_MUSIC)
            }
            sendBroadcast(intent)
        } catch (ignored: Exception) {}

        try {
            attachedAudioEffect?.release()
            attachedAudioEffect = android.media.audiofx.Equalizer(0, sessionId).apply {
                enabled = true
            }
        } catch (e: Exception) {
            try {
                attachedAudioEffect = android.media.audiofx.Virtualizer(0, sessionId).apply {
                    enabled = true
                }
            } catch (ignored: Exception) {}
        }
    }

    private fun closeAudioEffectControlSession(sessionId: Int = currentAudioEffectSessionId) {
        if (sessionId <= 0) return
        if (sessionId == currentAudioEffectSessionId) {
            currentAudioEffectSessionId = -1
        }
        try {
            attachedAudioEffect?.apply {
                enabled = false
                release()
            }
        } catch (ignored: Exception) {}
        attachedAudioEffect = null
        try {
            val intent = Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            }
            sendBroadcast(intent)
        } catch (ignored: Exception) {}
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (!prefs.getBoolean(PREF_AUDIO_FOCUS_INTERRUPT, true)) return@OnAudioFocusChangeListener
        val enableDucking = prefs.getBoolean(PREF_AUDIO_DUCKING, true)

        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                unduckAudio()
                pausePlayback(abandonFocus = true)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                resumeOnFocusGain = true
                unduckAudio()
                pausePlayback(abandonFocus = false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (enableDucking) {
                    // Duck audio instead of pausing
                    duckAudio()
                    resumeOnFocusGain = false
                } else {
                    // Pause as before
                    resumeOnFocusGain = true
                    pausePlayback(abandonFocus = false)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                unduckAudio()
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    playPlayback()
                }
            }
        }
    }

    private var currentPath: String? = null
    private var currentRequestUrl: String? = null
    private var currentTitle: String = "No track selected"
    private var currentArtist: String = "Silicon Player"
    private var currentArtwork: Bitmap? = null
    private var currentArtworkKey: String? = null
    private var cachedFallbackIconBitmap: Bitmap? = null
    private var currentPreferredRepeatMode: RepeatMode = RepeatMode.None
    private var currentRepeatMode: RepeatMode = RepeatMode.None
    private var currentRepeatModeCapabilitiesFlags: Int = REPEAT_CAP_ALL
    private var currentPlaybackCapabilitiesFlags: Int =
        PLAYBACK_CAP_SEEK or PLAYBACK_CAP_RELIABLE_DURATION or PLAYBACK_CAP_LIVE_REPEAT_MODE
    private var durationSeconds: Double = 0.0
    private var positionSeconds: Double = 0.0
    private var isPlaying: Boolean = false
    // Pause takes effect at press time, but the native fade clears
    // isEnginePlaying seconds later; while set, engine-true must not resurrect.
    private var pauseSettling = false
    private var pauseSettleDeadlineMs = 0L
    private var lastResumeRequestMs = 0L
    private var durationRefreshCountdown = 0
    private var lastNotificationPath: String? = null
    private var lastNotificationTitle: String? = null
    private var lastNotificationArtist: String? = null
    private var lastNotificationArtworkKey: String? = null
    private var lastNotificationDurationBucket: Int = Int.MIN_VALUE
    private var lastNotificationPositionBucket: Int = Int.MIN_VALUE
    private var lastNotificationIsPlaying: Boolean? = null
    private var lastNotificationRepeatSignature: String? = null
    private var lastMediaSessionPlaybackPositionBucket: Int = Int.MIN_VALUE
    private var lastMediaSessionPlaybackIsPlaying: Boolean? = null
    private var lastMediaSessionPlaybackDurationBucket: Int = Int.MIN_VALUE
    private var lastMediaSessionRepeatSignature: String? = null
    private var lastMediaSessionMetadataPath: String? = null
    private var lastMediaSessionMetadataTitle: String? = null
    private var lastMediaSessionMetadataArtist: String? = null
    private var lastMediaSessionMetadataArtworkKey: String? = null
    private var lastMediaSessionMetadataDurationBucket: Int = Int.MIN_VALUE
    private var lastPersistedResumeSourceId: String? = null
    private var lastPersistedResumePositionBucket: Int = Int.MIN_VALUE
    private var lastPersistedResumeDurationBucket: Int = Int.MIN_VALUE
    private var lastPersistedResumeIsPlaying: Boolean? = null
    private var lastPersistedResumeTitle: String? = null
    private var lastPersistedResumeArtist: String? = null
    private var lastPersistedResumePlaybackCaps: Int = Int.MIN_VALUE
    private var lastPersistedResumeRepeatCaps: Int = Int.MIN_VALUE
    private var hasPersistedResumeCheckpoint: Boolean = false

    private val handler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pendingSyncIntent: Intent? = null
    private val syncDeliveryRunnable = Runnable { deliverPendingSync() }
    private val mediaSessionSyncRunnable = Runnable {
        updateMediaSessionState()
        pushNotification()
    }
    private var artworkLoadGeneration = 0L
    private var artworkRetryKey: String? = null
    private var artworkRetryAttempts = 0
    private val ticker = object : Runnable {
        override fun run() {
            val self = this
            if (currentPath != null) {
                serviceScope.launch {
                    val deviceInteractive = powerManager.isInteractive
                    val trackLoaded = currentPath != null
                    val snapshot = withContext(Dispatchers.PlaybackIo) {
                        val seekInProgress = trackLoaded && NativeBridge.isSeekInProgress()
                        var pos = positionSeconds
                        var dur = durationSeconds
                        if (!seekInProgress && trackLoaded) {
                            pos = NativeBridge.getPosition()
                            if (durationRefreshCountdown <= 0) {
                                dur = NativeBridge.getDuration()
                            }
                        }
                        val enginePlaying = if (trackLoaded) NativeBridge.isEnginePlaying() else false
                        val playbackCapabilities = if (trackLoaded) NativeBridge.getPlaybackCapabilities() else 0
                        val repeatCapabilities = if (trackLoaded) NativeBridge.getRepeatModeCapabilities() else REPEAT_CAP_ALL
                        val sampleRate = if (trackLoaded) NativeBridge.getTrackSampleRate() else 0
                        TickerSnapshot(
                            seekInProgress = seekInProgress,
                            positionSeconds = pos,
                            durationSeconds = dur,
                            isEnginePlaying = enginePlaying,
                            playbackCapabilities = playbackCapabilities,
                            repeatCapabilities = repeatCapabilities,
                            sampleRate = sampleRate
                        )
                    }

                    if (!snapshot.seekInProgress && trackLoaded) {
                        positionSeconds = snapshot.positionSeconds
                        if (durationRefreshCountdown <= 0) {
                            durationSeconds = snapshot.durationSeconds
                            durationRefreshCountdown = nextDurationRefreshCountdown(
                                isPlaying = snapshot.isEnginePlaying,
                                deviceInteractive = deviceInteractive
                            )
                        } else {
                            durationRefreshCountdown -= 1
                        }
                    }
                    val enginePlaying = snapshot.isEnginePlaying
                    val wasTickerPlaying = isPlaying
                    if (!enginePlaying) {
                        pauseSettling = false
                        isPlaying = false
                    } else if (!pauseSettling || SystemClock.uptimeMillis() >= pauseSettleDeadlineMs) {
                        pauseSettling = false
                        isPlaying = true
                    }
                    if (!isPlaying && wasTickerPlaying) {
                        abandonAudioFocus()
                        resumeOnFocusGain = false
                        releaseWakeLock()
                    }
                    // Else: pause still settling; keep the pressed state.
                    if (isPlaying) {
                        if (currentAudioEffectSessionId <= 0) {
                            val sid = NativeBridge.getAudioSessionId()
                            if (sid > 0) {
                                openAudioEffectControlSession(sid)
                            }
                        }
                    }
                    persistResumeCheckpointIfNeeded(
                        force = false,
                        playbackCapabilities = snapshot.playbackCapabilities,
                        repeatCapabilities = snapshot.repeatCapabilities,
                        sampleRate = snapshot.sampleRate
                    )
                    updateMediaSessionState()
                    pushNotification()
                    val delayMs = nextTickerDelayMs(
                        seekInProgress = snapshot.seekInProgress,
                        isPlaying = isPlaying,
                        deviceInteractive = deviceInteractive
                    )
                    handler.postDelayed(self, delayMs)
                }
            }
        }
    }

    private data class TickerSnapshot(
        val seekInProgress: Boolean,
        val positionSeconds: Double,
        val durationSeconds: Double,
        val isEnginePlaying: Boolean,
        val playbackCapabilities: Int,
        val repeatCapabilities: Int,
        val sampleRate: Int
    )

    private fun nextDurationRefreshCountdown(
        isPlaying: Boolean,
        deviceInteractive: Boolean
    ): Int {
        return when {
            isPlaying && deviceInteractive -> 5
            isPlaying -> 12
            deviceInteractive -> 2
            else -> 4
        }
    }

    private fun nextTickerDelayMs(
        seekInProgress: Boolean,
        isPlaying: Boolean,
        deviceInteractive: Boolean
    ): Long {
        return when {
            seekInProgress && deviceInteractive -> 180L
            seekInProgress -> 320L
            isPlaying && deviceInteractive -> 400L
            isPlaying -> 1200L
            deviceInteractive -> 900L
            else -> 2200L
        }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
            if (!prefs.getBoolean(PREF_PAUSE_ON_DISCONNECT, true)) return
            if (!isPlaying) return
            pausePlayback()
        }
    }

    private val audioDeviceCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>?) {
                val hasUsb = addedDevices?.any {
                    it.type == android.media.AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY
                } == true
                // Device teardown/rebuild blocks on the engine and USB IO:
                // never run it on the callback (main) thread.
                val playing = isPlaying
                if (hasUsb && playing) {
                    val bitPerfectEnabled = prefs.getBoolean(AppPreferenceKeys.BIT_PERFECT_USB_AUDIO, false)
                    val driverMethod = BitPerfectDriverMethod.fromStorage(prefs.getString(AppPreferenceKeys.BIT_PERFECT_DRIVER_METHOD, null))
                    if (!bitPerfectEnabled || driverMethod != BitPerfectDriverMethod.DirectUac) {
                        serviceScope.launch(Dispatchers.IO) { NativeBridge.reconfigureStream() }
                    }
                }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) {
                val hadUsb = removedDevices?.any {
                    it.type == android.media.AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY
                } == true
                val playing = isPlaying
                if (hadUsb) {
                    serviceScope.launch(Dispatchers.IO) {
                        com.flopster101.siliconplayer.usb.UacDriverCoordinator.close()
                        NativeBridge.setBitPerfectMode(false)
                        if (playing) {
                            NativeBridge.reconfigureStream()
                        }
                    }
                }
            }
        }
    } else null

    override fun onCreate() {
        super.onCreate()
        isServiceAlive = true
        createChannelIfNeeded()
        setupMediaSession()
        registerReceiver(
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioDeviceCallback?.let { am?.registerAudioDeviceCallback(it, handler) }
        }
        com.flopster101.siliconplayer.usb.UacDriverCoordinator.registerReceivers(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceAlive = false
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(syncDeliveryRunnable)
        handler.removeCallbacks(mediaSessionSyncRunnable)
        pendingSyncIntent = null
        serviceScope.cancel()
        releaseSmbWifiLockIfHeld()
        releaseWakeLock()
        unregisterReceiver(noisyReceiver)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioDeviceCallback?.let { am?.unregisterAudioDeviceCallback(it) }
        }
        com.flopster101.siliconplayer.usb.UacDriverCoordinator.unregisterReceivers(this)
        abandonAudioFocus()
        closeAudioEffectControlSession()
        BitPerfectCoordinator.clearBitPerfectMixer(this)
        NativeBridge.setBitPerfectMode(false)
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) { NativeBridge.stopEngine() }
        mediaSession?.release()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SYNC -> enqueueSyncFromIntent(intent)
            ACTION_PLAY -> playPlayback()
            ACTION_PAUSE -> pausePlayback()
            ACTION_TOGGLE -> if (isPlaying) pausePlayback() else playPlayback()
            ACTION_PREVIOUS_TRACK -> requestAdjacentTrack(-1)
            ACTION_NEXT_TRACK -> requestAdjacentTrack(1)
            ACTION_SEEK_BACK -> seekBy(-10.0)
            ACTION_SEEK_FORWARD -> seekBy(10.0)
            ACTION_REPEAT_CYCLE -> cycleRepeatMode()
            ACTION_STOP_CLEAR -> stopAndClear()
            ACTION_REFRESH_SETTINGS -> {
                val bitPerfectEnabled = prefs.getBoolean(AppPreferenceKeys.BIT_PERFECT_USB_AUDIO, false)
                val driverMethod = BitPerfectDriverMethod.fromStorage(prefs.getString(AppPreferenceKeys.BIT_PERFECT_DRIVER_METHOD, null))
                if (bitPerfectEnabled) {
                    if (driverMethod == BitPerfectDriverMethod.DirectUac) {
                        val rawUsb = com.flopster101.siliconplayer.usb.UacDriverCoordinator.findUsbAudioDevice(this)
                        if (rawUsb != null) {
                            if (com.flopster101.siliconplayer.usb.UacDriverCoordinator.isOpen.value &&
                                com.flopster101.siliconplayer.usb.UacDriverCoordinator.activeDevice.value?.deviceId != rawUsb.deviceId) {
                                com.flopster101.siliconplayer.usb.UacDriverCoordinator.close()
                            }
                            if (!com.flopster101.siliconplayer.usb.UacDriverCoordinator.isOpen.value && com.flopster101.siliconplayer.usb.UacDriverCoordinator.hasPermission(this, rawUsb)) {
                                com.flopster101.siliconplayer.usb.UacDriverCoordinator.open(this, rawUsb)
                            }
                            if (com.flopster101.siliconplayer.usb.UacDriverCoordinator.isOpen.value) {
                                val targetRate = NativeBridge.getDecoderRenderSampleRateHz().takeIf { it > 0 } ?: 48000
                                val targetBitDepth = NativeBridge.getTrackBitDepth().takeIf { it in listOf(16, 24, 32) } ?: 16
                                NativeBridge.setUacSettlePilotTone(prefs.getBoolean(AppPreferenceKeys.UAC_SETTLE_PILOT_TONE, false))
                                val ok = com.flopster101.siliconplayer.usb.UacDriverCoordinator.start(targetRate, targetBitDepth, 2)
                                if (ok) com.flopster101.siliconplayer.usb.UacDriverCoordinator.syncVolume(this)
                                NativeBridge.setBitPerfectMode(ok)
                            } else {
                                NativeBridge.setBitPerfectMode(false)
                            }
                        } else {
                            com.flopster101.siliconplayer.usb.UacDriverCoordinator.close()
                            NativeBridge.setBitPerfectMode(false)
                        }
                    } else if (BitPerfectCoordinator.isBitPerfectPlatformSupported()) {
                        val usbDevice = BitPerfectCoordinator.findConnectedUsbAudioDevice(this)
                        if (usbDevice != null) {
                            val targetRate = NativeBridge.getDecoderRenderSampleRateHz().takeIf { it > 0 } ?: 48000
                            BitPerfectCoordinator.setPreferredBitPerfectMixer(this, usbDevice, targetRate)
                            NativeBridge.setBitPerfectMode(true)
                        } else {
                            BitPerfectCoordinator.clearBitPerfectMixer(this)
                            NativeBridge.setBitPerfectMode(false)
                        }
                    }
                } else {
                    com.flopster101.siliconplayer.usb.UacDriverCoordinator.close()
                    BitPerfectCoordinator.clearBitPerfectMixer(this)
                    NativeBridge.setBitPerfectMode(false)
                }
                updateMediaSessionState()
                pushNotification()
            }
            else -> restorePersistedSessionIfAvailable()
        }
        return START_STICKY
    }

    private fun enqueueSyncFromIntent(intent: Intent) {
        pendingSyncIntent = intent
        handler.removeCallbacks(syncDeliveryRunnable)
        handler.postDelayed(syncDeliveryRunnable, SYNC_DEBOUNCE_MS)
    }

    private fun deliverPendingSync() {
        val intent = pendingSyncIntent ?: return
        pendingSyncIntent = null
        syncFromIntent(intent)
    }

    private fun syncFromIntent(intent: Intent) {
        val newPath = intent.getStringExtra(EXTRA_PATH)
        val newRequestUrl = intent.getStringExtra(EXTRA_REQUEST_URL)
        val newArtworkKey = newRequestUrl?.takeIf { it.isNotBlank() } ?: newPath
        currentPath = newPath
        currentRequestUrl = newRequestUrl
        prefs.edit()
            .putString(PREF_SESSION_CURRENT_PATH, currentPath)
            .putString(PREF_SESSION_CURRENT_REQUEST_URL, newRequestUrl)
            .apply()
        if (newArtworkKey != currentArtworkKey) {
            currentArtworkKey = newArtworkKey
            if (newArtworkKey == null) {
                currentArtwork = null
            } else {
                scheduleArtworkLoad(
                    path = newPath,
                    requestUrl = newRequestUrl,
                    artworkKey = newArtworkKey
                )
            }
        }
        currentTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Unknown Title" }
        currentArtist = intent.getStringExtra(EXTRA_ARTIST).orEmpty().ifBlank { "Unknown Artist" }
        durationSeconds = intent.getDoubleExtra(EXTRA_DURATION, 0.0)
        positionSeconds = intent.getDoubleExtra(EXTRA_POSITION, 0.0)
        currentRepeatMode = RepeatMode.fromStorage(
            intent.getStringExtra(EXTRA_REPEAT_MODE) ?: prefs.getString(
                AppPreferenceKeys.SESSION_CURRENT_REPEAT_MODE,
                prefs.getString(AppPreferenceKeys.PREFERRED_REPEAT_MODE, RepeatMode.None.storageValue)
            )
        )
        currentPreferredRepeatMode = RepeatMode.fromStorage(
            intent.getStringExtra(EXTRA_PREFERRED_REPEAT_MODE) ?: prefs.getString(
                AppPreferenceKeys.PREFERRED_REPEAT_MODE,
                intent.getStringExtra(EXTRA_REPEAT_MODE) ?: prefs.getString(
                    AppPreferenceKeys.SESSION_CURRENT_REPEAT_MODE,
                    RepeatMode.None.storageValue
                )
            )
        )
        currentRepeatModeCapabilitiesFlags = intent.getIntExtra(
            EXTRA_REPEAT_CAPABILITIES,
            currentRepeatModeCapabilitiesFlags
        )
        currentPlaybackCapabilitiesFlags = intent.getIntExtra(
            EXTRA_PLAYBACK_CAPABILITIES,
            currentPlaybackCapabilitiesFlags
        )
        durationRefreshCountdown = 0
        val incomingIsPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, false)
        if (incomingIsPlaying == isPlaying) {
            applySyncPostState()
            return
        }
        // Transport claims from the UI are echoes of a flag it doesn't own: a
        // metadata refinement landing after an external (media-key) pause would
        // otherwise resurrect stale true and eat the next resume press. The
        // engine is the authority, and every engine op funnels through the
        // single PlaybackIo thread, so this check observes all earlier transitions.
        val syncPath = currentPath
        serviceScope.launch {
            if (!incomingIsPlaying) {
                val wasPlaying = isPlaying
                isPlaying = false
                pauseSettling = false
                if (wasPlaying) {
                    abandonAudioFocus()
                    resumeOnFocusGain = false
                    releaseWakeLock()
                }
                applySyncPostState()
                return@launch
            }
            val enginePlaying = withContext(Dispatchers.PlaybackIo) {
                if (syncPath == null) false else NativeBridge.isEnginePlaying()
            }
            if (pauseSettling && SystemClock.uptimeMillis() < pauseSettleDeadlineMs) {
                applySyncPostState()
                return@launch
            }
            if (enginePlaying != incomingIsPlaying) {
                applySyncPostState()
                return@launch
            }
            val wasPlaying = isPlaying
            isPlaying = true
            pauseSettling = false
            if (!wasPlaying && currentPath != null) {
                requestAudioFocus()
            }
            acquireWakeLock()
            applySyncPostState()
        }
    }

    private fun applySyncPostState() {
        updateNetworkPlaybackLocks()
        persistResumeCheckpointIfNeeded(force = true)

        if (currentPath == null) {
            pauseSettling = false
            clearSessionRepeatMode()
            stopForegroundCompat(removeNotification = true)
            isForegroundNotificationShown = false
            notificationManager.cancel(NOTIFICATION_ID)
            stopSelf()
            return
        }
        persistCurrentRepeatMode()
        // Keep the binder-critical onStartCommand window short: the session +
        // notification push (several binder calls, bitmap parceling) can slip
        // one frame without user-visible lag, and coalesces with follow-up
        // SYNCs during track-start metadata refinement.
        handler.removeCallbacks(mediaSessionSyncRunnable)
        handler.post(mediaSessionSyncRunnable)
        handler.removeCallbacks(ticker)
        if (currentPath != null) {
            handler.post(ticker)
        }
    }

    private fun isStalePauseEcho(): Boolean =
        SystemClock.uptimeMillis() - lastResumeRequestMs < STALE_PAUSE_ECHO_MS

    private fun playPlayback() {
        if (currentPath == null) return
        lastResumeRequestMs = SystemClock.uptimeMillis()
        // Record the intent synchronously: the engine start queues behind other
        // native work, and a toggle pressed meanwhile must see the new state.
        // The ticker reconciles from the engine if the start ever fails.
        // A resume into a still-settling pause must first cancel the lingering
        // fade-out: the native fade-start no-ops while the engine reports playing.
        val resumeCancelsSettlingPause = pauseSettling
        pauseSettling = false
        isPlaying = true
        updateMediaSessionState()
        requestAudioFocus()
        acquireWakeLock()
        serviceScope.launch {
            val canStart = withContext(Dispatchers.PlaybackIo) {
                val bitPerfectEnabled = prefs.getBoolean(AppPreferenceKeys.BIT_PERFECT_USB_AUDIO, false)
                val driverMethod = BitPerfectDriverMethod.fromStorage(prefs.getString(AppPreferenceKeys.BIT_PERFECT_DRIVER_METHOD, null))
                if (bitPerfectEnabled) {
                    if (driverMethod == BitPerfectDriverMethod.DirectUac) {
                        val ready = com.flopster101.siliconplayer.usb.UacDriverCoordinator.ensureUacReadyForPlayback(this@PlaybackService)
                        if (!ready) {
                            return@withContext false
                        }
                    } else if (BitPerfectCoordinator.isBitPerfectPlatformSupported()) {
                        val usbDevice = BitPerfectCoordinator.findConnectedUsbAudioDevice(this@PlaybackService)
                        if (usbDevice != null) {
                            val targetRate = NativeBridge.getDecoderRenderSampleRateHz().takeIf { it > 0 } ?: 48000
                            BitPerfectCoordinator.setPreferredBitPerfectMixer(this@PlaybackService, usbDevice, targetRate)
                            NativeBridge.setBitPerfectMode(true)
                        }
                    }
                }
                if (resumeCancelsSettlingPause) {
                    NativeBridge.stopEngine()
                }
                if (shouldApplyPauseResumeFade()) {
                    NativeBridge.startEngineWithPauseResumeFade()
                } else {
                    NativeBridge.startEngine()
                }
                true
            }
            if (canStart) {
                isPlaying = true
                val sessionId = NativeBridge.getAudioSessionId()
                if (sessionId > 0) {
                    openAudioEffectControlSession(sessionId)
                }
                updateNetworkPlaybackLocks()
                persistResumeCheckpointIfNeeded(force = true)
                updateMediaSessionState()
                pushNotification()
            }
        }
    }

    private fun pausePlayback(abandonFocus: Boolean = true) {
        // Same as play: a resume pressed while the engine stop is still queued
        // must play, not re-pause.
        // Never cancel the SMB handles here: the paused track keeps reading
        // its handle on resume, and a cancelled handle replays as a fake
        // natural end (buffered audio, then a restart at 0). Stalled opens
        // are failed by the engine abort flag inside the stop below.
        val wasPlaying = isPlaying
        isPlaying = false
        pauseSettling = true
        pauseSettleDeadlineMs = SystemClock.uptimeMillis() + PAUSE_SETTLE_TIMEOUT_MS
        updateMediaSessionState()
        if (abandonFocus) {
            abandonAudioFocus()
            resumeOnFocusGain = false
        }
        releaseWakeLock()
        serviceScope.launch {
            val shouldFade = shouldApplyPauseResumeFade()
            withContext(Dispatchers.PlaybackIo) {
                if (!shouldFade || !wasPlaying) {
                    NativeBridge.stopEngine()
                } else {
                    NativeBridge.stopEngineWithPauseResumeFade()
                }
            }
            isPlaying = false
            closeAudioEffectControlSession()
            updateNetworkPlaybackLocks()
            persistResumeCheckpointIfNeeded(force = true)
            updateMediaSessionState()
            pushNotification()
        }
    }

    private fun shouldApplyPauseResumeFade(): Boolean {
        if (!prefs.getBoolean(PREF_FADE_PAUSE_RESUME, true)) return false
        if (currentPath.isNullOrBlank()) return false
        // Apply only for mid-song pause/resume, not fresh starts / track changes.
        return positionSeconds > 0.05
    }

    private fun stopAndClear() {
        NativeBridge.cancelActiveSmbAvioHandles()
        handler.removeCallbacks(syncDeliveryRunnable)
        pendingSyncIntent = null
        handler.removeCallbacks(mediaSessionSyncRunnable)
        abandonAudioFocus()
        resumeOnFocusGain = false
        closeAudioEffectControlSession()
        serviceScope.launch { withContext(Dispatchers.PlaybackIo) { NativeBridge.releaseCurrentDecoder() } }
        isPlaying = false
        pauseSettling = false
        releaseWakeLock()
        currentPath = null
        currentRequestUrl = null
        updateNetworkPlaybackLocks()
        prefs.edit().remove(PREF_SESSION_CURRENT_PATH).apply()
        clearSessionRepeatMode()
        currentTitle = "No track selected"
        currentArtist = "Silicon Player"
        currentRepeatMode = RepeatMode.None
        durationSeconds = 0.0
        positionSeconds = 0.0
        clearResumeCheckpoint()
        updateMediaSessionState()
        stopForegroundCompat(removeNotification = true)
        isForegroundNotificationShown = false
        notificationManager.cancel(NOTIFICATION_ID)
        sendBroadcast(Intent(ACTION_BROADCAST_CLEARED).setPackage(packageName))
        stopSelf()
    }

    private fun stopServicePreservingSession() {
        NativeBridge.cancelActiveSmbAvioHandles()
        abandonAudioFocus()
        resumeOnFocusGain = false
        NativeBridge.stopEngine()
        isPlaying = false
        pauseSettling = false
        releaseWakeLock()
        updateNetworkPlaybackLocks()
        persistResumeCheckpointIfNeeded(force = true)
        stopForegroundCompat(removeNotification = true)
        isForegroundNotificationShown = false
        notificationManager.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    private fun stopForegroundCompat(removeNotification: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(
                if (removeNotification) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH
            )
        } else {
            @Suppress("DEPRECATION")
            stopForeground(removeNotification)
        }
    }

    private fun createChannelIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Playback",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Playback controls and current track"
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun updateNetworkPlaybackLocks() {
        if (shouldHoldNetworkWifiLock()) {
            acquireSmbWifiLockIfNeeded()
        } else {
            releaseSmbWifiLockIfHeld()
        }
    }

    private fun shouldHoldNetworkWifiLock(): Boolean {
        if (!isPlaying) return false
        val activeSource = currentRequestUrl?.takeIf { it.isNotBlank() }
            ?: currentPath?.takeIf { it.isNotBlank() }
            ?: return false
        val trimmed = activeSource.trim()
        if (trimmed.startsWith("smb://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return true
        }
        val scheme = runCatching { Uri.parse(trimmed).scheme?.lowercase() }.getOrNull()
        return scheme == "smb" || scheme == "http" || scheme == "https"
    }

    private fun acquireSmbWifiLockIfNeeded() {
        if (smbWifiLock.isHeld) return
        runCatching { smbWifiLock.acquire() }
    }

    private fun releaseSmbWifiLockIfHeld() {
        if (!smbWifiLock.isHeld) return
        runCatching { smbWifiLock.release() }
    }

    private fun acquireWakeLock() {
        if (!wakeLock.isHeld) runCatching { wakeLock.acquire() }
    }

    private fun releaseWakeLock() {
        if (wakeLock.isHeld) runCatching { wakeLock.release() }
    }

    private fun restorePersistedSessionIfAvailable() {
        val path = prefs.getString(PREF_SESSION_CURRENT_PATH, null) ?: return
        val requestUrl = prefs.getString(PREF_SESSION_CURRENT_REQUEST_URL, null)
        currentPath = path
        currentRequestUrl = requestUrl
        currentTitle = prefs.getString(AppPreferenceKeys.SESSION_RESUME_TITLE, null) ?: "No track selected"
        currentArtist = prefs.getString(AppPreferenceKeys.SESSION_RESUME_ARTIST, null) ?: "Silicon Player"
        durationSeconds = prefs.getFloat(AppPreferenceKeys.SESSION_RESUME_DURATION_SECONDS, 0f).toDouble()
        positionSeconds = prefs.getFloat(AppPreferenceKeys.SESSION_RESUME_POSITION_SECONDS, 0f).toDouble()
        isPlaying = false
        currentPlaybackCapabilitiesFlags = prefs.getInt(
            AppPreferenceKeys.SESSION_RESUME_PLAYBACK_CAPABILITIES,
            PLAYBACK_CAP_SEEK or PLAYBACK_CAP_RELIABLE_DURATION or PLAYBACK_CAP_LIVE_REPEAT_MODE
        )
        currentRepeatModeCapabilitiesFlags = prefs.getInt(
            AppPreferenceKeys.SESSION_RESUME_REPEAT_CAPABILITIES,
            REPEAT_CAP_ALL
        )
        currentRepeatMode = RepeatMode.fromStorage(
            prefs.getString(AppPreferenceKeys.SESSION_CURRENT_REPEAT_MODE, null)
                ?: prefs.getString(AppPreferenceKeys.PREFERRED_REPEAT_MODE, RepeatMode.None.storageValue)
        )
        currentPreferredRepeatMode = RepeatMode.fromStorage(
            prefs.getString(AppPreferenceKeys.PREFERRED_REPEAT_MODE, RepeatMode.None.storageValue)
        )
        val artworkKey = requestUrl?.takeIf { it.isNotBlank() } ?: path
        currentArtworkKey = artworkKey
        scheduleArtworkLoad(path = path, requestUrl = requestUrl, artworkKey = artworkKey)
        updateMediaSessionState()
        pushNotification()
        handler.post(ticker)
    }

    private fun mediaButtonEvent(intent: Intent): KeyEvent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT) as? KeyEvent
        }
    }

    private fun setupMediaSession() {
        val session = MediaSession(this, "SiliconPlayerSession")
        session.setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                if (mediaButtonIntent.action != Intent.ACTION_MEDIA_BUTTON) {
                    return super.onMediaButtonEvent(mediaButtonIntent)
                }
                // Pause keys (PLAY_PAUSE/HEADSETHOOK) must toggle immediately: the
                // framework default holds the first press for the double-tap window,
                // so a pause looked lost until the key was pressed again.
                val event = mediaButtonEvent(mediaButtonIntent)
                if (event == null || event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) {
                    return super.onMediaButtonEvent(mediaButtonIntent)
                }
                if (!prefs.getBoolean(PREF_RESPOND_MEDIA_BUTTONS, true)) return true
                when (event.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK ->
                        if (isPlaying) pausePlayback() else playPlayback()
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        // PAUSE only pauses. Stale echoes from slowly-polled
                        // AVRCP senders landing just after our resume are
                        // dropped; a paused player stays paused.
                        if (isPlaying && !isStalePauseEcho()) pausePlayback()
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY -> playPlayback()
                    else -> return super.onMediaButtonEvent(mediaButtonIntent)
                }
                return true
            }

            override fun onPlay() {
                if (!prefs.getBoolean(PREF_RESPOND_MEDIA_BUTTONS, true)) return
                playPlayback()
            }

            override fun onPause() {
                if (!prefs.getBoolean(PREF_RESPOND_MEDIA_BUTTONS, true)) return
                pausePlayback()
            }

            override fun onStop() {
                if (!prefs.getBoolean(PREF_RESPOND_MEDIA_BUTTONS, true)) return
                stopServicePreservingSession()
            }

            override fun onSeekTo(pos: Long) {
                if (!prefs.getBoolean(PREF_RESPOND_MEDIA_BUTTONS, true)) return
                seekToPosition(pos / 1000.0)
            }

            override fun onFastForward() {
                if (!prefs.getBoolean(PREF_RESPOND_MEDIA_BUTTONS, true)) return
                seekBy(10.0)
            }

            override fun onRewind() {
                if (!prefs.getBoolean(PREF_RESPOND_MEDIA_BUTTONS, true)) return
                seekBy(-10.0)
            }

            override fun onSkipToPrevious() {
                if (!prefs.getBoolean(PREF_RESPOND_MEDIA_BUTTONS, true)) return
                requestAdjacentTrack(-1)
            }

            override fun onSkipToNext() {
                if (!prefs.getBoolean(PREF_RESPOND_MEDIA_BUTTONS, true)) return
                requestAdjacentTrack(1)
            }

            override fun onCustomAction(action: String, extras: android.os.Bundle?) {
                if (!prefs.getBoolean(PREF_RESPOND_MEDIA_BUTTONS, true)) return
                when (action) {
                    ACTION_STOP_CLEAR -> stopAndClear()
                    ACTION_REPEAT_CYCLE -> cycleRepeatMode()
                }
            }
        })
        session.isActive = true
        mediaSession = session
    }

    private fun requestAdjacentTrack(offset: Int) {
        val action = if (offset < 0) {
            ACTION_BROADCAST_PREVIOUS_TRACK_REQUEST
        } else {
            ACTION_BROADCAST_NEXT_TRACK_REQUEST
        }
        sendBroadcast(Intent(action).setPackage(packageName))
    }

    private fun cycleRepeatMode() {
        if (currentPath == null) return
        serviceScope.launch {
            val snapshot = withContext(Dispatchers.PlaybackIo) {
                val isLoaded = NativeBridge.getTrackSampleRate() > 0
                val seekInProgress = isLoaded && NativeBridge.isSeekInProgress()
                val subtuneCount = if (isLoaded) NativeBridge.getSubtuneCount() else 0
                Triple(seekInProgress, subtuneCount, currentPath)
            }
            val next = resolveNextRepeatMode(
                playbackCapabilitiesFlags = currentPlaybackCapabilitiesFlags,
                seekInProgress = snapshot.first,
                selectedFile = snapshot.third?.let(::File)?.takeIf { it.exists() },
                durationSeconds = durationSeconds,
                subtuneCount = snapshot.second,
                activeRepeatMode = currentRepeatMode,
                repeatModeCapabilitiesFlags = currentRepeatModeCapabilitiesFlags
            ) ?: return@launch
            currentRepeatMode = next
            currentPreferredRepeatMode = next
            applyRepeatModeToNative(next)
            persistCurrentRepeatMode()
            updateMediaSessionState()
            pushNotification()
            sendBroadcast(
                Intent(ACTION_BROADCAST_REPEAT_MODE_CHANGED)
                    .setPackage(packageName)
                    .putExtra(EXTRA_REPEAT_MODE, next.storageValue)
            )
        }
    }

    private fun seekBy(deltaSeconds: Double) {
        if (currentPath == null) return
        seekToPosition(positionSeconds + deltaSeconds)
    }

    private fun seekToPosition(seconds: Double) {
        if (currentPath == null) return
        serviceScope.launch {
            val maxDuration = durationSeconds.coerceAtLeast(0.0)
            val clamped = if (maxDuration > 0.0) {
                seconds.coerceIn(0.0, maxDuration)
            } else {
                seconds.coerceAtLeast(0.0)
            }
            withContext(Dispatchers.PlaybackIo) {
                NativeBridge.seekTo(clamped)
            }
            positionSeconds = clamped
            persistResumeCheckpointIfNeeded(force = true)
            updateMediaSessionState()
            pushNotification()
        }
    }

    private fun persistResumeCheckpointIfNeeded(
        force: Boolean = false,
        playbackCapabilities: Int = Int.MIN_VALUE,
        repeatCapabilities: Int = Int.MIN_VALUE,
        sampleRate: Int = Int.MIN_VALUE
    ) {
        val sourceId = currentPath?.takeIf { it.isNotBlank() }
        if (sourceId == null) {
            clearResumeCheckpoint()
            return
        }

        serviceScope.launch {
            val (effectiveSampleRate, effectivePlaybackCaps, effectiveRepeatCaps) = withContext(Dispatchers.PlaybackIo) {
                val effSampleRate = if (sampleRate != Int.MIN_VALUE) sampleRate else NativeBridge.getTrackSampleRate()
                val trackLoaded = effSampleRate > 0
                val effPlaybackCaps = if (trackLoaded) {
                    if (playbackCapabilities != Int.MIN_VALUE) playbackCapabilities else NativeBridge.getPlaybackCapabilities()
                } else Int.MIN_VALUE
                val effRepeatCaps = if (trackLoaded) {
                    if (repeatCapabilities != Int.MIN_VALUE) repeatCapabilities else NativeBridge.getRepeatModeCapabilities()
                } else Int.MIN_VALUE
                Triple(effSampleRate, effPlaybackCaps, effRepeatCaps)
            }
            val trackLoaded = effectiveSampleRate > 0
            val storedSourceId = prefs.getString(AppPreferenceKeys.SESSION_RESUME_SOURCE_ID, null)

            val finalPlaybackCaps = if (trackLoaded) {
                effectivePlaybackCaps
            } else {
                if (storedSourceId != sourceId) {
                    clearResumeCheckpoint()
                    return@launch
                }
                prefs.getInt(AppPreferenceKeys.SESSION_RESUME_PLAYBACK_CAPABILITIES, 0)
            }

            val finalRepeatCaps = if (trackLoaded) {
                effectiveRepeatCaps
            } else {
                prefs.getInt(AppPreferenceKeys.SESSION_RESUME_REPEAT_CAPABILITIES, REPEAT_CAP_ALL)
            }
        if (durationSeconds <= 0.0) {
            clearResumeCheckpoint()
            return@launch
        }
        if (positionSeconds > durationSeconds + RESUME_POSITION_DURATION_EPSILON_SECONDS) {
            // Some looping cores can report elapsed time beyond declared duration.
            // Treat this as non-resumable timeline data.
            clearResumeCheckpoint()
            return@launch
        }

        val clampedDuration = durationSeconds.coerceAtLeast(0.0)
        val clampedPosition = positionSeconds.coerceIn(0.0, clampedDuration)
        val positionBucket = (clampedPosition * 2.0).toInt()
        val durationBucket = (clampedDuration * 2.0).toInt()

        if (
            !force &&
            hasPersistedResumeCheckpoint &&
            sourceId == lastPersistedResumeSourceId &&
            positionBucket == lastPersistedResumePositionBucket &&
            durationBucket == lastPersistedResumeDurationBucket &&
            isPlaying == lastPersistedResumeIsPlaying &&
            currentTitle == lastPersistedResumeTitle &&
            currentArtist == lastPersistedResumeArtist &&
            finalPlaybackCaps == lastPersistedResumePlaybackCaps &&
            finalRepeatCaps == lastPersistedResumeRepeatCaps
        ) {
            return@launch
        }

        prefs.edit()
            .putString(AppPreferenceKeys.SESSION_RESUME_SOURCE_ID, sourceId)
            .putFloat(AppPreferenceKeys.SESSION_RESUME_POSITION_SECONDS, clampedPosition.toFloat())
            .putFloat(AppPreferenceKeys.SESSION_RESUME_DURATION_SECONDS, clampedDuration.toFloat())
            .putBoolean(AppPreferenceKeys.SESSION_RESUME_WAS_PLAYING, isPlaying)
            .putString(AppPreferenceKeys.SESSION_RESUME_TITLE, currentTitle)
            .putString(AppPreferenceKeys.SESSION_RESUME_ARTIST, currentArtist)
            .putInt(AppPreferenceKeys.SESSION_RESUME_PLAYBACK_CAPABILITIES, finalPlaybackCaps)
            .putInt(AppPreferenceKeys.SESSION_RESUME_REPEAT_CAPABILITIES, finalRepeatCaps)
            .apply()

        hasPersistedResumeCheckpoint = true
        lastPersistedResumeSourceId = sourceId
        lastPersistedResumePositionBucket = positionBucket
        lastPersistedResumeDurationBucket = durationBucket
        lastPersistedResumeIsPlaying = isPlaying
        lastPersistedResumeTitle = currentTitle
        lastPersistedResumeArtist = currentArtist
        lastPersistedResumePlaybackCaps = finalPlaybackCaps
        lastPersistedResumeRepeatCaps = finalRepeatCaps
        }
    }

    private fun clearResumeCheckpoint() {
        if (!hasPersistedResumeCheckpoint && !prefs.contains(AppPreferenceKeys.SESSION_RESUME_SOURCE_ID)) return
        prefs.edit()
            .remove(AppPreferenceKeys.SESSION_RESUME_SOURCE_ID)
            .remove(AppPreferenceKeys.SESSION_RESUME_POSITION_SECONDS)
            .remove(AppPreferenceKeys.SESSION_RESUME_DURATION_SECONDS)
            .remove(AppPreferenceKeys.SESSION_RESUME_WAS_PLAYING)
            .remove(AppPreferenceKeys.SESSION_RESUME_TITLE)
            .remove(AppPreferenceKeys.SESSION_RESUME_ARTIST)
            .remove(AppPreferenceKeys.SESSION_RESUME_PLAYBACK_CAPABILITIES)
            .remove(AppPreferenceKeys.SESSION_RESUME_REPEAT_CAPABILITIES)
            .apply()
        hasPersistedResumeCheckpoint = false
        lastPersistedResumeSourceId = null
        lastPersistedResumePositionBucket = Int.MIN_VALUE
        lastPersistedResumeDurationBucket = Int.MIN_VALUE
        lastPersistedResumeIsPlaying = null
        lastPersistedResumeTitle = null
        lastPersistedResumeArtist = null
        lastPersistedResumePlaybackCaps = Int.MIN_VALUE
        lastPersistedResumeRepeatCaps = Int.MIN_VALUE
    }

    private fun persistCurrentRepeatMode() {
        val editor = prefs.edit()
            .putString(AppPreferenceKeys.SESSION_CURRENT_REPEAT_MODE, currentRepeatMode.storageValue)
        if (prefs.getBoolean(AppPreferenceKeys.PERSIST_REPEAT_MODE, true)) {
            editor.putString(AppPreferenceKeys.PREFERRED_REPEAT_MODE, currentPreferredRepeatMode.storageValue)
        }
        editor.apply()
    }

    private fun clearSessionRepeatMode() {
        prefs.edit().remove(AppPreferenceKeys.SESSION_CURRENT_REPEAT_MODE).apply()
    }

    private fun repeatControlsSignature(): String {
        return buildString {
            append(currentRepeatMode.storageValue)
            append('|')
            append(currentRepeatModeCapabilitiesFlags)
            append('|')
            append(currentPlaybackCapabilitiesFlags)
        }
    }

    private fun canCycleRepeatMode(): Boolean {
        return currentPath != null && supportsLiveRepeatMode(currentPlaybackCapabilitiesFlags)
    }

    private fun repeatActionTitle(): String {
        return "Repeat: ${currentRepeatMode.label}"
    }

    private fun repeatActionIconResId(): Int {
        return R.drawable.ic_notification_action_repeat
    }

    private fun updateMediaSessionState() {
        mediaSession?.isActive = currentPath != null
        val positionBucket = positionSeconds.coerceAtLeast(0.0).toInt()
        val durationBucket = durationSeconds.coerceAtLeast(0.0).toInt()
        val artworkKey = currentArtworkKey ?: "__fallback__"
        val repeatSignature = repeatControlsSignature()
        val playbackChanged =
            lastMediaSessionPlaybackPositionBucket != positionBucket ||
                lastMediaSessionPlaybackIsPlaying != isPlaying ||
                lastMediaSessionPlaybackDurationBucket != durationBucket ||
                lastMediaSessionRepeatSignature != repeatSignature
        if (playbackChanged) {
            val stateBuilder = PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_STOP or
                        PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SEEK_TO or
                        PlaybackState.ACTION_FAST_FORWARD or
                        PlaybackState.ACTION_REWIND or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_SKIP_TO_NEXT
                )
                .setState(
                    if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    (positionSeconds * 1000.0).toLong(),
                    if (isPlaying) 1f else 0f
                )
            stateBuilder.addCustomAction(
                PlaybackState.CustomAction.Builder(
                    ACTION_STOP_CLEAR,
                    "Stop",
                    R.drawable.ic_notification_action_stop
                ).build()
            )
            if (canCycleRepeatMode()) {
                stateBuilder.addCustomAction(
                    PlaybackState.CustomAction.Builder(
                        ACTION_REPEAT_CYCLE,
                        repeatActionTitle(),
                        repeatActionIconResId()
                    ).build()
                )
            }
            mediaSession?.setPlaybackState(stateBuilder.build())
            lastMediaSessionPlaybackPositionBucket = positionBucket
            lastMediaSessionPlaybackIsPlaying = isPlaying
            lastMediaSessionPlaybackDurationBucket = durationBucket
            lastMediaSessionRepeatSignature = repeatSignature
        }

        val metadataChanged =
            lastMediaSessionMetadataPath != currentPath ||
                lastMediaSessionMetadataTitle != currentTitle ||
                lastMediaSessionMetadataArtist != currentArtist ||
                lastMediaSessionMetadataArtworkKey != artworkKey ||
                lastMediaSessionMetadataDurationBucket != durationBucket
        if (metadataChanged) {
            mediaSession?.setMetadata(
                android.media.MediaMetadata.Builder().apply {
                    putString(android.media.MediaMetadata.METADATA_KEY_TITLE, currentTitle)
                    putString(android.media.MediaMetadata.METADATA_KEY_DISPLAY_TITLE, currentTitle)
                    putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, currentArtist)
                    putString(android.media.MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, currentArtist)
                    putLong(
                        android.media.MediaMetadata.METADATA_KEY_DURATION,
                        (durationSeconds * 1000.0).toLong()
                    )
                    val art = currentArtwork ?: fallbackIconBitmap()
                    if (art != null) {
                        putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, art)
                        putBitmap(android.media.MediaMetadata.METADATA_KEY_ART, art)
                        putBitmap(android.media.MediaMetadata.METADATA_KEY_DISPLAY_ICON, art)
                    }
                }.build()
            )
            lastMediaSessionMetadataPath = currentPath
            lastMediaSessionMetadataTitle = currentTitle
            lastMediaSessionMetadataArtist = currentArtist
            lastMediaSessionMetadataArtworkKey = artworkKey
            lastMediaSessionMetadataDurationBucket = durationBucket
        }
    }

    private fun recordNotificationSnapshot(
        positionBucket: Int,
        durationBucket: Int,
        artworkKey: String,
        repeatSignature: String
    ) {
        lastNotificationPath = currentPath
        lastNotificationTitle = currentTitle
        lastNotificationArtist = currentArtist
        lastNotificationArtworkKey = artworkKey
        lastNotificationDurationBucket = durationBucket
        lastNotificationPositionBucket = positionBucket
        lastNotificationIsPlaying = isPlaying
        lastNotificationRepeatSignature = repeatSignature
    }

    private fun pushNotification() {
        if (currentPath == null) return
        val positionBucket = positionSeconds.coerceAtLeast(0.0).toInt()
        val durationBucket = durationSeconds.coerceAtLeast(0.0).toInt()
        val artworkKey = currentArtworkKey ?: "__fallback__"
        val repeatSignature = repeatControlsSignature()
        val shouldRefresh =
            lastNotificationPath != currentPath ||
                lastNotificationTitle != currentTitle ||
                lastNotificationArtist != currentArtist ||
                lastNotificationArtworkKey != artworkKey ||
                lastNotificationDurationBucket != durationBucket ||
                lastNotificationIsPlaying != isPlaying ||
                lastNotificationRepeatSignature != repeatSignature ||
                (isPlaying && lastNotificationPositionBucket != positionBucket)
        if (!shouldRefresh) return
        val notification = buildNotification()
        try {
            startForeground(NOTIFICATION_ID, notification)
            isForegroundNotificationShown = true
            notificationManager.notify(NOTIFICATION_ID, notification)
        } catch (error: RuntimeException) {
            val blockedForegroundStart =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    error is ForegroundServiceStartNotAllowedException
            if (!blockedForegroundStart) throw error
            try {
                notificationManager.notify(NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
                // Notification permission revoked after foreground start attempt.
            }
        }
        recordNotificationSnapshot(
            positionBucket = positionBucket,
            durationBucket = durationBucket,
            artworkKey = artworkKey,
            repeatSignature = repeatSignature
        )
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_PLAYER_FROM_NOTIFICATION, true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        val launchPendingIntent = PendingIntent.getActivity(
            this,
            100,
            launchIntent,
            immutableUpdateCurrentPendingIntentFlags()
        )
        val stopIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, PlaybackService::class.java).setAction(ACTION_STOP_CLEAR),
            immutableUpdateCurrentPendingIntentFlags()
        )
        val previousTrackIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, PlaybackService::class.java).setAction(ACTION_PREVIOUS_TRACK),
            immutableUpdateCurrentPendingIntentFlags()
        )
        val toggleIntent = PendingIntent.getService(
            this,
            103,
            Intent(this, PlaybackService::class.java).setAction(ACTION_TOGGLE),
            immutableUpdateCurrentPendingIntentFlags()
        )
        val nextTrackIntent = PendingIntent.getService(
            this,
            104,
            Intent(this, PlaybackService::class.java).setAction(ACTION_NEXT_TRACK),
            immutableUpdateCurrentPendingIntentFlags()
        )
        val repeatIntent = PendingIntent.getService(
            this,
            105,
            Intent(this, PlaybackService::class.java).setAction(ACTION_REPEAT_CYCLE),
            immutableUpdateCurrentPendingIntentFlags()
        )
        val notificationBuilder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setPriority(Notification.PRIORITY_LOW)
        }
        notificationBuilder
            .setSmallIcon(R.drawable.ic_notification_small)
            .setLargeIcon(currentArtwork ?: fallbackIconBitmap())
            .setContentTitle(currentTitle)
            .setContentText(currentArtist)
            .setContentIntent(launchPendingIntent)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(isPlaying)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .addAction(buildNotificationAction(android.R.drawable.ic_media_previous, "Previous track", previousTrackIntent))
            .addAction(
                buildNotificationAction(
                    if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (isPlaying) "Pause" else "Play",
                    toggleIntent
                )
            )
            .addAction(buildNotificationAction(android.R.drawable.ic_media_next, "Next track", nextTrackIntent))
            .addAction(buildNotificationAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent))
        if (canCycleRepeatMode()) {
            notificationBuilder.addAction(
                buildNotificationAction(
                    repeatActionIconResId(),
                    repeatActionTitle(),
                    repeatIntent
                )
            )
        }
        return notificationBuilder.build()
    }

    private fun immutableUpdateCurrentPendingIntentFlags(): Int {
        val baseFlags = PendingIntent.FLAG_UPDATE_CURRENT
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            baseFlags or PendingIntent.FLAG_IMMUTABLE
        } else {
            baseFlags
        }
    }

    private fun buildNotificationAction(
        iconResId: Int,
        title: String,
        pendingIntent: PendingIntent
    ): Notification.Action {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, iconResId),
                title,
                pendingIntent
            ).build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Action.Builder(iconResId, title, pendingIntent).build()
        }
    }

    private fun loadArtworkForPlaybackSource(path: String?, requestUrl: String?): Bitmap? {
        val localFile = path
            ?.takeIf { Uri.parse(it).scheme.isNullOrBlank() || Uri.parse(it).scheme.equals("file", ignoreCase = true) }
            ?.let(::File)
            ?.takeIf { it.exists() && it.isFile }
        return loadArtworkBitmapForSource(
            context = this,
            displayFile = localFile,
            sourceId = path,
            requestUrl = requestUrl
        )
    }

    // Polls the shared memory cache while the UI's own load for this track
    // is still in flight, so the notification piggybacks it instead of
    // duplicating the scan. Null when nothing lands in time or on staleness.
    private suspend fun awaitInFlightSharedArtwork(
        path: String?,
        requestUrl: String?,
        artworkKey: String,
        generation: Long
    ): Bitmap? {
        val localFile = path
            ?.takeIf { Uri.parse(it).scheme.isNullOrBlank() || Uri.parse(it).scheme.equals("file", ignoreCase = true) }
            ?.let(::File)
            ?.takeIf { it.exists() && it.isFile }
        val deadline = SystemClock.uptimeMillis() + ARTWORK_SHARED_CACHE_GRACE_MS
        while (SystemClock.uptimeMillis() < deadline) {
            if (
                generation != artworkLoadGeneration ||
                    currentArtworkKey != artworkKey ||
                    currentPath != path
            ) return null
            peekCachedArtworkBitmapForSource(
                displayFile = localFile,
                sourceId = path,
                requestUrl = requestUrl
            )?.let { return it }
            delay(ARTWORK_SHARED_CACHE_POLL_MS)
        }
        return null
    }

    private fun scheduleArtworkLoad(path: String?, requestUrl: String?, artworkKey: String) {
        val generation = ++artworkLoadGeneration
        serviceScope.launch {
            // The UI fires the same load at track start into the shared memory
            // cache; piggyback it instead of running a second slow scan
            // serialized behind it on the retriever lock.
            val sharedArtwork = awaitInFlightSharedArtwork(path, requestUrl, artworkKey, generation)
            if (
                generation != artworkLoadGeneration ||
                    currentArtworkKey != artworkKey ||
                    currentPath != path
            ) {
                retryArtworkLoadIfMissing()
                return@launch
            }
            val loadedArtwork = sharedArtwork ?: withContext(Dispatchers.IO) {
                loadArtworkForPlaybackSource(path, requestUrl)
            }
            if (
                generation != artworkLoadGeneration ||
                    currentArtworkKey != artworkKey ||
                    currentPath != path
            ) {
                retryArtworkLoadIfMissing()
                return@launch
            }
            currentArtwork = loadedArtwork
            lastMediaSessionMetadataArtworkKey = null
            lastNotificationArtworkKey = null
            updateMediaSessionState()
            pushNotification()
            if (loadedArtwork != null) {
                artworkRetryKey = null
                artworkRetryAttempts = 0
            } else {
                retryArtworkLoadIfMissing()
            }
        }
    }

    // A nulled or superseded first load must not pin the notification artless:
    // transient misses heal on a later attempt. Bounded so genuinely artless
    // tracks go quiet instead of polling the server forever.
    private fun retryArtworkLoadIfMissing() {
        val key = currentArtworkKey ?: return
        if (currentArtwork != null) {
            artworkRetryKey = null
            artworkRetryAttempts = 0
            return
        }
        if (artworkRetryKey != key) {
            artworkRetryKey = key
            artworkRetryAttempts = 0
        }
        if (artworkRetryAttempts >= ARTWORK_LOAD_MAX_RETRIES) return
        artworkRetryAttempts += 1
        handler.postDelayed({
            if (currentArtwork == null && currentArtworkKey == key) {
                scheduleArtworkLoad(
                    path = currentPath,
                    requestUrl = currentRequestUrl,
                    artworkKey = key
                )
            }
        }, ARTWORK_LOAD_RETRY_DELAY_MS)
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sampleSize = 1
        var outWidth = width
        var outHeight = height
        while (outWidth > maxDimension || outHeight > maxDimension) {
            sampleSize *= 2
            outWidth /= 2
            outHeight /= 2
        }
        return sampleSize.coerceAtLeast(1)
    }

    private fun fallbackIconBitmap(): Bitmap? {
        val cached = cachedFallbackIconBitmap
        if (cached != null && !cached.isRecycled) {
            return cached
        }
        return drawableToBitmap(R.drawable.ic_launcher_foreground, sizePx = 2048)
            ?.also { cachedFallbackIconBitmap = it }
    }

    private fun drawableToBitmap(drawableId: Int, sizePx: Int = 1024): Bitmap? {
        val drawable = ContextCompat.getDrawable(this, drawableId) ?: return null
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    private fun requestAudioFocus(): Boolean {
        // The binder call is ~5-20ms on the main thread; skip when already held
        // (playPlayback re-requests on every unpause otherwise).
        if (audioFocusHeld) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(audioFocusChangeListener, Handler(Looper.getMainLooper()))
                .build()
            audioFocusRequest = request
            val result = audioManager.requestAudioFocus(request)
            audioFocusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            return audioFocusHeld
        } else {
            @Suppress("DEPRECATION")
            val result = audioManager.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
            audioFocusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            return audioFocusHeld
        }
    }

    private fun abandonAudioFocus() {
        audioFocusHeld = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusChangeListener)
        }
    }

    private fun duckAudio() {
        if (isDucked) return
        if (BitPerfectCoordinator.isBitPerfectInUse(prefs, this)) return
        isDucked = true
        originalMasterVolume = NativeBridge.getMasterGain()
        // Duck to -12dB (about 25% volume)
        NativeBridge.setMasterGain(originalMasterVolume - 12f)
    }

    private fun unduckAudio() {
        if (!isDucked) return
        isDucked = false
        serviceScope.launch {
            withContext(Dispatchers.PlaybackIo) {
                NativeBridge.setMasterGain(originalMasterVolume)
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "silicon_player_playback"
        private const val NOTIFICATION_ID = 1101
        // UI metadata updates arrive in bursts at track start (initial load,
        // metadata refinement, isPlaying flip); coalesce to one delivery.
        private const val SYNC_DEBOUNCE_MS = 100L
        private const val PAUSE_SETTLE_TIMEOUT_MS = 5000L
        private const val STALE_PAUSE_ECHO_MS = 2000L

        private const val PREFS_NAME = "silicon_player_settings"
        private const val PREF_RESPOND_MEDIA_BUTTONS = "respond_headphone_media_buttons"
        private const val PREF_PAUSE_ON_DISCONNECT = "pause_on_headphone_disconnect"
        private const val PREF_FADE_PAUSE_RESUME = "fade_pause_resume"
        private const val PREF_AUDIO_FOCUS_INTERRUPT = "audio_focus_interrupt"
        private const val PREF_AUDIO_DUCKING = "audio_ducking"
        private const val PREF_SESSION_CURRENT_PATH = "session_current_path"
        private const val PREF_SESSION_CURRENT_REQUEST_URL = "session_current_request_url"
        private const val RESUME_POSITION_DURATION_EPSILON_SECONDS = 0.05
        private const val ARTWORK_LOAD_MAX_RETRIES = 3
        private const val ARTWORK_LOAD_RETRY_DELAY_MS = 5000L
        private const val ARTWORK_SHARED_CACHE_GRACE_MS = 3000L
        private const val ARTWORK_SHARED_CACHE_POLL_MS = 250L
        private const val EXTRA_PATH = "extra_path"
        private const val EXTRA_REQUEST_URL = "extra_request_url"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_ARTIST = "extra_artist"
        private const val EXTRA_DURATION = "extra_duration"
        private const val EXTRA_POSITION = "extra_position"
        private const val EXTRA_IS_PLAYING = "extra_is_playing"
        private const val EXTRA_PREFERRED_REPEAT_MODE = "extra_preferred_repeat_mode"
        private const val EXTRA_REPEAT_CAPABILITIES = "extra_repeat_capabilities"
        private const val EXTRA_PLAYBACK_CAPABILITIES = "extra_playback_capabilities"

        const val ACTION_SYNC = "com.flopster101.siliconplayer.action.SYNC"
        const val ACTION_PLAY = "com.flopster101.siliconplayer.action.PLAY"
        const val ACTION_PAUSE = "com.flopster101.siliconplayer.action.PAUSE"
        const val ACTION_TOGGLE = "com.flopster101.siliconplayer.action.TOGGLE"
        const val ACTION_PREVIOUS_TRACK = "com.flopster101.siliconplayer.action.PREVIOUS_TRACK"
        const val ACTION_NEXT_TRACK = "com.flopster101.siliconplayer.action.NEXT_TRACK"
        const val ACTION_SEEK_BACK = "com.flopster101.siliconplayer.action.SEEK_BACK"
        const val ACTION_SEEK_FORWARD = "com.flopster101.siliconplayer.action.SEEK_FORWARD"
        const val ACTION_REPEAT_CYCLE = "com.flopster101.siliconplayer.action.REPEAT_CYCLE"
        const val ACTION_STOP_CLEAR = "com.flopster101.siliconplayer.action.STOP_CLEAR"
        const val ACTION_REFRESH_SETTINGS = "com.flopster101.siliconplayer.action.REFRESH_SETTINGS"
        const val ACTION_BROADCAST_CLEARED = "com.flopster101.siliconplayer.action.BROADCAST_CLEARED"
        const val ACTION_BROADCAST_PREVIOUS_TRACK_REQUEST = "com.flopster101.siliconplayer.action.BROADCAST_PREVIOUS_TRACK_REQUEST"
        const val ACTION_BROADCAST_NEXT_TRACK_REQUEST = "com.flopster101.siliconplayer.action.BROADCAST_NEXT_TRACK_REQUEST"
        const val ACTION_BROADCAST_REPEAT_MODE_CHANGED = "com.flopster101.siliconplayer.action.BROADCAST_REPEAT_MODE_CHANGED"
        const val EXTRA_REPEAT_MODE = "extra_repeat_mode"
        const val EXTRA_OPEN_PLAYER_FROM_NOTIFICATION = "extra_open_player_from_notification"
        @Volatile
        private var isServiceAlive = false

        private fun startServiceSafely(context: Context, intent: Intent) {
            try {
                context.startService(intent)
            } catch (error: RuntimeException) {
                val blockedBackgroundStart =
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        error is IllegalStateException
                if (!blockedBackgroundStart) throw error
            }
        }

        fun syncFromUi(
            context: Context,
            path: String?,
            requestUrl: String?,
            title: String,
            artist: String,
            durationSeconds: Double,
            positionSeconds: Double,
            isPlaying: Boolean,
            preferredRepeatMode: RepeatMode,
            activeRepeatMode: RepeatMode,
            repeatModeCapabilitiesFlags: Int,
            playbackCapabilitiesFlags: Int
        ) {
            val intent = Intent(context, PlaybackService::class.java)
                .setAction(ACTION_SYNC)
                .putExtra(EXTRA_PATH, path)
                .putExtra(EXTRA_REQUEST_URL, requestUrl)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_ARTIST, artist)
                .putExtra(EXTRA_DURATION, durationSeconds)
                .putExtra(EXTRA_POSITION, positionSeconds)
                .putExtra(EXTRA_IS_PLAYING, isPlaying)
                .putExtra(EXTRA_PREFERRED_REPEAT_MODE, preferredRepeatMode.storageValue)
                .putExtra(EXTRA_REPEAT_MODE, activeRepeatMode.storageValue)
                .putExtra(EXTRA_REPEAT_CAPABILITIES, repeatModeCapabilitiesFlags)
                .putExtra(EXTRA_PLAYBACK_CAPABILITIES, playbackCapabilitiesFlags)
            val shouldStartAsForeground = path != null && isPlaying && !isServiceAlive
            if (!shouldStartAsForeground) {
                startServiceSafely(context, intent)
                return
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (error: RuntimeException) {
                val blockedForegroundStart =
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        error is ForegroundServiceStartNotAllowedException
                if (blockedForegroundStart) {
                    startServiceSafely(context, intent)
                    return
                }
                throw error
            }
        }

        fun refreshSettings(context: Context) {
            val intent = Intent(context, PlaybackService::class.java).setAction(ACTION_REFRESH_SETTINGS)
            startServiceSafely(context, intent)
        }

        fun isPlaybackServiceAlive(): Boolean = isServiceAlive
    }
}
