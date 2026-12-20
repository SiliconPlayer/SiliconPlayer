package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.CorePreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import java.util.Locale

@Composable
internal fun AppNavigationCoreEffects(
    prefs: CorePreferences,
    ffmpegCoreSampleRateHz: Int,
    ffmpegGaplessRepeatTrack: Boolean,
    openMptCoreSampleRateHz: Int,
    vgmPlayCoreSampleRateHz: Int,
    gmeCoreSampleRateHz: Int,
    crsidCoreSampleRateHz: Int,
    sidPlayFpCoreSampleRateHz: Int,
    lazyUsf2CoreSampleRateHz: Int,
    adPlugCoreSampleRateHz: Int,
    hivelyTrackerCoreSampleRateHz: Int,
    klystrackCoreSampleRateHz: Int,
    dnfamitrackerCoreSampleRateHz: Int,
    furnaceCoreSampleRateHz: Int,
    uadeCoreSampleRateHz: Int,
    xmpCoreSampleRateHz: Int,
    ufmodCoreSampleRateHz: Int,
    fluidsynthCoreSampleRateHz: Int,
    adPlugOplEngine: Int,
    xmpInterpolation: Int,
    xmpStereoSeparationPercent: Int,
    xmpAmigaStereoSeparationPercent: Int,
    xmpAmigaModel: Int,
    ayflyCoreSampleRateHz: Int,
    ayflyOversample: Int,
    ayflyChipType: Int,
    ayflyMixType: Int,
    ayflyIntFreq: Int,
    ayflyStereoSeparationPercent: Int,
    lazyUsf2UseHleAudio: Boolean,
    vio2sfInterpolationQuality: Int,
    sc68SamplingRateHz: Int,
    sc68Asid: Int,
    sc68DefaultTimeSeconds: Int,
    sc68YmEngine: Int,
    sc68YmVolModel: Int,
    sc68AmigaFilter: Boolean,
    sc68AmigaBlend: Int,
    sc68AmigaClock: Int,
    uadeFilterEnabled: Boolean,
    uadeNtscMode: Boolean,
    uadePanningMode: Int,
    hivelyTrackerPanningMode: Int,
    hivelyTrackerMixGainPercent: Int,
    klystrackPlayerQuality: Int,
    dnfamitrackerSeekExact: Boolean,
    dnfamitrackerScopeDcBlock: Boolean,
    furnaceScopeDcBlock: Boolean,
    furnaceYm2612Core: Int,
    furnaceSnCore: Int,
    furnaceNesCore: Int,
    furnaceC64Core: Int,
    furnaceGbQuality: Int,
    furnaceDsidQuality: Int,
    furnaceAyCore: Int,
    crsidClockMode: Int,
    crsidSidModelMode: Int,
    crsidQualityMode: Int,
    crsidFilter6581Preset: Int,
    sidPlayFpBackend: Int,
    sidPlayFpClockMode: Int,
    sidPlayFpSidModelMode: Int,
    sidPlayFpFilter6581Enabled: Boolean,
    sidPlayFpFilter8580Enabled: Boolean,
    sidPlayFpDigiBoost8580: Boolean,
    sidPlayFpFilterCurve6581Percent: Int,
    sidPlayFpFilterRange6581Percent: Int,
    sidPlayFpFilterCurve8580Percent: Int,
    sidPlayFpReSidFpFastSampling: Boolean,
    sidPlayFpReSidFpCombinedWaveformsStrength: Int,
    gmeTempoPercent: Int,
    gmeStereoSeparationPercent: Int,
    gmeEchoEnabled: Boolean,
    gmeAccuracyEnabled: Boolean,
    gmeEqTrebleDecibel: Int,
    gmeEqBassHz: Int,
    gmeSpcUseBuiltInFade: Boolean,
    gmeSpcInterpolation: Int,
    gmeSpcUseNativeSampleRate: Boolean,
    unknownTrackDurationSeconds: Int,
    vgmPlayLoopCount: Int,
    vgmPlayAllowNonLoopingLoop: Boolean,
    vgmPlayVsyncRate: Int,
    vgmPlayResampleMode: Int,
    vgmPlayChipSampleMode: Int,
    vgmPlayChipSampleRate: Int,
    vgmPlayChipCoreSelections: Map<String, Int>,
    openMptStereoSeparationPercent: Int,
    openMptStereoSeparationAmigaPercent: Int,
    openMptInterpolationFilterLength: Int,
    openMptAmigaResamplerMode: Int,
    openMptAmigaResamplerApplyAllModules: Boolean,
    openMptVolumeRampingStrength: Int,
    openMptFt2XmVolumeRamping: Boolean,
    openMptMasterGainMilliBel: Int,
    openMptSurroundEnabled: Boolean,
    applyCoreOptionWithPolicyFn: (
        coreName: String,
        optionName: String,
        optionValue: String,
        policy: CoreOptionApplyPolicy,
        optionLabel: String?
    ) -> Unit
) {
    fun applyCoreOptionWithPolicy(
        coreName: String,
        optionName: String,
        optionValue: String,
        policy: CoreOptionApplyPolicy,
        optionLabel: String?
    ) {
        applyCoreOptionWithPolicyFn(coreName, optionName, optionValue, policy, optionLabel)
    }

    LaunchedEffect(ffmpegCoreSampleRateHz) {
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_FFMPEG, ffmpegCoreSampleRateHz).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.FFMPEG, ffmpegCoreSampleRateHz)
    }

    LaunchedEffect(ffmpegGaplessRepeatTrack) {
        prefs.edit().putBoolean(CorePreferenceKeys.FFMPEG_GAPLESS_REPEAT_TRACK, ffmpegGaplessRepeatTrack).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.FFMPEG,
            optionName = FfmpegOptionKeys.GAPLESS_REPEAT_TRACK,
            optionValue = ffmpegGaplessRepeatTrack.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Gapless repeat track"
        )
    }

    LaunchedEffect(openMptCoreSampleRateHz) {
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_OPENMPT, openMptCoreSampleRateHz).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.LIB_OPEN_MPT, openMptCoreSampleRateHz)
    }

    LaunchedEffect(vgmPlayCoreSampleRateHz) {
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_VGMPLAY, vgmPlayCoreSampleRateHz).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.VGM_PLAY, vgmPlayCoreSampleRateHz)
    }

    LaunchedEffect(gmeCoreSampleRateHz) {
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_GME, gmeCoreSampleRateHz).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.GAME_MUSIC_EMU, gmeCoreSampleRateHz)
    }

    LaunchedEffect(crsidCoreSampleRateHz) {
        val normalized = if (crsidCoreSampleRateHz <= 0) 0 else crsidCoreSampleRateHz
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_CRSID, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.C_RSID, normalized)
    }

    LaunchedEffect(sidPlayFpCoreSampleRateHz) {
        val normalized = if (sidPlayFpCoreSampleRateHz <= 0) 0 else sidPlayFpCoreSampleRateHz
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_SIDPLAYFP, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.LIB_SID_PLAY_FP, normalized)
    }

    LaunchedEffect(lazyUsf2CoreSampleRateHz) {
        val normalized = if (lazyUsf2CoreSampleRateHz <= 0) 0 else lazyUsf2CoreSampleRateHz
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_LAZYUSF2, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.LAZY_USF2, normalized)
    }

    LaunchedEffect(adPlugCoreSampleRateHz) {
        val normalized = if (adPlugCoreSampleRateHz <= 0) 0 else adPlugCoreSampleRateHz.coerceIn(8000, 192000)
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_ADPLUG, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.AD_PLUG, normalized)
    }

    LaunchedEffect(xmpCoreSampleRateHz) {
        val normalized = if (xmpCoreSampleRateHz <= 0) 0 else xmpCoreSampleRateHz.coerceIn(8000, 192000)
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_XMP, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.LIBXMP, normalized)
    }

    LaunchedEffect(fluidsynthCoreSampleRateHz) {
        val normalized = if (fluidsynthCoreSampleRateHz <= 0) {
            0
        } else {
            // FluidSynth only accepts 8-96 kHz when the synth is created.
            fluidsynthCoreSampleRateHz.coerceIn(8000, 96000)
        }
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_FLUIDSYNTH, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.FLUID_SYNTH, normalized)
    }

    LaunchedEffect(ufmodCoreSampleRateHz) {
        val normalized = if (ufmodCoreSampleRateHz <= 0) 0 else ufmodCoreSampleRateHz.coerceIn(8000, 192000)
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_UFMOD, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.UFMOD, normalized)
    }

    LaunchedEffect(xmpInterpolation) {
        val normalized = xmpInterpolation.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.XMP_INTERPOLATION, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIBXMP,
            optionName = XmpOptionKeys.INTERPOLATION,
            optionValue = XmpConfig.interpolationOptionValue(normalized),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Interpolation"
        )
    }

    LaunchedEffect(xmpStereoSeparationPercent) {
        val normalized = xmpStereoSeparationPercent.coerceIn(-100, 100)
        prefs.edit().putInt(CorePreferenceKeys.XMP_STEREO_SEPARATION_PERCENT, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIBXMP,
            optionName = XmpOptionKeys.STEREO_SEPARATION,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Stereo separation"
        )
    }

    LaunchedEffect(xmpAmigaStereoSeparationPercent) {
        val normalized = xmpAmigaStereoSeparationPercent.coerceIn(-100, 100)
        prefs.edit().putInt(CorePreferenceKeys.XMP_AMIGA_STEREO_SEPARATION_PERCENT, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIBXMP,
            optionName = XmpOptionKeys.AMIGA_STEREO_SEPARATION,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Amiga stereo separation"
        )
    }

    LaunchedEffect(xmpAmigaModel) {
        val normalized = xmpAmigaModel.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.XMP_AMIGA_MODEL, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIBXMP,
            optionName = XmpOptionKeys.AMIGA_MODEL,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Amiga mixing"
        )
    }

    LaunchedEffect(ayflyCoreSampleRateHz) {
        val normalized = if (ayflyCoreSampleRateHz <= 0) 0 else ayflyCoreSampleRateHz.coerceIn(8000, 192000)
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_AYFLY, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.AYFLY, normalized)
    }

    LaunchedEffect(ayflyOversample) {
        val normalized = ayflyOversample.coerceIn(1, 8)
        prefs.edit().putInt(CorePreferenceKeys.AYFLY_OVERSAMPLE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.AYFLY,
            optionName = AyflyOptionKeys.OVERSAMPLE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Oversampling"
        )
    }

    LaunchedEffect(ayflyChipType) {
        val normalized = ayflyChipType.coerceIn(-1, 1)
        prefs.edit().putInt(CorePreferenceKeys.AYFLY_CHIP_TYPE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.AYFLY,
            optionName = AyflyOptionKeys.CHIP_TYPE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Chip model"
        )
    }

    LaunchedEffect(ayflyMixType) {
        val normalized = ayflyMixType.coerceIn(-1, 5)
        prefs.edit().putInt(CorePreferenceKeys.AYFLY_MIX_TYPE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.AYFLY,
            optionName = AyflyOptionKeys.MIX_TYPE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Stereo mix order"
        )
    }

    LaunchedEffect(ayflyIntFreq) {
        val normalized = ayflyIntFreq.coerceIn(0, 1000)
        prefs.edit().putInt(CorePreferenceKeys.AYFLY_INT_FREQ, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.AYFLY,
            optionName = AyflyOptionKeys.INT_FREQ,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Interrupt frequency"
        )
    }

    LaunchedEffect(ayflyStereoSeparationPercent) {
        val normalized = ayflyStereoSeparationPercent.coerceIn(0, 100)
        prefs.edit().putInt(CorePreferenceKeys.AYFLY_STEREO_SEPARATION_PERCENT, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.AYFLY,
            optionName = AyflyOptionKeys.STEREO_SEPARATION,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Stereo separation"
        )
    }

    LaunchedEffect(hivelyTrackerCoreSampleRateHz) {
        val normalized = if (hivelyTrackerCoreSampleRateHz <= 0) {
            0
        } else {
            hivelyTrackerCoreSampleRateHz.coerceIn(8000, 192000)
        }
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_HIVELYTRACKER, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.HIVELY_TRACKER, normalized)
    }

    LaunchedEffect(klystrackCoreSampleRateHz) {
        val normalized = if (klystrackCoreSampleRateHz <= 0) {
            0
        } else {
            klystrackCoreSampleRateHz.coerceIn(8000, 192000)
        }
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_KLYSTRACK, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.KLYSTRACK, normalized)
    }
    LaunchedEffect(klystrackCoreSampleRateHz) {
        val normalized = if (klystrackCoreSampleRateHz <= 0) {
            0
        } else {
            klystrackCoreSampleRateHz.coerceIn(8000, 192000)
        }
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_KLYSTRACK, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.KLYSTRACK, normalized)
    }

    LaunchedEffect(dnfamitrackerCoreSampleRateHz) {
        val normalized = if (dnfamitrackerCoreSampleRateHz <= 0) {
            0
        } else {
            dnfamitrackerCoreSampleRateHz.coerceIn(8000, 192000)
        }
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_DNFAMITRACKER, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.LIB_DN_FAMITRACKER, normalized)
    }

    LaunchedEffect(furnaceCoreSampleRateHz) {
        val normalized = if (furnaceCoreSampleRateHz <= 0) {
            0
        } else {
            furnaceCoreSampleRateHz.coerceIn(8000, 192000)
        }
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_FURNACE, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.FURNACE, normalized)
    }

    LaunchedEffect(uadeCoreSampleRateHz) {
        val normalized = if (uadeCoreSampleRateHz <= 0) 0 else uadeCoreSampleRateHz.coerceIn(8000, 192000)
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_UADE, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.UADE, normalized)
    }

    LaunchedEffect(adPlugOplEngine) {
        val normalized = adPlugOplEngine.coerceIn(0, 3)
        prefs.edit().putInt(CorePreferenceKeys.ADPLUG_OPL_ENGINE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.AD_PLUG,
            optionName = AdPlugOptionKeys.OPL_ENGINE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Adlib core"
        )
    }

    LaunchedEffect(lazyUsf2UseHleAudio) {
        prefs.edit().putBoolean(CorePreferenceKeys.LAZYUSF2_USE_HLE_AUDIO, lazyUsf2UseHleAudio).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LAZY_USF2,
            optionName = LazyUsf2OptionKeys.USE_HLE_AUDIO,
            optionValue = lazyUsf2UseHleAudio.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Use HLE audio"
        )
    }

    LaunchedEffect(vio2sfInterpolationQuality) {
        val normalized = vio2sfInterpolationQuality.coerceIn(0, 4)
        prefs.edit().putInt(CorePreferenceKeys.VIO2SF_INTERPOLATION_QUALITY, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.VIO2_SF,
            optionName = Vio2sfOptionKeys.INTERPOLATION_QUALITY,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Interpolation quality"
        )
    }

    LaunchedEffect(sc68SamplingRateHz) {
        val normalized = if (sc68SamplingRateHz <= 0) 0 else sc68SamplingRateHz.coerceIn(8000, 192000)
        prefs.edit().putInt(CorePreferenceKeys.CORE_RATE_SC68, normalized).apply()
        NativeBridge.setCoreOutputSampleRate(DecoderNames.SC68, normalized)
    }

    LaunchedEffect(sc68Asid) {
        val normalized = sc68Asid.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.SC68_ASID, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.SC68,
            optionName = Sc68OptionKeys.ASID,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "aSID filter"
        )
    }

    LaunchedEffect(sc68DefaultTimeSeconds) {
        val normalized = sc68DefaultTimeSeconds.coerceIn(0, 24 * 60 * 60 - 1)
        prefs.edit().putInt(CorePreferenceKeys.SC68_DEFAULT_TIME_SECONDS, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.SC68,
            optionName = Sc68OptionKeys.DEFAULT_TIME_SECONDS,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Default track time"
        )
    }

    LaunchedEffect(sc68YmEngine) {
        val normalized = sc68YmEngine.coerceIn(0, 1)
        prefs.edit().putInt(CorePreferenceKeys.SC68_YM_ENGINE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.SC68,
            optionName = Sc68OptionKeys.YM_ENGINE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "YM engine"
        )
    }

    LaunchedEffect(sc68YmVolModel) {
        val normalized = sc68YmVolModel.coerceIn(0, 1)
        prefs.edit().putInt(CorePreferenceKeys.SC68_YM_VOLMODEL, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.SC68,
            optionName = Sc68OptionKeys.YM_VOLMODEL,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "YM volume model"
        )
    }

    LaunchedEffect(sc68AmigaFilter) {
        prefs.edit().putBoolean(CorePreferenceKeys.SC68_AMIGA_FILTER, sc68AmigaFilter).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.SC68,
            optionName = Sc68OptionKeys.AMIGA_FILTER,
            optionValue = sc68AmigaFilter.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Amiga filter"
        )
    }

    LaunchedEffect(sc68AmigaBlend) {
        val normalized = sc68AmigaBlend.coerceIn(0, 255)
        prefs.edit().putInt(CorePreferenceKeys.SC68_AMIGA_BLEND, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.SC68,
            optionName = Sc68OptionKeys.AMIGA_BLEND,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Amiga blend"
        )
    }

    LaunchedEffect(sc68AmigaClock) {
        val normalized = sc68AmigaClock.coerceIn(0, 1)
        prefs.edit().putInt(CorePreferenceKeys.SC68_AMIGA_CLOCK, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.SC68,
            optionName = Sc68OptionKeys.AMIGA_CLOCK,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Amiga clock"
        )
    }

    LaunchedEffect(uadeFilterEnabled) {
        prefs.edit().putBoolean(CorePreferenceKeys.UADE_FILTER_ENABLED, uadeFilterEnabled).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.UADE,
            optionName = UadeOptionKeys.FILTER_ENABLED,
            optionValue = uadeFilterEnabled.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Paula filter"
        )
    }

    LaunchedEffect(uadeNtscMode) {
        prefs.edit().putBoolean(CorePreferenceKeys.UADE_NTSC_MODE, uadeNtscMode).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.UADE,
            optionName = UadeOptionKeys.NTSC_MODE,
            optionValue = uadeNtscMode.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "NTSC mode"
        )
    }

    LaunchedEffect(uadePanningMode) {
        val normalized = uadePanningMode.coerceIn(0, 4)
        prefs.edit().putInt(CorePreferenceKeys.UADE_PANNING_MODE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.UADE,
            optionName = UadeOptionKeys.PANNING_MODE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Panning"
        )
    }

    LaunchedEffect(hivelyTrackerPanningMode) {
        val normalized = hivelyTrackerPanningMode.coerceIn(-1, 4)
        prefs.edit().putInt(CorePreferenceKeys.HIVELYTRACKER_PANNING_MODE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.HIVELY_TRACKER,
            optionName = HivelyTrackerOptionKeys.PANNING_MODE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Stereo panning"
        )
    }

    LaunchedEffect(hivelyTrackerMixGainPercent) {
        val normalized = if (hivelyTrackerMixGainPercent < 0) {
            -1
        } else {
            hivelyTrackerMixGainPercent.coerceIn(25, 300)
        }
        prefs.edit().putInt(CorePreferenceKeys.HIVELYTRACKER_MIX_GAIN_PERCENT, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.HIVELY_TRACKER,
            optionName = HivelyTrackerOptionKeys.MIX_GAIN_PERCENT,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Replay mix gain"
        )
    }

    LaunchedEffect(klystrackPlayerQuality) {
        val normalized = klystrackPlayerQuality.coerceIn(0, 4)
        prefs.edit().putInt(CorePreferenceKeys.KLYSTRACK_PLAYER_QUALITY, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.KLYSTRACK,
            optionName = KlystrackOptionKeys.PLAYER_QUALITY,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Replay quality"
        )
    }

    LaunchedEffect(dnfamitrackerSeekExact) {
        prefs.edit().putBoolean(CorePreferenceKeys.DNFAMITRACKER_SEEK_EXACT, dnfamitrackerSeekExact).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_DN_FAMITRACKER,
            optionName = DnfamitrackerOptionKeys.SEEK_EXACT,
            optionValue = dnfamitrackerSeekExact.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Exact seeking"
        )
    }

    LaunchedEffect(dnfamitrackerScopeDcBlock) {
        prefs.edit().putBoolean(CorePreferenceKeys.DNFAMITRACKER_SCOPE_DC_BLOCK, dnfamitrackerScopeDcBlock).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_DN_FAMITRACKER,
            optionName = DnfamitrackerOptionKeys.SCOPE_DC_BLOCK,
            optionValue = dnfamitrackerScopeDcBlock.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Scope DC blocker"
        )
    }

    LaunchedEffect(furnaceScopeDcBlock) {
        prefs.edit().putBoolean(CorePreferenceKeys.FURNACE_SCOPE_DC_BLOCK, furnaceScopeDcBlock).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.FURNACE,
            optionName = FurnaceOptionKeys.SCOPE_DC_BLOCK,
            optionValue = furnaceScopeDcBlock.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Scope DC blocker"
        )
    }

    LaunchedEffect(furnaceYm2612Core) {
        val normalized = furnaceYm2612Core.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.FURNACE_YM2612_CORE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.FURNACE,
            optionName = FurnaceOptionKeys.YM2612_CORE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "YM2612 core"
        )
    }

    LaunchedEffect(furnaceSnCore) {
        val normalized = furnaceSnCore.coerceIn(0, 1)
        prefs.edit().putInt(CorePreferenceKeys.FURNACE_SN_CORE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.FURNACE,
            optionName = FurnaceOptionKeys.SN_CORE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "SN76489 core"
        )
    }

    LaunchedEffect(furnaceNesCore) {
        val normalized = furnaceNesCore.coerceIn(0, 1)
        prefs.edit().putInt(CorePreferenceKeys.FURNACE_NES_CORE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.FURNACE,
            optionName = FurnaceOptionKeys.NES_CORE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "NES core"
        )
    }

    LaunchedEffect(furnaceC64Core) {
        val normalized = furnaceC64Core.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.FURNACE_C64_CORE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.FURNACE,
            optionName = FurnaceOptionKeys.C64_CORE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "C64 core"
        )
    }

    LaunchedEffect(furnaceGbQuality) {
        val normalized = furnaceGbQuality.coerceIn(0, 5)
        prefs.edit().putInt(CorePreferenceKeys.FURNACE_GB_QUALITY, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.FURNACE,
            optionName = FurnaceOptionKeys.GB_QUALITY,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Game Boy quality"
        )
    }

    LaunchedEffect(furnaceDsidQuality) {
        val normalized = furnaceDsidQuality.coerceIn(0, 5)
        prefs.edit().putInt(CorePreferenceKeys.FURNACE_DSID_QUALITY, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.FURNACE,
            optionName = FurnaceOptionKeys.DSID_QUALITY,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "dSID quality"
        )
    }

    LaunchedEffect(furnaceAyCore) {
        val normalized = furnaceAyCore.coerceIn(0, 1)
        prefs.edit().putInt(CorePreferenceKeys.FURNACE_AY_CORE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.FURNACE,
            optionName = FurnaceOptionKeys.AY_CORE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "AY core"
        )
    }

    LaunchedEffect(crsidClockMode) {
        val normalized = crsidClockMode.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.CRSID_CLOCK_MODE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.C_RSID,
            optionName = CrsidOptionKeys.CLOCK_MODE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Timing standard"
        )
    }

    LaunchedEffect(crsidSidModelMode) {
        val normalized = crsidSidModelMode.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.CRSID_SID_MODEL_MODE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.C_RSID,
            optionName = CrsidOptionKeys.SID_MODEL_MODE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "SID model"
        )
    }

    LaunchedEffect(crsidQualityMode) {
        val normalized = crsidQualityMode.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.CRSID_QUALITY_MODE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.C_RSID,
            optionName = CrsidOptionKeys.QUALITY_MODE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Emulation quality"
        )
    }

    LaunchedEffect(crsidFilter6581Preset) {
        val normalized = crsidFilter6581Preset.coerceIn(0, 3)
        prefs.edit().putInt(CorePreferenceKeys.CRSID_FILTER_6581_PRESET, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.C_RSID,
            optionName = CrsidOptionKeys.FILTER_6581_PRESET,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "6581 filter preset"
        )
    }

    LaunchedEffect(sidPlayFpBackend) {
        val normalized = sidPlayFpBackend.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.SIDPLAYFP_BACKEND, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.BACKEND,
            optionValue = when (normalized) {
                1 -> "sidlite"
                2 -> "resid"
                else -> "residfp"
            },
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Engine"
        )
    }

    LaunchedEffect(sidPlayFpClockMode) {
        val normalized = sidPlayFpClockMode.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.SIDPLAYFP_CLOCK_MODE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.CLOCK_MODE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Timing standard"
        )
    }

    LaunchedEffect(sidPlayFpSidModelMode) {
        val normalized = sidPlayFpSidModelMode.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.SIDPLAYFP_SID_MODEL_MODE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.SID_MODEL_MODE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "SID model"
        )
    }

    LaunchedEffect(sidPlayFpFilter6581Enabled) {
        prefs.edit().putBoolean(CorePreferenceKeys.SIDPLAYFP_FILTER_6581_ENABLED, sidPlayFpFilter6581Enabled).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.FILTER_6581_ENABLED,
            optionValue = sidPlayFpFilter6581Enabled.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Filter for MOS6581"
        )
    }

    LaunchedEffect(sidPlayFpFilter8580Enabled) {
        prefs.edit().putBoolean(CorePreferenceKeys.SIDPLAYFP_FILTER_8580_ENABLED, sidPlayFpFilter8580Enabled).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.FILTER_8580_ENABLED,
            optionValue = sidPlayFpFilter8580Enabled.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Filter for MOS8580"
        )
    }

    LaunchedEffect(sidPlayFpDigiBoost8580) {
        prefs.edit().putBoolean(CorePreferenceKeys.SIDPLAYFP_DIGI_BOOST_8580, sidPlayFpDigiBoost8580).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.DIGI_BOOST_8580,
            optionValue = sidPlayFpDigiBoost8580.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Digi boost (8580)"
        )
    }

    LaunchedEffect(sidPlayFpFilterCurve6581Percent) {
        val normalized = sidPlayFpFilterCurve6581Percent.coerceIn(0, 100)
        prefs.edit().putInt(CorePreferenceKeys.SIDPLAYFP_FILTER_CURVE_6581, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.FILTER_CURVE_6581,
            optionValue = String.format(Locale.US, "%.2f", normalized / 100.0),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Filter curve 6581"
        )
    }

    LaunchedEffect(sidPlayFpFilterRange6581Percent) {
        val normalized = sidPlayFpFilterRange6581Percent.coerceIn(0, 100)
        prefs.edit().putInt(CorePreferenceKeys.SIDPLAYFP_FILTER_RANGE_6581, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.FILTER_RANGE_6581,
            optionValue = String.format(Locale.US, "%.2f", normalized / 100.0),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Filter range 6581"
        )
    }

    LaunchedEffect(sidPlayFpFilterCurve8580Percent) {
        val normalized = sidPlayFpFilterCurve8580Percent.coerceIn(0, 100)
        prefs.edit().putInt(CorePreferenceKeys.SIDPLAYFP_FILTER_CURVE_8580, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.FILTER_CURVE_8580,
            optionValue = String.format(Locale.US, "%.2f", normalized / 100.0),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Filter curve 8580"
        )
    }

    LaunchedEffect(sidPlayFpReSidFpFastSampling) {
        prefs.edit().putBoolean(CorePreferenceKeys.SIDPLAYFP_RESIDFP_FAST_SAMPLING, sidPlayFpReSidFpFastSampling).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.RESIDFP_FAST_SAMPLING,
            optionValue = sidPlayFpReSidFpFastSampling.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Fast sampling"
        )
    }

    LaunchedEffect(sidPlayFpReSidFpCombinedWaveformsStrength) {
        val normalized = sidPlayFpReSidFpCombinedWaveformsStrength.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.SIDPLAYFP_RESIDFP_COMBINED_WAVEFORMS_STRENGTH, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.RESIDFP_COMBINED_WAVEFORMS_STRENGTH,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Combined waveforms"
        )
    }

    LaunchedEffect(gmeTempoPercent) {
        val normalized = gmeTempoPercent.coerceIn(50, 200)
        prefs.edit().putInt(CorePreferenceKeys.GME_TEMPO_PERCENT, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.GAME_MUSIC_EMU,
            optionName = GmeOptionKeys.TEMPO,
            optionValue = String.format(Locale.US, "%.2f", normalized / 100.0),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Tempo"
        )
    }

    LaunchedEffect(gmeStereoSeparationPercent) {
        val normalized = gmeStereoSeparationPercent.coerceIn(0, 100)
        prefs.edit().putInt(CorePreferenceKeys.GME_STEREO_SEPARATION_PERCENT, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.GAME_MUSIC_EMU,
            optionName = GmeOptionKeys.STEREO_SEPARATION,
            optionValue = String.format(Locale.US, "%.2f", normalized / 100.0),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Stereo separation"
        )
    }

    LaunchedEffect(gmeEchoEnabled) {
        prefs.edit().putBoolean(CorePreferenceKeys.GME_ECHO_ENABLED, gmeEchoEnabled).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.GAME_MUSIC_EMU,
            optionName = GmeOptionKeys.ECHO_ENABLED,
            optionValue = gmeEchoEnabled.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "SPC echo"
        )
    }

    LaunchedEffect(gmeAccuracyEnabled) {
        prefs.edit().putBoolean(CorePreferenceKeys.GME_ACCURACY_ENABLED, gmeAccuracyEnabled).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.GAME_MUSIC_EMU,
            optionName = GmeOptionKeys.ACCURACY_ENABLED,
            optionValue = gmeAccuracyEnabled.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "High accuracy emulation"
        )
    }

    LaunchedEffect(gmeEqTrebleDecibel) {
        val normalized = gmeEqTrebleDecibel.coerceIn(-50, 5)
        prefs.edit().putInt(CorePreferenceKeys.GME_EQ_TREBLE_DECIBEL, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.GAME_MUSIC_EMU,
            optionName = GmeOptionKeys.EQ_TREBLE_DB,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "EQ treble"
        )
    }

    LaunchedEffect(gmeEqBassHz) {
        val normalized = gmeEqBassHz.coerceIn(1, 1000)
        prefs.edit().putInt(CorePreferenceKeys.GME_EQ_BASS_HZ, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.GAME_MUSIC_EMU,
            optionName = GmeOptionKeys.EQ_BASS_HZ,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "EQ bass"
        )
    }

    LaunchedEffect(gmeSpcUseBuiltInFade) {
        prefs.edit().putBoolean(CorePreferenceKeys.GME_SPC_USE_BUILTIN_FADE, gmeSpcUseBuiltInFade).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.GAME_MUSIC_EMU,
            optionName = GmeOptionKeys.SPC_USE_BUILTIN_FADE,
            optionValue = gmeSpcUseBuiltInFade.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "SPC built-in fade"
        )
    }

    LaunchedEffect(gmeSpcInterpolation) {
        val normalized = gmeSpcInterpolation.coerceIn(-2, 2)
        prefs.edit().putInt(CorePreferenceKeys.GME_SPC_INTERPOLATION, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.GAME_MUSIC_EMU,
            optionName = GmeOptionKeys.SPC_INTERPOLATION,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "SPC interpolation"
        )
    }

    LaunchedEffect(gmeSpcUseNativeSampleRate) {
        prefs.edit().putBoolean(CorePreferenceKeys.GME_SPC_USE_NATIVE_SAMPLE_RATE, gmeSpcUseNativeSampleRate).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.GAME_MUSIC_EMU,
            optionName = GmeOptionKeys.SPC_USE_NATIVE_SAMPLE_RATE,
            optionValue = gmeSpcUseNativeSampleRate.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Use native SPC sample rate"
        )
    }

    LaunchedEffect(unknownTrackDurationSeconds) {
        val normalized = unknownTrackDurationSeconds.coerceIn(1, 86400)
        prefs.edit().putInt(AppPreferenceKeys.UNKNOWN_TRACK_DURATION_SECONDS, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.GAME_MUSIC_EMU,
            optionName = GmeOptionKeys.UNKNOWN_DURATION_SECONDS,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Unknown track duration"
        )
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.LIB_SID_PLAY_FP,
            optionName = SidPlayFpOptionKeys.UNKNOWN_DURATION_SECONDS,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Unknown track duration"
        )
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.C_RSID,
            optionName = CrsidOptionKeys.UNKNOWN_DURATION_SECONDS,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Unknown track duration"
        )
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.UADE,
            optionName = UadeOptionKeys.UNKNOWN_DURATION_SECONDS,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Unknown track duration"
        )
    }

    LaunchedEffect(vgmPlayLoopCount) {
        val normalized = vgmPlayLoopCount.coerceIn(1, 99)
        prefs.edit().putInt(CorePreferenceKeys.VGMPLAY_LOOP_COUNT, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.VGM_PLAY,
            optionName = VgmPlayOptionKeys.LOOP_COUNT,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Loop count"
        )
    }

    LaunchedEffect(vgmPlayAllowNonLoopingLoop) {
        prefs.edit().putBoolean(CorePreferenceKeys.VGMPLAY_ALLOW_NON_LOOPING_LOOP, vgmPlayAllowNonLoopingLoop).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.VGM_PLAY,
            optionName = VgmPlayOptionKeys.ALLOW_NON_LOOPING_LOOP,
            optionValue = vgmPlayAllowNonLoopingLoop.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Allow non-looping loop"
        )
    }

    LaunchedEffect(vgmPlayVsyncRate) {
        val normalized = if (vgmPlayVsyncRate == 50 || vgmPlayVsyncRate == 60) vgmPlayVsyncRate else 0
        prefs.edit().putInt(CorePreferenceKeys.VGMPLAY_VSYNC_RATE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.VGM_PLAY,
            optionName = VgmPlayOptionKeys.VSYNC_RATE_HZ,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "VSync mode"
        )
    }

    LaunchedEffect(vgmPlayResampleMode) {
        val normalized = vgmPlayResampleMode.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.VGMPLAY_RESAMPLE_MODE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.VGM_PLAY,
            optionName = VgmPlayOptionKeys.RESAMPLE_MODE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Resampling mode"
        )
    }

    LaunchedEffect(vgmPlayChipSampleMode) {
        val normalized = vgmPlayChipSampleMode.coerceIn(0, 2)
        prefs.edit().putInt(CorePreferenceKeys.VGMPLAY_CHIP_SAMPLE_MODE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.VGM_PLAY,
            optionName = VgmPlayOptionKeys.CHIP_SAMPLE_MODE,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Chip sample mode"
        )
    }

    LaunchedEffect(vgmPlayChipSampleRate) {
        val normalized = vgmPlayChipSampleRate.coerceIn(8000, 192000)
        prefs.edit().putInt(CorePreferenceKeys.VGMPLAY_CHIP_SAMPLE_RATE, normalized).apply()
        applyCoreOptionWithPolicy(
            coreName = DecoderNames.VGM_PLAY,
            optionName = VgmPlayOptionKeys.CHIP_SAMPLE_RATE_HZ,
            optionValue = normalized.toString(),
            policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
            optionLabel = "Chip sample rate"
        )
    }

    LaunchedEffect(vgmPlayChipCoreSelections) {
        val editor = prefs.edit()
        vgmPlayChipCoreSelections.forEach { (chipKey, selectedValue) ->
            editor.putInt(CorePreferenceKeys.vgmPlayChipCoreKey(chipKey), selectedValue)
        }
        editor.apply()
        vgmPlayChipCoreSelections.forEach { (chipKey, selectedValue) ->
            applyCoreOptionWithPolicy(
                coreName = DecoderNames.VGM_PLAY,
                optionName = "${VgmPlayOptionKeys.CHIP_CORE_PREFIX}$chipKey",
                optionValue = selectedValue.toString(),
                policy = CoreOptionApplyPolicy.RequiresPlaybackRestart,
                optionLabel = "$chipKey emulator core"
            )
        }
    }

    LaunchedEffect(openMptStereoSeparationPercent) {
        prefs.edit().putInt(CorePreferenceKeys.OPENMPT_STEREO_SEPARATION_PERCENT, openMptStereoSeparationPercent).apply()
        applyCoreOptionWithPolicy(
            DecoderNames.LIB_OPEN_MPT,
            "openmpt.stereo_separation_percent",
            openMptStereoSeparationPercent.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Stereo separation"
        )
    }

    LaunchedEffect(openMptStereoSeparationAmigaPercent) {
        prefs.edit().putInt(CorePreferenceKeys.OPENMPT_STEREO_SEPARATION_AMIGA_PERCENT, openMptStereoSeparationAmigaPercent).apply()
        applyCoreOptionWithPolicy(
            DecoderNames.LIB_OPEN_MPT,
            "openmpt.stereo_separation_amiga_percent",
            openMptStereoSeparationAmigaPercent.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Amiga stereo separation"
        )
    }

    LaunchedEffect(openMptInterpolationFilterLength) {
        prefs.edit().putInt(CorePreferenceKeys.OPENMPT_INTERPOLATION_FILTER_LENGTH, openMptInterpolationFilterLength).apply()
        applyCoreOptionWithPolicy(
            DecoderNames.LIB_OPEN_MPT,
            "openmpt.interpolation_filter_length",
            openMptInterpolationFilterLength.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Interpolation filter"
        )
    }

    LaunchedEffect(openMptAmigaResamplerMode) {
        prefs.edit().putInt(CorePreferenceKeys.OPENMPT_AMIGA_RESAMPLER_MODE, openMptAmigaResamplerMode).apply()
        applyCoreOptionWithPolicy(
            DecoderNames.LIB_OPEN_MPT,
            "openmpt.amiga_resampler_mode",
            openMptAmigaResamplerMode.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Amiga resampler"
        )
    }

    LaunchedEffect(openMptAmigaResamplerApplyAllModules) {
        prefs.edit().putBoolean(CorePreferenceKeys.OPENMPT_AMIGA_RESAMPLER_APPLY_ALL_MODULES, openMptAmigaResamplerApplyAllModules).apply()
        applyCoreOptionWithPolicy(
            DecoderNames.LIB_OPEN_MPT,
            "openmpt.amiga_resampler_apply_all_modules",
            openMptAmigaResamplerApplyAllModules.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Apply Amiga resampler to all modules"
        )
    }

    LaunchedEffect(openMptVolumeRampingStrength) {
        prefs.edit().putInt(CorePreferenceKeys.OPENMPT_VOLUME_RAMPING_STRENGTH, openMptVolumeRampingStrength).apply()
        applyCoreOptionWithPolicy(
            DecoderNames.LIB_OPEN_MPT,
            "openmpt.volume_ramping_strength",
            openMptVolumeRampingStrength.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Volume ramping strength"
        )
    }

    LaunchedEffect(openMptFt2XmVolumeRamping) {
        prefs.edit().putBoolean(CorePreferenceKeys.OPENMPT_FT2_XM_VOLUME_RAMPING, openMptFt2XmVolumeRamping).apply()
        applyCoreOptionWithPolicy(
            DecoderNames.LIB_OPEN_MPT,
            "openmpt.ft2_xm_volume_ramping",
            openMptFt2XmVolumeRamping.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "FT2 5ms XM ramping"
        )
    }

    LaunchedEffect(openMptMasterGainMilliBel) {
        prefs.edit().putInt(CorePreferenceKeys.OPENMPT_MASTER_GAIN_MILLIBEL, openMptMasterGainMilliBel).apply()
        applyCoreOptionWithPolicy(
            DecoderNames.LIB_OPEN_MPT,
            "openmpt.master_gain_millibel",
            openMptMasterGainMilliBel.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Master gain"
        )
    }

    LaunchedEffect(openMptSurroundEnabled) {
        prefs.edit().putBoolean(CorePreferenceKeys.OPENMPT_SURROUND_ENABLED, openMptSurroundEnabled).apply()
        applyCoreOptionWithPolicy(
            DecoderNames.LIB_OPEN_MPT,
            "openmpt.surround_enabled",
            openMptSurroundEnabled.toString(),
            policy = CoreOptionApplyPolicy.Live,
            optionLabel = "Enable surround sound"
        )
    }
}

