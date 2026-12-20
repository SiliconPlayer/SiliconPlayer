package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.CorePreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.flopster101.siliconplayer.audio.applyEffectChainToNative
import com.flopster101.siliconplayer.audio.applySpatializerConfigToNative
import com.flopster101.siliconplayer.audio.readGlobalEffectChain
import com.flopster101.siliconplayer.audio.readSpatializerConfig
import com.flopster101.siliconplayer.platform.AndroidAppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun AppNavigationStartupEffects(
    prefs: CorePreferences,
    defaultScopeTextSizeSp: Int,
    recentFoldersLimit: Int,
    recentFilesLimit: Int,
    recentFolders: List<RecentPathEntry>,
    recentPlayedFiles: List<RecentPathEntry>,
    onFfmpegCapabilitiesChanged: (Int) -> Unit,
    onOpenMptCapabilitiesChanged: (Int) -> Unit,
    onVgmPlayCapabilitiesChanged: (Int) -> Unit,
    onMasterVolumeDbChanged: (Float) -> Unit,
    onPluginVolumeDbChanged: (Float) -> Unit,
    onForceMonoChanged: (Boolean) -> Unit,
    onRecentFoldersLimitChanged: (Int) -> Unit,
    onRecentFilesLimitChanged: (Int) -> Unit,
    onRecentFoldersChanged: (List<RecentPathEntry>) -> Unit,
    onRecentPlayedFilesChanged: (List<RecentPathEntry>) -> Unit
) {
    LaunchedEffect(prefs, defaultScopeTextSizeSp) {
        if (!prefs.contains(AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_SIZE_SP)) {
            prefs.edit()
                .putInt(
                    AppPreferenceKeys.VISUALIZATION_CHANNEL_SCOPE_TEXT_SIZE_SP,
                    defaultScopeTextSizeSp
                )
                .apply()
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            onFfmpegCapabilitiesChanged(NativeBridge.getCoreCapabilities(DecoderNames.FFMPEG))
            onOpenMptCapabilitiesChanged(NativeBridge.getCoreCapabilities(DecoderNames.LIB_OPEN_MPT))
            onVgmPlayCapabilitiesChanged(NativeBridge.getCoreCapabilities(DecoderNames.VGM_PLAY))
        }
    }

    LaunchedEffect(Unit) {
        val appPrefs = AndroidAppPreferences(prefs)
        val masterVolumeDb = prefs.getFloat(AppPreferenceKeys.AUDIO_MASTER_VOLUME_DB, 0f)
        val globalChain = readGlobalEffectChain(appPrefs)
        val outputLimiterEnabled = prefs.getBoolean(
            AppPreferenceKeys.AUDIO_OUTPUT_LIMITER_ENABLED,
            AppDefaults.AudioProcessing.outputLimiterEnabled
        )
        val lookaheadClipperMode = LookaheadClipperMode.fromStorage(
            prefs.getString(
                AppPreferenceKeys.AUDIO_LOOKAHEAD_CLIPPER_MODE,
                AppDefaults.AudioProcessing.lookaheadClipperMode.storageValue
            )
        )
        val multiChannelOutputMode = MultiChannelOutputMode.fromStorage(
            prefs.getString(
                AppPreferenceKeys.AUDIO_MULTI_CHANNEL_OUTPUT_MODE,
                AppDefaults.OutputPipeline.multiChannelOutputMode.storageValue
            )
        )

        onMasterVolumeDbChanged(masterVolumeDb)
        onPluginVolumeDbChanged(0f)
        onForceMonoChanged(globalChain.master.mono)
        NativeBridge.setMasterGain(masterVolumeDb)
        NativeBridge.setPluginGain(0f)
        NativeBridge.setOutputLimiterEnabled(outputLimiterEnabled)
        NativeBridge.setLookaheadClipperMode(lookaheadClipperMode.nativeValue)
        NativeBridge.setMultiChannelOutputMode(multiChannelOutputMode.nativeValue)
        applyEffectChainToNative(globalChain)
        applySpatializerConfigToNative(readSpatializerConfig(appPrefs))
        // Android applies enumerated settings via LaunchedEffects, but cores
        // whose options live only in the applier table (e.g. FluidSynth's
        // SoundFonts) would otherwise cold-start with native defaults.
        pushStoredCorePreferencesToNative(appPrefs)

        withContext(Dispatchers.IO) {
            loadPluginConfigurations(prefs)
        }
    }

    LaunchedEffect(recentFoldersLimit) {
        val clamped = recentFoldersLimit.coerceIn(1, RECENTS_LIMIT_MAX)
        if (clamped != recentFoldersLimit) {
            onRecentFoldersLimitChanged(clamped)
            return@LaunchedEffect
        }
        prefs.edit().putInt(AppPreferenceKeys.RECENT_FOLDERS_LIMIT, clamped).apply()
        val trimmed = recentFolders.take(clamped)
        if (trimmed.size != recentFolders.size) {
            onRecentFoldersChanged(trimmed)
        }
        writeRecentEntries(prefs, AppPreferenceKeys.RECENT_FOLDERS, trimmed, clamped)
    }

    LaunchedEffect(recentFilesLimit) {
        val clamped = recentFilesLimit.coerceIn(1, RECENTS_LIMIT_MAX)
        if (clamped != recentFilesLimit) {
            onRecentFilesLimitChanged(clamped)
            return@LaunchedEffect
        }
        prefs.edit().putInt(AppPreferenceKeys.RECENT_PLAYED_FILES_LIMIT, clamped).apply()
        val trimmed = recentPlayedFiles.take(clamped)
        if (trimmed.size != recentPlayedFiles.size) {
            onRecentPlayedFilesChanged(trimmed)
        }
        writeRecentEntries(
            prefs,
            AppPreferenceKeys.RECENT_PLAYED_FILES,
            trimmed,
            clamped,
            prefs.getBoolean(AppPreferenceKeys.RECENTS_PER_SUBTUNE_ROWS, false)
        )
    }
}
