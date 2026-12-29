package com.flopster101.siliconplayer.ui.xml.shell

import android.content.Context
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.AudioBackendPreference
import com.flopster101.siliconplayer.AudioBufferPreset
import com.flopster101.siliconplayer.AudioPerformanceMode
import com.flopster101.siliconplayer.AudioResamplerPreference
import com.flopster101.siliconplayer.BitPerfectCoordinator
import com.flopster101.siliconplayer.BitPerfectDriverMethod
import com.flopster101.siliconplayer.LookaheadClipperMode
import com.flopster101.siliconplayer.MultiChannelOutputMode
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.platform.CorePreferences
import com.flopster101.siliconplayer.usb.UacDriverCoordinator

internal fun resolveAudioPerformanceMode(
    prefs: CorePreferences,
    backend: AudioBackendPreference
): AudioPerformanceMode {
    val scoped = prefs.getString(AppPreferenceKeys.audioPerformanceModeForBackend(backend), null)
    val fallback = if (backend == AudioBackendPreference.AAudio || backend == AudioBackendPreference.Auto) {
        prefs.getString(AppPreferenceKeys.AUDIO_PERFORMANCE_MODE, null)
    } else {
        null
    }
    return AudioPerformanceMode.fromStorage(scoped ?: fallback)
}

internal fun resolveAudioBufferPreset(
    prefs: CorePreferences,
    backend: AudioBackendPreference
): AudioBufferPreset {
    val scoped = prefs.getString(AppPreferenceKeys.audioBufferPresetForBackend(backend), null)
    val fallback = if (backend == AudioBackendPreference.AAudio || backend == AudioBackendPreference.Auto) {
        prefs.getString(AppPreferenceKeys.AUDIO_BUFFER_PRESET, null)
    } else {
        null
    }
    return AudioBufferPreset.fromStorage(scoped ?: fallback)
}

internal fun applyAudioPipelineSettingsToNative(prefs: CorePreferences) {
    val backend = AudioBackendPreference.fromStorage(
        prefs.getString(AppPreferenceKeys.AUDIO_BACKEND_PREFERENCE, null)
    )
    val perfMode = resolveAudioPerformanceMode(prefs, backend)
    val bufferPreset = resolveAudioBufferPreset(prefs, backend)
    val resampler = AudioResamplerPreference.fromStorage(
        prefs.getString(AppPreferenceKeys.AUDIO_RESAMPLER_PREFERENCE, null)
    )
    val allowFallback = prefs.getBoolean(AppPreferenceKeys.AUDIO_ALLOW_BACKEND_FALLBACK, true)
    val outputLimiter = prefs.getBoolean(
        AppPreferenceKeys.AUDIO_OUTPUT_LIMITER_ENABLED,
        AppDefaults.AudioProcessing.outputLimiterEnabled
    )
    val clipper = LookaheadClipperMode.fromStorage(
        prefs.getString(
            AppPreferenceKeys.AUDIO_LOOKAHEAD_CLIPPER_MODE,
            AppDefaults.AudioProcessing.lookaheadClipperMode.storageValue
        )
    )
    val multiChannel = MultiChannelOutputMode.fromStorage(
        prefs.getString(
            AppPreferenceKeys.AUDIO_MULTI_CHANNEL_OUTPUT_MODE,
            AppDefaults.OutputPipeline.multiChannelOutputMode.storageValue
        )
    )
    runCatching {
        NativeBridge.setOutputLimiterEnabled(outputLimiter)
        NativeBridge.setLookaheadClipperMode(clipper.nativeValue)
        NativeBridge.setMultiChannelOutputMode(multiChannel.nativeValue)
        NativeBridge.setAudioPipelineConfig(
            backendPreference = backend.nativeValue,
            performanceMode = perfMode.nativeValue,
            bufferPreset = bufferPreset.nativeValue,
            resamplerPreference = resampler.nativeValue,
            allowFallback = allowFallback
        )
    }
}

internal suspend fun prepareBitPerfectForPlayback(
    context: Context,
    prefs: CorePreferences,
    targetRateHz: Int
): Boolean {
    val bitPerfectEnabled = prefs.getBoolean(AppPreferenceKeys.BIT_PERFECT_USB_AUDIO, false)
    val driverMethod = BitPerfectDriverMethod.fromStorage(
        prefs.getString(AppPreferenceKeys.BIT_PERFECT_DRIVER_METHOD, null)
    )
    if (!bitPerfectEnabled) {
        UacDriverCoordinator.close()
        BitPerfectCoordinator.clearBitPerfectMixer(context)
        runCatching { NativeBridge.setBitPerfectMode(false) }
        return true
    }
    if (driverMethod == BitPerfectDriverMethod.DirectUac) {
        return UacDriverCoordinator.ensureUacReadyForPlayback(context)
    }
    if (BitPerfectCoordinator.isBitPerfectPlatformSupported()) {
        val usbDevice = BitPerfectCoordinator.findConnectedUsbAudioDevice(context)
        if (usbDevice != null) {
            val rate = targetRateHz.takeIf { it > 0 } ?: 48000
            BitPerfectCoordinator.setPreferredBitPerfectMixer(context, usbDevice, rate)
            runCatching { NativeBridge.setBitPerfectMode(true) }
        } else {
            BitPerfectCoordinator.clearBitPerfectMixer(context)
            runCatching { NativeBridge.setBitPerfectMode(false) }
        }
    } else {
        BitPerfectCoordinator.clearBitPerfectMixer(context)
        runCatching { NativeBridge.setBitPerfectMode(false) }
    }
    return true
}