@Composable
internal fun AppNavigationCoreEffectsFromSettingsStates(
    prefs: CorePreferences,
    settingsStates: AppNavigationSettingsStates,
    unknownTrackDurationSeconds: Int,
    applyCoreOptionWithPolicyFn: (
        coreName: String,
        optionName: String,
        optionValue: String,
        policy: CoreOptionApplyPolicy,
        optionLabel: String?
    ) -> Unit
) {
    AppNavigationCoreEffects(
        prefs = prefs,
        ffmpegCoreSampleRateHz = settingsStates.ffmpegCoreSampleRateHz.intValue,
        ffmpegGaplessRepeatTrack = settingsStates.ffmpegGaplessRepeatTrack.value,
        openMptCoreSampleRateHz = settingsStates.openMptCoreSampleRateHz.intValue,
        vgmPlayCoreSampleRateHz = settingsStates.vgmPlayCoreSampleRateHz.intValue,
        gmeCoreSampleRateHz = settingsStates.gmeCoreSampleRateHz.intValue,
        crsidCoreSampleRateHz = settingsStates.crsidCoreSampleRateHz.intValue,
        sidPlayFpCoreSampleRateHz = settingsStates.sidPlayFpCoreSampleRateHz.intValue,
        lazyUsf2CoreSampleRateHz = settingsStates.lazyUsf2CoreSampleRateHz.intValue,
        adPlugCoreSampleRateHz = settingsStates.adPlugCoreSampleRateHz.intValue,
        hivelyTrackerCoreSampleRateHz = settingsStates.hivelyTrackerCoreSampleRateHz.intValue,
        klystrackCoreSampleRateHz = settingsStates.klystrackCoreSampleRateHz.intValue,
        dnfamitrackerCoreSampleRateHz = settingsStates.dnfamitrackerCoreSampleRateHz.intValue,
        furnaceCoreSampleRateHz = settingsStates.furnaceCoreSampleRateHz.intValue,
        uadeCoreSampleRateHz = settingsStates.uadeCoreSampleRateHz.intValue,
        xmpCoreSampleRateHz = settingsStates.xmpCoreSampleRateHz.intValue,
        ufmodCoreSampleRateHz = settingsStates.ufmodCoreSampleRateHz.intValue,
        fluidsynthCoreSampleRateHz = settingsStates.fluidsynthCoreSampleRateHz.intValue,
        adPlugOplEngine = settingsStates.adPlugOplEngine.intValue,
        xmpInterpolation = settingsStates.xmpInterpolation.intValue,
        xmpStereoSeparationPercent = settingsStates.xmpStereoSeparationPercent.intValue,
        xmpAmigaStereoSeparationPercent = settingsStates.xmpAmigaStereoSeparationPercent.intValue,
        xmpAmigaModel = settingsStates.xmpAmigaModel.intValue,
        ayflyCoreSampleRateHz = settingsStates.ayflyCoreSampleRateHz.intValue,
        ayflyOversample = settingsStates.ayflyOversample.intValue,
        ayflyChipType = settingsStates.ayflyChipType.intValue,
        ayflyMixType = settingsStates.ayflyMixType.intValue,
        ayflyIntFreq = settingsStates.ayflyIntFreq.intValue,
        ayflyStereoSeparationPercent = settingsStates.ayflyStereoSeparationPercent.intValue,
        lazyUsf2UseHleAudio = settingsStates.lazyUsf2UseHleAudio.value,
        vio2sfInterpolationQuality = settingsStates.vio2sfInterpolationQuality.intValue,
        sc68SamplingRateHz = settingsStates.sc68SamplingRateHz.intValue,
        sc68Asid = settingsStates.sc68Asid.intValue,
        sc68DefaultTimeSeconds = settingsStates.sc68DefaultTimeSeconds.intValue,
        sc68YmEngine = settingsStates.sc68YmEngine.intValue,
        sc68YmVolModel = settingsStates.sc68YmVolModel.intValue,
        sc68AmigaFilter = settingsStates.sc68AmigaFilter.value,
        sc68AmigaBlend = settingsStates.sc68AmigaBlend.intValue,
        sc68AmigaClock = settingsStates.sc68AmigaClock.intValue,
        uadeFilterEnabled = settingsStates.uadeFilterEnabled.value,
        uadeNtscMode = settingsStates.uadeNtscMode.value,
        uadePanningMode = settingsStates.uadePanningMode.intValue,
        hivelyTrackerPanningMode = settingsStates.hivelyTrackerPanningMode.intValue,
        hivelyTrackerMixGainPercent = settingsStates.hivelyTrackerMixGainPercent.intValue,
        klystrackPlayerQuality = settingsStates.klystrackPlayerQuality.intValue,
        dnfamitrackerSeekExact = settingsStates.dnfamitrackerSeekExact.value,
        dnfamitrackerScopeDcBlock = settingsStates.dnfamitrackerScopeDcBlock.value,
        furnaceScopeDcBlock = settingsStates.furnaceScopeDcBlock.value,
        furnaceYm2612Core = settingsStates.furnaceYm2612Core.intValue,
        furnaceSnCore = settingsStates.furnaceSnCore.intValue,
        furnaceNesCore = settingsStates.furnaceNesCore.intValue,
        furnaceC64Core = settingsStates.furnaceC64Core.intValue,
        furnaceGbQuality = settingsStates.furnaceGbQuality.intValue,
        furnaceDsidQuality = settingsStates.furnaceDsidQuality.intValue,
        furnaceAyCore = settingsStates.furnaceAyCore.intValue,
        crsidClockMode = settingsStates.crsidClockMode.intValue,
        crsidSidModelMode = settingsStates.crsidSidModelMode.intValue,
        crsidQualityMode = settingsStates.crsidQualityMode.intValue,
        crsidFilter6581Preset = settingsStates.crsidFilter6581Preset.intValue,
        sidPlayFpBackend = settingsStates.sidPlayFpBackend.intValue,
        sidPlayFpClockMode = settingsStates.sidPlayFpClockMode.intValue,
        sidPlayFpSidModelMode = settingsStates.sidPlayFpSidModelMode.intValue,
        sidPlayFpFilter6581Enabled = settingsStates.sidPlayFpFilter6581Enabled.value,
        sidPlayFpFilter8580Enabled = settingsStates.sidPlayFpFilter8580Enabled.value,
        sidPlayFpDigiBoost8580 = settingsStates.sidPlayFpDigiBoost8580.value,
        sidPlayFpFilterCurve6581Percent = settingsStates.sidPlayFpFilterCurve6581Percent.intValue,
        sidPlayFpFilterRange6581Percent = settingsStates.sidPlayFpFilterRange6581Percent.intValue,
        sidPlayFpFilterCurve8580Percent = settingsStates.sidPlayFpFilterCurve8580Percent.intValue,
        sidPlayFpReSidFpFastSampling = settingsStates.sidPlayFpReSidFpFastSampling.value,
        sidPlayFpReSidFpCombinedWaveformsStrength = settingsStates.sidPlayFpReSidFpCombinedWaveformsStrength.intValue,
        gmeTempoPercent = settingsStates.gmeTempoPercent.intValue,
        gmeStereoSeparationPercent = settingsStates.gmeStereoSeparationPercent.intValue,
        gmeEchoEnabled = settingsStates.gmeEchoEnabled.value,
        gmeAccuracyEnabled = settingsStates.gmeAccuracyEnabled.value,
        gmeEqTrebleDecibel = settingsStates.gmeEqTrebleDecibel.intValue,
        gmeEqBassHz = settingsStates.gmeEqBassHz.intValue,
        gmeSpcUseBuiltInFade = settingsStates.gmeSpcUseBuiltInFade.value,
        gmeSpcInterpolation = settingsStates.gmeSpcInterpolation.intValue,
        gmeSpcUseNativeSampleRate = settingsStates.gmeSpcUseNativeSampleRate.value,
        unknownTrackDurationSeconds = unknownTrackDurationSeconds,
        vgmPlayLoopCount = settingsStates.vgmPlayLoopCount.intValue,
        vgmPlayAllowNonLoopingLoop = settingsStates.vgmPlayAllowNonLoopingLoop.value,
        vgmPlayVsyncRate = settingsStates.vgmPlayVsyncRate.intValue,
        vgmPlayResampleMode = settingsStates.vgmPlayResampleMode.intValue,
        vgmPlayChipSampleMode = settingsStates.vgmPlayChipSampleMode.intValue,
        vgmPlayChipSampleRate = settingsStates.vgmPlayChipSampleRate.intValue,
        vgmPlayChipCoreSelections = settingsStates.vgmPlayChipCoreSelections.value,
        openMptStereoSeparationPercent = settingsStates.openMptStereoSeparationPercent.intValue,
        openMptStereoSeparationAmigaPercent = settingsStates.openMptStereoSeparationAmigaPercent.intValue,
        openMptInterpolationFilterLength = settingsStates.openMptInterpolationFilterLength.intValue,
        openMptAmigaResamplerMode = settingsStates.openMptAmigaResamplerMode.intValue,
        openMptAmigaResamplerApplyAllModules = settingsStates.openMptAmigaResamplerApplyAllModules.value,
        openMptVolumeRampingStrength = settingsStates.openMptVolumeRampingStrength.intValue,
        openMptFt2XmVolumeRamping = settingsStates.openMptFt2XmVolumeRamping.value,
        openMptMasterGainMilliBel = settingsStates.openMptMasterGainMilliBel.intValue,
        openMptSurroundEnabled = settingsStates.openMptSurroundEnabled.value,
        applyCoreOptionWithPolicyFn = applyCoreOptionWithPolicyFn
    )
}
