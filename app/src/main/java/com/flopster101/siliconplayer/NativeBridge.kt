package com.flopster101.siliconplayer

import android.content.Context
import com.flopster101.siliconplayer.data.resolveArchiveMountedCompanionPath
import com.flopster101.siliconplayer.playback.PlatformDolbyPlayer

object NativeBridge {
    const val CHANNEL_SCOPE_TEXT_STATE_STRIDE = 28
    const val CHANNEL_SCOPE_TEXT_FLAG_ACTIVE = 1 shl 0
    const val CHANNEL_SCOPE_TEXT_FLAG_AMIGA_LEFT = 1 shl 1
    const val CHANNEL_SCOPE_TEXT_FLAG_AMIGA_RIGHT = 1 shl 2

    init {
        System.loadLibrary("siliconplayer")
    }

    @Volatile
    private var appContext: Context? = null

    fun installContext(context: Context) {
        appContext = context.applicationContext
        SiliconCoreBridge.smbConfigure(context.cacheDir.absolutePath, context.filesDir.absolutePath)
        installRustSmbProvider(SiliconCoreBridge.smbProviderAddresses())
        val runtimeBaseDir = UadeRuntimeSupport.ensureInstalled(appContext!!)
        val runtimeCorePath = UadeRuntimeSupport.resolveUadeCoreExecutablePath(appContext!!)
        setUadeRuntimePaths(runtimeBaseDir ?: "", runtimeCorePath ?: "")
    }

    internal fun requireAppContext(): Context {
        return checkNotNull(appContext) { "NativeBridge context is not installed" }
    }

    private external fun installRustSmbProvider(addresses: LongArray)

    @JvmStatic
    fun resolveArchiveCompanionPathForNative(basePath: String?, requestedPath: String?): String? {
        if (appContext == null) return null
        return resolveArchiveMountedCompanionPath(
            basePath = basePath,
            requestedPath = requestedPath
        )
    }

    @JvmStatic
    fun openSmbAvioHandle(requestUri: String): Long =
        SmbAvioBridge.openHandle(requestUri)

    @JvmStatic
    fun readSmbAvioHandle(handleId: Long, offset: Long, buffer: ByteArray, length: Int): Int {
        return SmbAvioBridge.readHandle(
            handleId = handleId,
            offset = offset,
            buffer = buffer,
            length = length
        )
    }

    @JvmStatic
    fun getSmbAvioHandleSize(handleId: Long): Long = SmbAvioBridge.getHandleSize(handleId)

    @JvmStatic
    fun closeSmbAvioHandle(handleId: Long) {
        SmbAvioBridge.closeHandle(handleId)
    }

    @JvmStatic
    fun cancelActiveSmbAvioHandles() {
        SmbAvioBridge.cancelAllHandles()
    }

    external fun isAudioBackendSupported(backendId: Int): Boolean
    external fun getAudioSessionId(): Int

    external fun reconfigureStream(resumePlayback: Boolean = true)
    external fun loadAudio(path: String)
    external fun loadAudioWithDecoder(path: String, decoderName: String)

    // Path of the track currently loaded in the native decoder; used to
    // re-arm the platform core when transport starts without a fresh load.
    private var lastLoadedPath: String? = null

    // One-shot core override, consumed by the next replaceCurrentAudio.
    @Volatile
    private var forcedDecoderOneShot: String? = null

    fun prioritizeNextOpenWith(decoderName: String) {
        if (decoderName == DecoderNames.PLATFORM_DOLBY) {
            PlatformDolbyPlayer.forceForNextOpen()
            forcedDecoderOneShot = null
            return
        }
        forcedDecoderOneShot = decoderName
    }

    /** Keep the Android platform core off the next load; used by Play with... */
    @JvmStatic
    fun suppressPlatformCoreForNextOpen() {
        PlatformDolbyPlayer.suppressForNextOpen()
    }

    /** True when the Android platform core can decode [path]. */
    @JvmStatic
    fun platformDolbyClaims(path: String): Boolean = PlatformDolbyPlayer.canClaim(path)

    // Crash guard: armed synchronously around every decoder load, so it only
    // survives when the process died mid-load. A guarded path is skipped once
    // instead of re-crashing on every auto-restore.
    private fun crashGuardPrefs() = appContext?.getSharedPreferences(
        AppPreferenceKeys.PREFS_NAME,
        Context.MODE_PRIVATE
    )

    @JvmStatic
    fun isLoadCrashGuarded(path: String): Boolean {
        return crashGuardPrefs()?.getString(
            AppPreferenceKeys.SESSION_LOAD_CRASH_GUARD_PATH,
            null
        ) == path
    }

    @JvmStatic
    fun clearLoadCrashGuard() {
        crashGuardPrefs()?.edit()
            ?.remove(AppPreferenceKeys.SESSION_LOAD_CRASH_GUARD_PATH)
            ?.apply()
    }

    private fun armLoadCrashGuard(path: String) {
        crashGuardPrefs()?.edit()
            ?.putString(AppPreferenceKeys.SESSION_LOAD_CRASH_GUARD_PATH, path)
            ?.commit()
    }

    fun replaceCurrentAudio(path: String) {
        if (isLoadCrashGuarded(path)) {
            clearLoadCrashGuard()
            return
        }
        armLoadCrashGuard(path)
        try {
            val forcedDecoder = forcedDecoderOneShot
            forcedDecoderOneShot = null
            cancelActiveSmbAvioHandles()
            lastLoadedPath = path
            if (forcedDecoder == null && PlatformDolbyPlayer.consumeHandoffIfMatches(path)) {
                // Platform player already audible; reload the decoder only.
                loadAudio(path)
                PlatformDolbyPlayer.onNativeTrackLoaded(path)
                shadowRenderActive = false
                startShadowRenderIfEnabled()
                return
            }
            PlatformDolbyPlayer.onNativeTrackUnloaded()
            if (forcedDecoder != null) {
                // Forced core takes over; disarm the armed platform handoff.
                preparePlatformHandoff(null)
                loadAudioWithDecoder(path, forcedDecoder)
            } else {
                loadAudio(path)
            }
            // Probe after the decoder opens the file so the FFmpeg codec name
            // reflects the NEW track.
            PlatformDolbyPlayer.onNativeTrackLoaded(path)
        } finally {
            clearLoadCrashGuard()
        }
    }

    /** Gapless hint: platform core pre-prepares this track (null disarms). */
    @JvmStatic
    fun preparePlatformHandoff(path: String?) {
        PlatformDolbyPlayer.setNextTrackHint(path)
    }

    // Shadow-render state: true while the muted engine runs alongside the
    // platform player to feed the visualization pipeline.
    @Volatile
    private var shadowRenderActive = false
    private var shadowAlignAttempts = 0
    private var lastShadowAlignMs = 0L

    /** Called by PlatformDolbyPlayer when the platform core goes away. */
    @JvmStatic
    fun onPlatformCoreInactive() {
        shadowRenderActive = false
    }

    /**
     * Bounded re-alignment: continuous correction seek-loops and blanks
     * the visualizers (each seek stalls the render worker).
     */
    private fun alignShadowToPlatform(platformPos: Double) {
        if (!shadowRenderActive || shadowAlignAttempts >= 3) return
        if (isSeekInProgressImpl()) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastShadowAlignMs < 3000) return
        lastShadowAlignMs = now
        val enginePos = getPositionImpl()
        if (kotlin.math.abs(enginePos - platformPos) > 0.5) {
            shadowAlignAttempts++
            seekToImpl(platformPos)
        }
    }

    /** Start the muted shadow engine; no-op when already running. */
    private fun startShadowRenderIfEnabled() {
        if (!PlatformDolbyPlayer.isParallelVisEnabled()) return
        if (shadowRenderActive) return
        setOutputShadowMuted(true)
        startEngineNative()
        shadowRenderActive = true
        shadowAlignAttempts = 0
        lastShadowAlignMs = 0L
    }

    @JvmStatic
    fun startEngine() {
        if (PlatformDolbyPlayer.isActive()) {
            startShadowRenderIfEnabled()
            PlatformDolbyPlayer.redirectPlay()
            return
        }
        if (PlatformDolbyPlayer.redirectPlay()) return
        // A Dolby track can miss arming at load on transient gate state;
        // re-check so first play matches a stop->play replay.
        PlatformDolbyPlayer.reArmIfEligible(lastLoadedPath)
        PlatformDolbyPlayer.activateIfEligibleAndPlay(lastLoadedPath)
        if (PlatformDolbyPlayer.isActive()) {
            startShadowRenderIfEnabled()
            PlatformDolbyPlayer.redirectPlay()
            return
        }
        startEngineNative()
    }

    @JvmStatic
    fun startEngineWithPauseResumeFade() {
        if (PlatformDolbyPlayer.isActive()) {
            startShadowRenderIfEnabled()
            PlatformDolbyPlayer.redirectPlay()
            return
        }
        if (PlatformDolbyPlayer.redirectPlay()) return
        PlatformDolbyPlayer.reArmIfEligible(lastLoadedPath)
        PlatformDolbyPlayer.activateIfEligibleAndPlay(lastLoadedPath)
        if (PlatformDolbyPlayer.isActive()) {
            startShadowRenderIfEnabled()
            PlatformDolbyPlayer.redirectPlay()
            return
        }
        startEngineWithPauseResumeFadeNative()
    }

    @JvmStatic
    fun stopEngine() {
        if (PlatformDolbyPlayer.isActive()) {
            // Freeze the shadow engine so visualizers do not free-wheel ahead.
            if (shadowRenderActive) {
                stopEngineNative()
                shadowRenderActive = false
            }
            PlatformDolbyPlayer.redirectPause()
            return
        }
        if (PlatformDolbyPlayer.redirectPause()) return
        stopEngineNative()
    }

    @JvmStatic
    fun stopEngineWithPauseResumeFade() {
        if (PlatformDolbyPlayer.isActive()) {
            if (shadowRenderActive) {
                stopEngineNative()
                shadowRenderActive = false
            }
            PlatformDolbyPlayer.redirectPause()
            return
        }
        if (PlatformDolbyPlayer.redirectPause()) return
        stopEngineWithPauseResumeFadeNative()
    }

    /** Start/stop the shadow engine when the vis source changes mid-track. */
    @JvmStatic
    fun refreshShadowRenderForVisSourceChange() {
        if (!PlatformDolbyPlayer.isActive()) return
        if (PlatformDolbyPlayer.isParallelVisEnabled()) {
            setOutputShadowMuted(true)
            if (PlatformDolbyPlayer.isPlaying() && !shadowRenderActive) {
                startShadowRenderIfEnabled()
                seekToImpl(PlatformDolbyPlayer.positionSeconds())
            }
        } else {
            setOutputShadowMuted(false)
            if (shadowRenderActive) {
                stopEngineNative()
                shadowRenderActive = false
            }
        }
    }

    @JvmStatic
    fun releaseCurrentDecoder() {
        shadowRenderActive = false
        PlatformDolbyPlayer.onNativeTrackUnloaded()
        releaseCurrentDecoderNative()
    }

    // Public (not internal): internal externals get Kotlin module-name
    // mangling in JNI ("$app" suffix) and would not bind to their C symbols.
    external fun startEngineNative()
    external fun seekToImpl(seconds: Double)

    @JvmStatic
    fun isEnginePlaying(): Boolean =
        if (PlatformDolbyPlayer.isActive()) PlatformDolbyPlayer.isPlaying() else isEnginePlayingImpl()

    @JvmStatic
    fun getDuration(): Double =
        if (PlatformDolbyPlayer.isActive()) {
            PlatformDolbyPlayer.durationSeconds().takeIf { it > 0.0 } ?: getDurationImpl()
        } else getDurationImpl()

    @JvmStatic
    fun getPosition(): Double =
        if (PlatformDolbyPlayer.isActive()) {
            val platformPos = PlatformDolbyPlayer.positionSeconds()
            alignShadowToPlatform(platformPos)
            platformPos
        } else getPositionImpl()

    @JvmStatic
    fun consumeNaturalEndEvent(): Boolean =
        if (PlatformDolbyPlayer.isActive()) PlatformDolbyPlayer.consumeNaturalEnd()
        else consumeNaturalEndEventImpl()

    @JvmStatic
    fun consumeDecoderNoticeEvent(): Pair<String, String>? =
        if (PlatformDolbyPlayer.isActive()) null else consumeDecoderNoticeEventImpl()?.let {
            if (it.size < 2) null else it[0] to it[1]
        }

    @JvmStatic
    fun consumeDecoderFallbackEvent(): Pair<String, String>? =
        if (PlatformDolbyPlayer.isActive()) null else consumeDecoderFallbackEventImpl()?.let {
            if (it.size < 2) null else it[0] to it[1]
        }

    @JvmStatic
    fun consumeTransportErrorEvent(): Boolean =
        if (PlatformDolbyPlayer.isActive()) false
        else consumeTransportErrorEventImpl()

    @JvmStatic
    fun seekTo(seconds: Double) {
        if (PlatformDolbyPlayer.isActive()) {
            if (shadowRenderActive) {
                // Keep the shadow engine aligned with the platform player.
                seekToImpl(seconds)
            }
            PlatformDolbyPlayer.seekTo(seconds)
            return
        }
        seekToImpl(seconds)
    }

    @JvmStatic
    fun isSeekInProgress(): Boolean =
        if (PlatformDolbyPlayer.isActive()) false else isSeekInProgressImpl()

    external fun startEngineWithPauseResumeFadeNative()
    external fun stopEngineNative()
    external fun stopEngineWithPauseResumeFadeNative()
    external fun getDurationImpl(): Double
    external fun getPositionImpl(): Double
    external fun consumeNaturalEndEventImpl(): Boolean
    external fun consumeTransportErrorEventImpl(): Boolean
    external fun consumeDecoderFallbackEventImpl(): Array<String>?
    external fun consumeDecoderNoticeEventImpl(): Array<String>?
    external fun isEnginePlayingImpl(): Boolean
    external fun isSeekInProgressImpl(): Boolean
    external fun releaseCurrentDecoderNative()

    external fun setFastTrackSwitchStartupHint(enabled: Boolean)
    external fun getSupportedExtensions(): Array<String>
    external fun probeTrackMetadata(path: String, subtuneIndex: Int): Array<String?>?

    data class TrackMetadataProbeResult(
        val title: String?,
        val artist: String?,
        val album: String?,
        val durationSeconds: Double?
    )

    fun probeMetadata(path: String, subtuneIndex: Int = -1): TrackMetadataProbeResult? {
        val result = runCatching { probeTrackMetadata(path, subtuneIndex) }.getOrNull() ?: return null
        val title = result.getOrNull(0)?.trim()?.takeIf { it.isNotBlank() }
        val artist = result.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        val album = result.getOrNull(2)?.trim()?.takeIf { it.isNotBlank() }
        val durationSeconds = result.getOrNull(3)?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
        return TrackMetadataProbeResult(title, artist, album, durationSeconds)
    }

    external fun probeTrackArtwork(path: String): ByteArray?

    fun probeArtwork(path: String): ByteArray? =
        runCatching { probeTrackArtwork(path) }.getOrNull()

    external fun setLooping(enabled: Boolean)
    external fun setRepeatMode(mode: Int)
    external fun getTrackTitle(): String
    external fun getTrackArtist(): String
    external fun getTrackComposer(): String
    external fun getTrackGenre(): String
    external fun getTrackAlbum(): String
    external fun getTrackYear(): String
    external fun getTrackDate(): String
    external fun getTrackCopyright(): String
    external fun getTrackComment(): String
    external fun getTrackSampleRate(): Int
    external fun hasNativeSampleRate(): Boolean
    external fun getTrackChannelCount(): Int
    external fun getTrackBitDepth(): Int
    external fun getTrackBitDepthLabel(): String
    external fun getRepeatModeCapabilities(): Int
    external fun getPlaybackCapabilities(): Int
    external fun getTimelineMode(): Int
    @JvmStatic
    fun getCurrentDecoderName(): String =
        if (PlatformDolbyPlayer.isActive()) DecoderNames.PLATFORM_DOLBY
        else getCurrentDecoderNameImpl()

    /** Name of the platform codec actually allocated by the Dolby core, if any. */
    @JvmStatic
    fun getPlatformDecoderCodecName(): String = PlatformDolbyPlayer.codecName()

    @JvmStatic
    external fun setOutputShadowMuted(muted: Boolean)

    @JvmStatic
    external fun pushExternalVisualizationSamples(samples: FloatArray, count: Int, vuLevel: Float)

    external fun getCurrentDecoderNameImpl(): String

    external fun getSubtuneCount(): Int
    external fun getCurrentSubtuneIndex(): Int
    external fun selectSubtune(index: Int): Boolean
    external fun getSubtuneTitle(index: Int): String
    external fun getSubtuneArtist(index: Int): String
    external fun getSubtuneDurationSeconds(index: Int): Double
    external fun getDecoderRenderSampleRateHz(): Int
    external fun getOutputStreamSampleRateHz(): Int
    external fun getCurrentFormatLabel(): String
    external fun getOpenMptModuleTypeLong(): String
    external fun getOpenMptTracker(): String
    external fun getOpenMptSongMessage(): String
    external fun getOpenMptOrderCount(): Int
    external fun getOpenMptPatternCount(): Int
    external fun getOpenMptInstrumentCount(): Int
    external fun getOpenMptSampleCount(): Int
    external fun getOpenMptInstrumentNames(): String
    external fun getOpenMptSampleNames(): String
    external fun getXmpInstrumentNames(): String
    external fun getXmpSampleNames(): String
    external fun getXmpFormatName(): String
    external fun getXmpSongMessage(): String
    external fun getXmpModuleMd5(): String
    external fun getXmpMixerName(): String
    external fun getXmpChannelCount(): Int
    external fun getXmpOrderCount(): Int
    external fun getXmpPatternCount(): Int
    external fun getXmpTrackCount(): Int
    external fun getXmpInstrumentCount(): Int
    external fun getXmpSampleCount(): Int
    external fun getXmpInitialSpeed(): Int
    external fun getXmpInitialBpm(): Int
    external fun getXmpRestartPosition(): Int
    external fun getXmpCurrentOrder(): Int
    external fun getXmpCurrentPattern(): Int
    external fun getXmpCurrentRow(): Int
    external fun getXmpCurrentTick(): Int
    external fun getXmpCurrentSpeed(): Int
    external fun getXmpCurrentBpm(): Int
    external fun getXmpLoopCount(): Int
    external fun getUfmodInfo(name: String): Int
    external fun getAyflyFormatName(): String
    external fun getAyflyChipName(): String
    external fun getAyflyPlayerName(): String
    external fun getAyflyMixerName(): String
    external fun getAyflyChannelCount(): Int
    external fun getAyflyLoopPointMs(): Int
    external fun getAyflySubsongCount(): Int
    external fun getAyflyCurrentSubsong(): Int
    external fun getAyflyInterruptHz(): Int
    external fun getOpenMptChannelVuLevels(): FloatArray
    external fun getChannelScopeSamples(samplesPerChannel: Int): FloatArray
    // Debug overlay: [draws/s, updates/s, stale %, static %, rewinds/s]
    // for the channel-scope fetch path; resets its window on read.
    external fun getChannelScopeCadence(): IntArray
    external fun getChannelScopeTextState(maxChannels: Int): IntArray
    // Decoder generation; flips before every decoder swap.
    external fun getChannelScopeDataSerial(): Long
    external fun computeChannelScopeTriggers(
        flatScopeData: FloatArray,
        samplesPerChannel: Int,
        numChannels: Int,
        triggerModeNative: Int,
        algorithmMode: Int,
        triggerWidthSamples: Int,
        sampleRateHz: Int
    ): IntArray
    external fun resetChannelScopeTriggers()
    external fun getVgmGameName(): String
    external fun getVgmSystemName(): String
    external fun getVgmReleaseDate(): String
    external fun getVgmEncodedBy(): String
    external fun getVgmNotes(): String
    external fun getVgmFileVersion(): String
    external fun getVgmDeviceCount(): Int
    external fun getVgmUsedChipList(): String
    external fun getVgmHasLoopPoint(): Boolean
    external fun getFfmpegCodecName(): String
    external fun getFfmpegContainerName(): String
    external fun getFfmpegSampleFormatName(): String
    external fun getFfmpegChannelLayoutName(): String
    external fun getFfmpegEncoderName(): String
    external fun getGmeSystemName(): String
    external fun getGmeGameName(): String
    external fun getGmeCopyright(): String
    external fun getGmeComment(): String
    external fun getGmeDumper(): String
    external fun getGmeTrackCount(): Int
    external fun getGmeVoiceCount(): Int
    external fun getGmeHasLoopPoint(): Boolean
    external fun getGmeLoopStartMs(): Int
    external fun getGmeLoopLengthMs(): Int
    external fun getLazyUsf2GameName(): String
    external fun getLazyUsf2Copyright(): String
    external fun getLazyUsf2Year(): String
    external fun getLazyUsf2UsfBy(): String
    external fun getLazyUsf2LengthTag(): String
    external fun getLazyUsf2FadeTag(): String
    external fun getLazyUsf2EnableCompare(): Boolean
    external fun getLazyUsf2EnableFifoFull(): Boolean
    external fun getVio2sfGameName(): String
    external fun getVio2sfCopyright(): String
    external fun getVio2sfYear(): String
    external fun getVio2sfComment(): String
    external fun getVio2sfLengthTag(): String
    external fun getVio2sfFadeTag(): String
    external fun getLibupseGameName(): String
    external fun getLibupseCopyright(): String
    external fun getLibupseYear(): String
    external fun getLibupseComment(): String
    external fun getLibupseLengthTag(): String
    external fun getLibupseFadeTag(): String
    external fun getViogsfGameName(): String
    external fun getViogsfCopyright(): String
    external fun getViogsfYear(): String
    external fun getViogsfComment(): String
    external fun getViogsfLengthTag(): String
    external fun getViogsfFadeTag(): String
    external fun getNezplugppCopyright(): String
    external fun getNezplugppDetail(): String
    external fun getNezplugppFormat(): String
    external fun getNezplugppSongVoices(): String
    external fun getNezplugppSubtuneInfo(): String
    external fun getFluidsynthFormat(): String
    external fun getFluidsynthSoundfont(): String
    external fun getFluidsynthDivision(): String
    external fun getFluidsynthChannelsUsed(): String
    external fun getFluidsynthLoopInfo(): String
    external fun getFluidsynthTracks(): Int
    external fun getSidFormatName(): String
    external fun getSidClockName(): String
    external fun getSidSpeedName(): String
    external fun getSidCompatibilityName(): String
    external fun getSidBackendName(): String
    external fun getSidChipCount(): Int
    external fun getSidModelSummary(): String
    external fun getSidCurrentModelSummary(): String
    external fun getSidBaseAddressSummary(): String
    external fun getSidCommentSummary(): String
    external fun getSc68FormatName(): String
    external fun getSc68HardwareName(): String
    external fun getSc68PlatformName(): String
    external fun getSc68ReplayName(): String
    external fun getSc68ReplayRateHz(): Int
    external fun getSc68TrackCount(): Int
    external fun getSc68AlbumName(): String
    external fun getSc68Year(): String
    external fun getSc68Ripper(): String
    external fun getSc68Converter(): String
    external fun getSc68Timer(): String
    external fun getSc68CanAsid(): Boolean
    external fun getSc68UsesYm(): Boolean
    external fun getSc68UsesSte(): Boolean
    external fun getSc68UsesAmiga(): Boolean
    external fun getAdplugDescription(): String
    external fun getAdplugPatternCount(): Int
    external fun getAdplugCurrentPattern(): Int
    external fun getAdplugOrderCount(): Int
    external fun getAdplugCurrentOrder(): Int
    external fun getAdplugCurrentRow(): Int
    external fun getAdplugCurrentSpeed(): Int
    external fun getAdplugInstrumentCount(): Int
    external fun getAdplugInstrumentNames(): String
    external fun getHivelyFormatName(): String
    external fun getHivelyFormatVersion(): Int
    external fun getHivelyPositionCount(): Int
    external fun getHivelyRestartPosition(): Int
    external fun getHivelyTrackLengthRows(): Int
    external fun getHivelyTrackCount(): Int
    external fun getHivelyInstrumentCount(): Int
    external fun getHivelySpeedMultiplier(): Int
    external fun getHivelyCurrentPosition(): Int
    external fun getHivelyCurrentRow(): Int
    external fun getHivelyCurrentTempo(): Int
    external fun getHivelyMixGainPercent(): Int
    external fun getHivelyInstrumentNames(): String
    external fun getKlystrackFormatName(): String
    external fun getKlystrackTrackCount(): Int
    external fun getKlystrackInstrumentCount(): Int
    external fun getKlystrackSongLengthRows(): Int
    external fun getKlystrackCurrentRow(): Int
    external fun getKlystrackInstrumentNames(): String
    external fun getFurnaceInstrumentNames(): String
    external fun getDnfamitrackerInstrumentNames(): String
    external fun getDnfamitrackerSampleNames(): String
    external fun getDnfamitrackerFormatName(): String
    external fun getDnfamitrackerSystemName(): String
    external fun getDnfamitrackerExpansionChips(): String
    external fun getDnfamitrackerCurrentSongTitle(): String
    external fun getDnfamitrackerSongChannelCount(): Int
    external fun getDnfamitrackerSongCount(): Int
    external fun getDnfamitrackerFrameCount(): Int
    external fun getDnfamitrackerRowsPerPattern(): Int
    external fun getDnfamitrackerSongSpeed(): Int
    external fun getDnfamitrackerSongTempo(): Int
    external fun getDnfamitrackerCurrentFrame(): Int
    external fun getDnfamitrackerCurrentRow(): Int
    external fun getFurnaceSampleNames(): String
    external fun getFurnaceFormatName(): String
    external fun getFurnaceSongVersion(): Int
    external fun getFurnaceSystemName(): String
    external fun getFurnaceSystemNames(): String
    external fun getFurnaceSystemCount(): Int
    external fun getFurnaceSongChannelCount(): Int
    external fun getFurnaceInstrumentCount(): Int
    external fun getFurnaceWavetableCount(): Int
    external fun getFurnaceSampleCount(): Int
    external fun getFurnaceOrderCount(): Int
    external fun getFurnaceRowsPerPattern(): Int
    external fun getFurnaceCurrentOrder(): Int
    external fun getFurnaceCurrentRow(): Int
    external fun getFurnaceCurrentTick(): Int
    external fun getFurnaceCurrentSpeed(): Int
    external fun getFurnaceGrooveLength(): Int
    external fun getFurnaceCurrentHz(): Float
    external fun getUadeFormatName(): String
    external fun getUadeModuleName(): String
    external fun getUadePlayerName(): String
    external fun getUadeModuleFileName(): String
    external fun getUadePlayerFileName(): String
    external fun getUadeModuleMd5(): String
    external fun getUadeDetectionExtension(): String
    external fun getUadeDetectedFormatName(): String
    external fun getUadeDetectedFormatVersion(): String
    external fun getUadeDetectionByContent(): Boolean
    external fun getUadeDetectionIsCustom(): Boolean
    external fun getUadeSubsongMin(): Int
    external fun getUadeSubsongMax(): Int
    external fun getUadeSubsongDefault(): Int
    external fun getUadeCurrentSubsong(): Int
    external fun getUadeModuleBytes(): Long
    external fun getUadeSongBytes(): Long
    external fun getUadeSubsongBytes(): Long
    external fun getTrackBitrate(): Long
    external fun isTrackVBR(): Boolean
    external fun getAudioBackendLabel(): String
    external fun getStreamBurstFrames(): Int
    external fun setBitPerfectMode(enabled: Boolean)
    external fun setUacSettlePilotTone(enabled: Boolean)
    external fun isBitPerfectActive(): Boolean
    external fun setCoreOutputSampleRate(coreName: String, sampleRateHz: Int)
    external fun setCoreOption(coreName: String, optionName: String, optionValue: String)
    external fun getCoreCapabilities(coreName: String): Int
    external fun getCoreRepeatModeCapabilities(coreName: String): Int
    external fun getCoreTimelineMode(coreName: String): Int
    external fun getCoreOptionApplyPolicy(coreName: String, optionName: String): Int
    external fun getCoreFixedSampleRateHz(coreName: String): Int
    external fun setAudioPipelineConfig(
        backendPreference: Int,
        performanceMode: Int,
        bufferPreset: Int,
        resamplerPreference: Int,
        allowFallback: Boolean
    )
    external fun setBackgroundPlaybackMode(enabled: Boolean)
    external fun setEndFadeApplyToAllTracks(enabled: Boolean)
    external fun setEndFadeDurationMs(durationMs: Int)
    external fun setEndFadeCurve(curve: Int)
    external fun getVisualizationWaveformScope(channelIndex: Int, windowMs: Int, triggerMode: Int): FloatArray
    external fun getVisualizationBars(): FloatArray
    external fun getVisualizationVuLevels(): FloatArray
    external fun getVisualizationChannelCount(): Int
    external fun attachAudioEngineToVisualizer(visHandle: Long)
    external fun setChannelScopeVisualizerActive(active: Boolean)

    // Gain control methods
    external fun setMasterGain(gainDb: Float)
    external fun setPluginGain(gainDb: Float)
    external fun setSongGain(gainDb: Float)
    external fun setForceMono(enabled: Boolean)
    external fun setOutputLimiterEnabled(enabled: Boolean)
    external fun setLookaheadClipperMode(mode: Int)
    external fun setMultiChannelOutputMode(mode: Int)
    external fun setEffectChain(chainJson: String)
    external fun getEffectChain(): String
    external fun setSpatializerConfig(configJson: String)
    external fun getSpatializerConfig(): String
    external fun getEffectDescriptorsJson(): String
    external fun setDspBassEnabled(enabled: Boolean)
    external fun setDspBassDepth(depth: Int)
    external fun setDspBassRange(range: Int)
    external fun setDspSurroundEnabled(enabled: Boolean)
    external fun setDspSurroundDepth(depth: Int)
    external fun setDspSurroundDelayMs(delayMs: Int)
    external fun setDspReverbEnabled(enabled: Boolean)
    external fun setDspReverbDepth(depth: Int)
    external fun setDspReverbPreset(preset: Int)
    external fun setDspBitCrushEnabled(enabled: Boolean)
    external fun setDspBitCrushBits(bits: Int)
    external fun getMasterGain(): Float
    external fun getPluginGain(): Float
    external fun getSongGain(): Float
    external fun getForceMono(): Boolean
    external fun getDspBassEnabled(): Boolean
    external fun getDspBassDepth(): Int
    external fun getDspBassRange(): Int
    external fun getDspSurroundEnabled(): Boolean
    external fun getDspSurroundDepth(): Int
    external fun getDspSurroundDelayMs(): Int
    external fun getDspReverbEnabled(): Boolean
    external fun getDspReverbDepth(): Int
    external fun getDspReverbPreset(): Int
    external fun getDspBitCrushEnabled(): Boolean
    external fun getDspBitCrushBits(): Int
    external fun setMasterChannelMute(channelIndex: Int, enabled: Boolean)
    external fun setMasterChannelSolo(channelIndex: Int, enabled: Boolean)
    external fun getMasterChannelMute(channelIndex: Int): Boolean
    external fun getMasterChannelSolo(channelIndex: Int): Boolean
    external fun getDecoderToggleChannelNames(): Array<String>
    external fun getDecoderToggleChannelAvailability(): BooleanArray
    external fun setDecoderToggleChannelMuted(channelIndex: Int, enabled: Boolean)
    external fun getDecoderToggleChannelMuted(channelIndex: Int): Boolean
    external fun clearDecoderToggleChannelMutes()

    // Decoder Registry management methods
    external fun getRegisteredDecoderNames(): Array<String>
    external fun getDecoderClaimantsForFile(path: String): Array<String>
    external fun getDecoderExtensionSupportersForFile(path: String): Array<String>
    external fun setDecoderEnabled(decoderName: String, enabled: Boolean)
    external fun isDecoderEnabled(decoderName: String): Boolean
    external fun setDecoderPriority(decoderName: String, priority: Int)
    external fun getDecoderPriority(decoderName: String): Int
    external fun getDecoderDefaultPriority(decoderName: String): Int
    external fun getDecoderSupportedExtensions(decoderName: String): Array<String>
    external fun getDecoderEnabledExtensions(decoderName: String): Array<String>
    external fun setDecoderEnabledExtensions(decoderName: String, extensions: Array<String>)
    external fun hasDecoderExtensionOverride(decoderName: String): Boolean
    external fun decoderSupportsFeature(decoderName: String, feature: String): Boolean
    external fun getChannelScopeTextCapabilities(decoderName: String): Int
    external fun setUadeRuntimePaths(baseDir: String, uadeCorePath: String)

    external fun setOfflineRenderMode(enabled: Boolean)
    external fun setOfflineLoopPointRepeatPasses(passes: Int)
    external fun getOfflineLoopPointWrapCount(): Int
    external fun renderOfflineAudioFrames(samples: FloatArray, frames: Int, sampleRateHz: Int): Int
    external fun stopEngineSyncNative()
    external fun teardownOutputStream()
}
