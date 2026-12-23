package com.flopster101.siliconplayer.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.flopster101.siliconplayer.DecoderNames
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.PlaybackIo
import com.flopster101.siliconplayer.SiliconCoreBridge
import com.flopster101.siliconplayer.matchesDecoderName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal data class OpenMptMetadata(
    val typeLong: String = "",
    val tracker: String = "",
    val songMessage: String = "",
    val orderCount: Int = 0,
    val patternCount: Int = 0,
    val instrumentCount: Int = 0,
    val sampleCount: Int = 0,
    val instrumentNames: String = "",
    val sampleNames: String = ""
)

internal data class XmpMetadata(
    val formatName: String = "",
    val channelCount: Int = 0,
    val orderCount: Int = 0,
    val patternCount: Int = 0,
    val trackCount: Int = 0,
    val instrumentCount: Int = 0,
    val sampleCount: Int = 0,
    val initialSpeed: Int = 0,
    val initialBpm: Int = 0,
    val restartPosition: Int = -1,
    val songMessage: String = "",
    val moduleMd5: String = "",
    val currentOrder: Int = -1,
    val currentPattern: Int = -1,
    val currentRow: Int = -1,
    val currentTick: Int = -1,
    val currentSpeed: Int = 0,
    val currentBpm: Int = 0,
    val loopCount: Int = -1,
    val mixerName: String = "",
    val instrumentNames: String = "",
    val sampleNames: String = ""
)

internal data class UfmodMetadata(
    val channelCount: Int = 0,
    val orderCount: Int = 0,
    val bpm: Int = 0,
    val speed: Int = 0,
    val currentOrder: Int = -1,
    val currentRow: Int = -1,
    val loopCount: Int = -1,
    val quirks: Int = 0
)

internal data class AyflyMetadata(
    val formatName: String = "",
    val chipName: String = "",
    val playerName: String = "",
    val mixerName: String = "",
    val channelCount: Int = 0,
    val loopPointMs: Int = 0,
    val subsongCount: Int = 0,
    val currentSubsong: Int = 0,
    val interruptHz: Int = 0
)

internal data class VgmPlayMetadata(
    val gameName: String = "",
    val systemName: String = "",
    val releaseDate: String = "",
    val encodedBy: String = "",
    val notes: String = "",
    val fileVersion: String = "",
    val deviceCount: Int = 0,
    val usedChipList: String = "",
    val hasLoopPoint: Boolean = false
)

internal data class FfmpegMetadata(
    val codecName: String = "",
    val containerName: String = "",
    val sampleFormatName: String = "",
    val channelLayoutName: String = "",
    val encoderName: String = ""
)

internal data class PlatformDolbyMetadata(
    val componentCodecName: String = "",
    val streamCodecName: String = "",
    val containerName: String = "",
    val channelLayoutName: String = ""
)

internal data class GmeMetadata(
    val systemName: String = "",
    val gameName: String = "",
    val copyright: String = "",
    val comment: String = "",
    val dumper: String = "",
    val trackCount: Int = 0,
    val voiceCount: Int = 0,
    val hasLoopPoint: Boolean = false,
    val loopStartMs: Int = -1,
    val loopLengthMs: Int = -1
)

internal data class LazyUsf2Metadata(
    val gameName: String = "",
    val copyright: String = "",
    val year: String = "",
    val usfBy: String = "",
    val lengthTag: String = "",
    val fadeTag: String = "",
    val enableCompare: Boolean = false,
    val enableFifoFull: Boolean = false
)

internal data class Vio2sfMetadata(
    val gameName: String = "",
    val copyright: String = "",
    val year: String = "",
    val comment: String = "",
    val lengthTag: String = "",
    val fadeTag: String = ""
)

internal data class NezplugppMetadata(
    val copyright: String = "",
    val detail: String = "",
    val format: String = "",
    val songVoices: String = "",
    val subtuneInfo: String = ""
)

internal data class FluidsynthMetadata(
    val format: String = "",
    val soundfont: String = "",
    val division: String = "",
    val channelsUsed: String = "",
    val loopInfo: String = "",
    val tracks: Int = 0
)

internal data class ViogsfMetadata(
    val gameName: String = "",
    val copyright: String = "",
    val year: String = "",
    val comment: String = "",
    val lengthTag: String = "",
    val fadeTag: String = ""
)

internal data class LibupseMetadata(
    val gameName: String = "",
    val copyright: String = "",
    val year: String = "",
    val comment: String = "",
    val lengthTag: String = "",
    val fadeTag: String = ""
)

internal data class SidMetadata(
    val formatName: String = "",
    val clockName: String = "",
    val speedName: String = "",
    val compatibilityName: String = "",
    val backendName: String = "",
    val chipCount: Int = 0,
    val modelSummary: String = "",
    val currentModelSummary: String = "",
    val baseAddressSummary: String = "",
    val commentSummary: String = ""
)

internal data class Sc68Metadata(
    val formatName: String = "",
    val hardwareName: String = "",
    val platformName: String = "",
    val replayName: String = "",
    val replayRateHz: Int = 0,
    val trackCount: Int = 0,
    val albumName: String = "",
    val year: String = "",
    val ripper: String = "",
    val converter: String = "",
    val timer: String = "",
    val canAsid: Boolean = false,
    val usesYm: Boolean = false,
    val usesSte: Boolean = false,
    val usesAmiga: Boolean = false
)

internal data class AdplugMetadata(
    val description: String = "",
    val patternCount: Int = 0,
    val currentPattern: Int = 0,
    val orderCount: Int = 0,
    val currentOrder: Int = 0,
    val currentRow: Int = 0,
    val currentSpeed: Int = 0,
    val instrumentCount: Int = 0,
    val instrumentNames: String = ""
)

internal data class HivelyTrackerMetadata(
    val formatName: String = "",
    val formatVersion: Int = 0,
    val positionCount: Int = 0,
    val restartPosition: Int = -1,
    val trackLengthRows: Int = 0,
    val trackCount: Int = 0,
    val instrumentCount: Int = 0,
    val speedMultiplier: Int = 0,
    val currentPosition: Int = -1,
    val currentRow: Int = -1,
    val currentTempo: Int = 0,
    val mixGainPercent: Int = 0,
    val instrumentNames: String = ""
)

internal data class DnfamitrackerMetadata(
    val formatName: String = "",
    val systemName: String = "",
    val expansionChips: String = "",
    val songChannelCount: Int = 0,
    val songCount: Int = 0,
    val currentSongTitle: String = "",
    val frameCount: Int = 0,
    val rowsPerPattern: Int = 0,
    val songSpeed: Int = 0,
    val songTempo: Int = 0,
    val currentFrame: Int = -1,
    val currentRow: Int = -1,
    val instrumentNames: String = "",
    val sampleNames: String = ""
)

internal data class KlystrackMetadata(
    val formatName: String = "",
    val trackCount: Int = 0,
    val instrumentCount: Int = 0,
    val songLengthRows: Int = 0,
    val currentRow: Int = -1,
    val instrumentNames: String = ""
)

internal data class FurnaceMetadata(
    val formatName: String = "",
    val songVersion: Int = 0,
    val systemName: String = "",
    val systemNames: String = "",
    val systemCount: Int = 0,
    val songChannelCount: Int = 0,
    val instrumentCount: Int = 0,
    val wavetableCount: Int = 0,
    val sampleCount: Int = 0,
    val orderCount: Int = 0,
    val rowsPerPattern: Int = 0,
    val currentOrder: Int = -1,
    val currentRow: Int = -1,
    val currentTick: Int = -1,
    val currentSpeed: Int = 0,
    val grooveLength: Int = 0,
    val currentHz: Float = 0.0f
)

internal data class UadeMetadata(
    val formatName: String = "",
    val moduleName: String = "",
    val playerName: String = "",
    val moduleFileName: String = "",
    val playerFileName: String = "",
    val moduleMd5: String = "",
    val detectionExtension: String = "",
    val detectedFormatName: String = "",
    val detectedFormatVersion: String = "",
    val detectionByContent: Boolean = false,
    val detectionIsCustom: Boolean = false,
    val subsongMin: Int = 0,
    val subsongMax: Int = 0,
    val subsongDefault: Int = 0,
    val currentSubsong: Int = 0,
    val moduleBytes: Long = 0L,
    val songBytes: Long = 0L,
    val subsongBytes: Long = 0L
)

internal data class TrackInfoLiveMetadata(
    val sourceSizeBytes: Long = 0L,
    val bitrate: Long = 0L,
    val isVbr: Boolean = false,
    val audioBackendLabel: String = "(inactive)",
    val renderRateHz: Int = 0,
    val outputRateHz: Int = 0,
    val hasNativeSampleRate: Boolean = false,
    val composer: String = "",
    val genre: String = "",
    val album: String = "",
    val year: String = "",
    val date: String = "",
    val copyrightText: String = "",
    val comment: String = "",
    val openMpt: OpenMptMetadata = OpenMptMetadata(),
    val xmp: XmpMetadata = XmpMetadata(),
    val ufmod: UfmodMetadata = UfmodMetadata(),
    val ayfly: AyflyMetadata = AyflyMetadata(),
    val vgmPlay: VgmPlayMetadata = VgmPlayMetadata(),
    val ffmpeg: FfmpegMetadata = FfmpegMetadata(),
    val platformDolby: PlatformDolbyMetadata = PlatformDolbyMetadata(),
    val gme: GmeMetadata = GmeMetadata(),
    val lazyUsf2: LazyUsf2Metadata = LazyUsf2Metadata(),
    val vio2sf: Vio2sfMetadata = Vio2sfMetadata(),
    val libupse: LibupseMetadata = LibupseMetadata(),
    val viogsf: ViogsfMetadata = ViogsfMetadata(),
    val nezplugpp: NezplugppMetadata = NezplugppMetadata(),
    val sid: SidMetadata = SidMetadata(),
    val sc68: Sc68Metadata = Sc68Metadata(),
    val adplug: AdplugMetadata = AdplugMetadata(),
    val hivelyTracker: HivelyTrackerMetadata = HivelyTrackerMetadata(),
    val klystrack: KlystrackMetadata = KlystrackMetadata(),
    val dnfamitracker: DnfamitrackerMetadata = DnfamitrackerMetadata(),
    val furnace: FurnaceMetadata = FurnaceMetadata(),
    val uade: UadeMetadata = UadeMetadata(),
    val fluidsynth: FluidsynthMetadata = FluidsynthMetadata()
)

//Detects polls that lost the decoder lock and came back entirely blank
internal fun hasDecoderDetails(metadata: TrackInfoLiveMetadata, decoderName: String?): Boolean = when {
    decoderName.equals(DecoderNames.LIB_OPEN_MPT, ignoreCase = true) ->
        metadata.openMpt.typeLong.isNotBlank() || metadata.openMpt.orderCount > 0
    decoderName.equals(DecoderNames.LIBXMP, ignoreCase = true) ->
        metadata.xmp.formatName.isNotBlank() || metadata.xmp.channelCount > 0
    decoderName.equals(DecoderNames.UFMOD, ignoreCase = true) ->
        metadata.ufmod.channelCount > 0 || metadata.ufmod.bpm > 0
    decoderName.equals(DecoderNames.AYFLY, ignoreCase = true) ->
        metadata.ayfly.formatName.isNotBlank() || metadata.ayfly.channelCount > 0
    decoderName.equals(DecoderNames.VGM_PLAY, ignoreCase = true) ->
        metadata.vgmPlay.gameName.isNotBlank() || metadata.vgmPlay.deviceCount > 0
    decoderName.equals(DecoderNames.FFMPEG, ignoreCase = true) ->
        metadata.ffmpeg.codecName.isNotBlank() || metadata.ffmpeg.containerName.isNotBlank()
    decoderName.equals(DecoderNames.PLATFORM_DOLBY, ignoreCase = true) ->
        metadata.platformDolby.componentCodecName.isNotBlank() ||
                metadata.platformDolby.containerName.isNotBlank()
    decoderName.equals(DecoderNames.GAME_MUSIC_EMU, ignoreCase = true) ->
        metadata.gme.systemName.isNotBlank() || metadata.gme.voiceCount > 0
    decoderName.equals(DecoderNames.LAZY_USF2, ignoreCase = true) ->
        metadata.lazyUsf2.gameName.isNotBlank() || metadata.lazyUsf2.usfBy.isNotBlank()
    decoderName.equals(DecoderNames.VIO2_SF, ignoreCase = true) ->
        metadata.vio2sf.gameName.isNotBlank()
    decoderName.equals(DecoderNames.LIB_UPSE, ignoreCase = true) ->
        metadata.libupse.gameName.isNotBlank()
    decoderName.equals(DecoderNames.VIOGSF, ignoreCase = true) ->
        metadata.viogsf.gameName.isNotBlank()
    decoderName.equals(DecoderNames.NEZPLUGPP, ignoreCase = true) ->
        metadata.nezplugpp.format.isNotBlank() || metadata.nezplugpp.detail.isNotBlank()
    decoderName.equals(DecoderNames.C_RSID, ignoreCase = true) ||
        decoderName.equals(DecoderNames.LIB_SID_PLAY_FP, ignoreCase = true) ->
        metadata.sid.formatName.isNotBlank() || metadata.sid.chipCount > 0
    decoderName.equals(DecoderNames.SC68, ignoreCase = true) ->
        metadata.sc68.formatName.isNotBlank() || metadata.sc68.trackCount > 0
    decoderName.equals(DecoderNames.AD_PLUG, ignoreCase = true) ->
        metadata.adplug.description.isNotBlank() || metadata.adplug.orderCount > 0
    decoderName.equals(DecoderNames.HIVELY_TRACKER, ignoreCase = true) ->
        metadata.hivelyTracker.formatName.isNotBlank() || metadata.hivelyTracker.positionCount > 0
    decoderName.matchesDecoderName(DecoderNames.KLYSTRACK) ->
        metadata.klystrack.formatName.isNotBlank() || metadata.klystrack.trackCount > 0
    decoderName.equals(DecoderNames.LIB_DN_FAMITRACKER, ignoreCase = true) ->
        metadata.dnfamitracker.formatName.isNotBlank() || metadata.dnfamitracker.songChannelCount > 0
    decoderName.equals(DecoderNames.FURNACE, ignoreCase = true) ->
        metadata.furnace.formatName.isNotBlank() || metadata.furnace.songChannelCount > 0
    decoderName.equals(DecoderNames.UADE, ignoreCase = true) ->
        metadata.uade.formatName.isNotBlank() || metadata.uade.moduleBytes > 0L
    else -> false
}

@Composable
internal fun rememberTrackInfoLiveMetadata(
    filePath: String?,
    sourceId: String?,
    decoderName: String?,
    isDialogVisible: Boolean
): TrackInfoLiveMetadata {
    var metadata by remember(filePath, sourceId, decoderName) { mutableStateOf(TrackInfoLiveMetadata()) }

    LaunchedEffect(filePath, sourceId, decoderName, isDialogVisible) {
        if (!isDialogVisible) return@LaunchedEffect
        while (isDialogVisible) {
            val fresh = withContext(Dispatchers.PlaybackIo) {
                queryTrackInfoLiveMetadata(decoderName, sourceId)
            }
            //A contended poll comes back blank; keep the last complete snapshot
            if (!hasDecoderDetails(metadata, decoderName) || hasDecoderDetails(fresh, decoderName)) {
                metadata = fresh
            }
            delay(500)
        }
    }

    return metadata
}

internal fun queryTrackInfoLiveMetadata(decoderName: String?, sourceId: String?): TrackInfoLiveMetadata {
    val common = TrackInfoLiveMetadata(
        sourceSizeBytes = if (sourceId?.startsWith("smb://", ignoreCase = true) == true) {
            SiliconCoreBridge.smbCachedSourceSize(sourceId)
        } else {
            0L
        },
        bitrate = NativeBridge.getTrackBitrate(),
        isVbr = NativeBridge.isTrackVBR(),
        audioBackendLabel = NativeBridge.getAudioBackendLabel(),
        renderRateHz = NativeBridge.getDecoderRenderSampleRateHz(),
        outputRateHz = NativeBridge.getOutputStreamSampleRateHz(),
        hasNativeSampleRate = NativeBridge.hasNativeSampleRate(),
        composer = NativeBridge.getTrackComposer(),
        genre = NativeBridge.getTrackGenre(),
        album = NativeBridge.getTrackAlbum(),
        year = NativeBridge.getTrackYear(),
        date = NativeBridge.getTrackDate(),
        copyrightText = NativeBridge.getTrackCopyright(),
        comment = NativeBridge.getTrackComment()
    )

    return when {
        decoderName.equals(DecoderNames.LIB_OPEN_MPT, ignoreCase = true) -> common.copy(
            openMpt = OpenMptMetadata(
                typeLong = NativeBridge.getOpenMptModuleTypeLong(),
                tracker = NativeBridge.getOpenMptTracker(),
                songMessage = NativeBridge.getOpenMptSongMessage(),
                orderCount = NativeBridge.getOpenMptOrderCount(),
                patternCount = NativeBridge.getOpenMptPatternCount(),
                instrumentCount = NativeBridge.getOpenMptInstrumentCount(),
                sampleCount = NativeBridge.getOpenMptSampleCount(),
                instrumentNames = NativeBridge.getOpenMptInstrumentNames(),
                sampleNames = NativeBridge.getOpenMptSampleNames()
            )
        )

        decoderName.equals(DecoderNames.LIBXMP, ignoreCase = true) -> common.copy(
            xmp = XmpMetadata(
                formatName = NativeBridge.getXmpFormatName(),
                channelCount = NativeBridge.getXmpChannelCount(),
                orderCount = NativeBridge.getXmpOrderCount(),
                patternCount = NativeBridge.getXmpPatternCount(),
                trackCount = NativeBridge.getXmpTrackCount(),
                instrumentCount = NativeBridge.getXmpInstrumentCount(),
                sampleCount = NativeBridge.getXmpSampleCount(),
                initialSpeed = NativeBridge.getXmpInitialSpeed(),
                initialBpm = NativeBridge.getXmpInitialBpm(),
                restartPosition = NativeBridge.getXmpRestartPosition(),
                songMessage = NativeBridge.getXmpSongMessage(),
                moduleMd5 = NativeBridge.getXmpModuleMd5(),
                currentOrder = NativeBridge.getXmpCurrentOrder(),
                currentPattern = NativeBridge.getXmpCurrentPattern(),
                currentRow = NativeBridge.getXmpCurrentRow(),
                currentTick = NativeBridge.getXmpCurrentTick(),
                currentSpeed = NativeBridge.getXmpCurrentSpeed(),
                currentBpm = NativeBridge.getXmpCurrentBpm(),
                loopCount = NativeBridge.getXmpLoopCount(),
                mixerName = NativeBridge.getXmpMixerName(),
                instrumentNames = NativeBridge.getXmpInstrumentNames(),
                sampleNames = NativeBridge.getXmpSampleNames()
            )
        )

        decoderName.equals(DecoderNames.UFMOD, ignoreCase = true) -> common.copy(
            ufmod = UfmodMetadata(
                channelCount = NativeBridge.getUfmodInfo("channels"),
                orderCount = NativeBridge.getUfmodInfo("orders"),
                bpm = NativeBridge.getUfmodInfo("bpm"),
                speed = NativeBridge.getUfmodInfo("speed"),
                currentOrder = NativeBridge.getUfmodInfo("current_order"),
                currentRow = NativeBridge.getUfmodInfo("current_row"),
                loopCount = NativeBridge.getUfmodInfo("loop_count"),
                quirks = NativeBridge.getUfmodInfo("quirks")
            )
        )

        decoderName.equals(DecoderNames.AYFLY, ignoreCase = true) -> common.copy(
            ayfly = AyflyMetadata(
                formatName = NativeBridge.getAyflyFormatName(),
                chipName = NativeBridge.getAyflyChipName(),
                playerName = NativeBridge.getAyflyPlayerName(),
                mixerName = NativeBridge.getAyflyMixerName(),
                channelCount = NativeBridge.getAyflyChannelCount(),
                loopPointMs = NativeBridge.getAyflyLoopPointMs(),
                subsongCount = NativeBridge.getAyflySubsongCount(),
                currentSubsong = NativeBridge.getAyflyCurrentSubsong() + 1,
                interruptHz = NativeBridge.getAyflyInterruptHz()
            )
        )

        decoderName.equals(DecoderNames.VGM_PLAY, ignoreCase = true) -> common.copy(
            vgmPlay = VgmPlayMetadata(
                gameName = NativeBridge.getVgmGameName(),
                systemName = NativeBridge.getVgmSystemName(),
                releaseDate = NativeBridge.getVgmReleaseDate(),
                encodedBy = NativeBridge.getVgmEncodedBy(),
                notes = NativeBridge.getVgmNotes(),
                fileVersion = NativeBridge.getVgmFileVersion(),
                deviceCount = NativeBridge.getVgmDeviceCount(),
                usedChipList = NativeBridge.getVgmUsedChipList(),
                hasLoopPoint = NativeBridge.getVgmHasLoopPoint()
            )
        )

        decoderName.equals(DecoderNames.FFMPEG, ignoreCase = true) -> common.copy(
            ffmpeg = FfmpegMetadata(
                codecName = NativeBridge.getFfmpegCodecName(),
                containerName = NativeBridge.getFfmpegContainerName(),
                sampleFormatName = NativeBridge.getFfmpegSampleFormatName(),
                channelLayoutName = NativeBridge.getFfmpegChannelLayoutName(),
                encoderName = NativeBridge.getFfmpegEncoderName()
            )
        )

        decoderName.equals(DecoderNames.PLATFORM_DOLBY, ignoreCase = true) -> common.copy(
            platformDolby = PlatformDolbyMetadata(
                componentCodecName = NativeBridge.getPlatformDecoderCodecName(),
                streamCodecName = NativeBridge.getFfmpegCodecName(),
                containerName = NativeBridge.getFfmpegContainerName(),
                channelLayoutName = NativeBridge.getFfmpegChannelLayoutName()
            )
        )

        decoderName.equals(DecoderNames.GAME_MUSIC_EMU, ignoreCase = true) -> common.copy(
            gme = GmeMetadata(
                systemName = NativeBridge.getGmeSystemName(),
                gameName = NativeBridge.getGmeGameName(),
                copyright = NativeBridge.getGmeCopyright(),
                comment = NativeBridge.getGmeComment(),
                dumper = NativeBridge.getGmeDumper(),
                trackCount = NativeBridge.getGmeTrackCount(),
                voiceCount = NativeBridge.getGmeVoiceCount(),
                hasLoopPoint = NativeBridge.getGmeHasLoopPoint(),
                loopStartMs = NativeBridge.getGmeLoopStartMs(),
                loopLengthMs = NativeBridge.getGmeLoopLengthMs()
            )
        )

        decoderName.equals(DecoderNames.LAZY_USF2, ignoreCase = true) -> common.copy(
            lazyUsf2 = LazyUsf2Metadata(
                gameName = NativeBridge.getLazyUsf2GameName(),
                copyright = NativeBridge.getLazyUsf2Copyright(),
                year = NativeBridge.getLazyUsf2Year(),
                usfBy = NativeBridge.getLazyUsf2UsfBy(),
                lengthTag = NativeBridge.getLazyUsf2LengthTag(),
                fadeTag = NativeBridge.getLazyUsf2FadeTag(),
                enableCompare = NativeBridge.getLazyUsf2EnableCompare(),
                enableFifoFull = NativeBridge.getLazyUsf2EnableFifoFull()
            )
        )

        decoderName.equals(DecoderNames.VIO2_SF, ignoreCase = true) -> common.copy(
            vio2sf = Vio2sfMetadata(
                gameName = NativeBridge.getVio2sfGameName(),
                copyright = NativeBridge.getVio2sfCopyright(),
                year = NativeBridge.getVio2sfYear(),
                comment = NativeBridge.getVio2sfComment(),
                lengthTag = NativeBridge.getVio2sfLengthTag(),
                fadeTag = NativeBridge.getVio2sfFadeTag()
            )
        )

        decoderName.equals(DecoderNames.LIB_UPSE, ignoreCase = true) -> common.copy(
            libupse = LibupseMetadata(
                gameName = NativeBridge.getLibupseGameName(),
                copyright = NativeBridge.getLibupseCopyright(),
                year = NativeBridge.getLibupseYear(),
                comment = NativeBridge.getLibupseComment(),
                lengthTag = NativeBridge.getLibupseLengthTag(),
                fadeTag = NativeBridge.getLibupseFadeTag()
            )
        )

        decoderName.equals(DecoderNames.NEZPLUGPP, ignoreCase = true) -> common.copy(
            nezplugpp = NezplugppMetadata(
                copyright = NativeBridge.getNezplugppCopyright(),
                detail = NativeBridge.getNezplugppDetail(),
                format = NativeBridge.getNezplugppFormat(),
                songVoices = NativeBridge.getNezplugppSongVoices(),
                subtuneInfo = NativeBridge.getNezplugppSubtuneInfo()
            )
        )

        decoderName.equals(DecoderNames.FLUID_SYNTH, ignoreCase = true) -> common.copy(
            fluidsynth = FluidsynthMetadata(
                format = NativeBridge.getFluidsynthFormat(),
                soundfont = NativeBridge.getFluidsynthSoundfont(),
                division = NativeBridge.getFluidsynthDivision(),
                channelsUsed = NativeBridge.getFluidsynthChannelsUsed(),
                loopInfo = NativeBridge.getFluidsynthLoopInfo(),
                tracks = NativeBridge.getFluidsynthTracks()
            )
        )

        decoderName.equals(DecoderNames.VIOGSF, ignoreCase = true) -> common.copy(
            viogsf = ViogsfMetadata(
                gameName = NativeBridge.getViogsfGameName(),
                copyright = NativeBridge.getViogsfCopyright(),
                year = NativeBridge.getViogsfYear(),
                comment = NativeBridge.getViogsfComment(),
                lengthTag = NativeBridge.getViogsfLengthTag(),
                fadeTag = NativeBridge.getViogsfFadeTag()
            )
        )

        decoderName.equals(DecoderNames.C_RSID, ignoreCase = true) ||
            decoderName.equals(DecoderNames.LIB_SID_PLAY_FP, ignoreCase = true) -> common.copy(
            sid = SidMetadata(
                formatName = NativeBridge.getSidFormatName(),
                clockName = NativeBridge.getSidClockName(),
                speedName = NativeBridge.getSidSpeedName(),
                compatibilityName = NativeBridge.getSidCompatibilityName(),
                backendName = NativeBridge.getSidBackendName(),
                chipCount = NativeBridge.getSidChipCount(),
                modelSummary = NativeBridge.getSidModelSummary(),
                currentModelSummary = NativeBridge.getSidCurrentModelSummary(),
                baseAddressSummary = NativeBridge.getSidBaseAddressSummary(),
                commentSummary = NativeBridge.getSidCommentSummary()
            )
        )

        decoderName.equals(DecoderNames.SC68, ignoreCase = true) -> common.copy(
            sc68 = Sc68Metadata(
                formatName = NativeBridge.getSc68FormatName(),
                hardwareName = NativeBridge.getSc68HardwareName(),
                platformName = NativeBridge.getSc68PlatformName(),
                replayName = NativeBridge.getSc68ReplayName(),
                replayRateHz = NativeBridge.getSc68ReplayRateHz(),
                trackCount = NativeBridge.getSc68TrackCount(),
                albumName = NativeBridge.getSc68AlbumName(),
                year = NativeBridge.getSc68Year(),
                ripper = NativeBridge.getSc68Ripper(),
                converter = NativeBridge.getSc68Converter(),
                timer = NativeBridge.getSc68Timer(),
                canAsid = NativeBridge.getSc68CanAsid(),
                usesYm = NativeBridge.getSc68UsesYm(),
                usesSte = NativeBridge.getSc68UsesSte(),
                usesAmiga = NativeBridge.getSc68UsesAmiga()
            )
        )

        decoderName.equals(DecoderNames.AD_PLUG, ignoreCase = true) -> common.copy(
            adplug = AdplugMetadata(
                description = NativeBridge.getAdplugDescription(),
                patternCount = NativeBridge.getAdplugPatternCount(),
                currentPattern = NativeBridge.getAdplugCurrentPattern(),
                orderCount = NativeBridge.getAdplugOrderCount(),
                currentOrder = NativeBridge.getAdplugCurrentOrder(),
                currentRow = NativeBridge.getAdplugCurrentRow(),
                currentSpeed = NativeBridge.getAdplugCurrentSpeed(),
                instrumentCount = NativeBridge.getAdplugInstrumentCount(),
                instrumentNames = NativeBridge.getAdplugInstrumentNames()
            )
        )

        decoderName.equals(DecoderNames.HIVELY_TRACKER, ignoreCase = true) -> common.copy(
            hivelyTracker = HivelyTrackerMetadata(
                formatName = NativeBridge.getHivelyFormatName(),
                formatVersion = NativeBridge.getHivelyFormatVersion(),
                positionCount = NativeBridge.getHivelyPositionCount(),
                restartPosition = NativeBridge.getHivelyRestartPosition(),
                trackLengthRows = NativeBridge.getHivelyTrackLengthRows(),
                trackCount = NativeBridge.getHivelyTrackCount(),
                instrumentCount = NativeBridge.getHivelyInstrumentCount(),
                speedMultiplier = NativeBridge.getHivelySpeedMultiplier(),
                currentPosition = NativeBridge.getHivelyCurrentPosition(),
                currentRow = NativeBridge.getHivelyCurrentRow(),
                currentTempo = NativeBridge.getHivelyCurrentTempo(),
                mixGainPercent = NativeBridge.getHivelyMixGainPercent(),
                instrumentNames = NativeBridge.getHivelyInstrumentNames()
            )
        )

        decoderName.equals(DecoderNames.LIB_DN_FAMITRACKER, ignoreCase = true) -> common.copy(
            dnfamitracker = DnfamitrackerMetadata(
                formatName = NativeBridge.getDnfamitrackerFormatName(),
                systemName = NativeBridge.getDnfamitrackerSystemName(),
                expansionChips = NativeBridge.getDnfamitrackerExpansionChips(),
                songChannelCount = NativeBridge.getDnfamitrackerSongChannelCount(),
                songCount = NativeBridge.getDnfamitrackerSongCount(),
                currentSongTitle = NativeBridge.getDnfamitrackerCurrentSongTitle(),
                frameCount = NativeBridge.getDnfamitrackerFrameCount(),
                rowsPerPattern = NativeBridge.getDnfamitrackerRowsPerPattern(),
                songSpeed = NativeBridge.getDnfamitrackerSongSpeed(),
                songTempo = NativeBridge.getDnfamitrackerSongTempo(),
                currentFrame = NativeBridge.getDnfamitrackerCurrentFrame(),
                currentRow = NativeBridge.getDnfamitrackerCurrentRow(),
                instrumentNames = NativeBridge.getDnfamitrackerInstrumentNames(),
                sampleNames = NativeBridge.getDnfamitrackerSampleNames()
            )
        )

        decoderName.matchesDecoderName(DecoderNames.KLYSTRACK) -> common.copy(
            klystrack = KlystrackMetadata(
                formatName = NativeBridge.getKlystrackFormatName(),
                trackCount = NativeBridge.getKlystrackTrackCount(),
                instrumentCount = NativeBridge.getKlystrackInstrumentCount(),
                songLengthRows = NativeBridge.getKlystrackSongLengthRows(),
                currentRow = NativeBridge.getKlystrackCurrentRow(),
                instrumentNames = NativeBridge.getKlystrackInstrumentNames()
            )
        )

        decoderName.equals(DecoderNames.FURNACE, ignoreCase = true) -> common.copy(
            furnace = FurnaceMetadata(
                formatName = NativeBridge.getFurnaceFormatName(),
                songVersion = NativeBridge.getFurnaceSongVersion(),
                systemName = NativeBridge.getFurnaceSystemName(),
                systemNames = NativeBridge.getFurnaceSystemNames(),
                systemCount = NativeBridge.getFurnaceSystemCount(),
                songChannelCount = NativeBridge.getFurnaceSongChannelCount(),
                instrumentCount = NativeBridge.getFurnaceInstrumentCount(),
                wavetableCount = NativeBridge.getFurnaceWavetableCount(),
                sampleCount = NativeBridge.getFurnaceSampleCount(),
                orderCount = NativeBridge.getFurnaceOrderCount(),
                rowsPerPattern = NativeBridge.getFurnaceRowsPerPattern(),
                currentOrder = NativeBridge.getFurnaceCurrentOrder(),
                currentRow = NativeBridge.getFurnaceCurrentRow(),
                currentTick = NativeBridge.getFurnaceCurrentTick(),
                currentSpeed = NativeBridge.getFurnaceCurrentSpeed(),
                grooveLength = NativeBridge.getFurnaceGrooveLength(),
                currentHz = NativeBridge.getFurnaceCurrentHz()
            )
        )

        decoderName.equals(DecoderNames.UADE, ignoreCase = true) -> common.copy(
            uade = UadeMetadata(
                formatName = NativeBridge.getUadeFormatName(),
                moduleName = NativeBridge.getUadeModuleName(),
                playerName = NativeBridge.getUadePlayerName(),
                moduleFileName = NativeBridge.getUadeModuleFileName(),
                playerFileName = NativeBridge.getUadePlayerFileName(),
                moduleMd5 = NativeBridge.getUadeModuleMd5(),
                detectionExtension = NativeBridge.getUadeDetectionExtension(),
                detectedFormatName = NativeBridge.getUadeDetectedFormatName(),
                detectedFormatVersion = NativeBridge.getUadeDetectedFormatVersion(),
                detectionByContent = NativeBridge.getUadeDetectionByContent(),
                detectionIsCustom = NativeBridge.getUadeDetectionIsCustom(),
                subsongMin = NativeBridge.getUadeSubsongMin(),
                subsongMax = NativeBridge.getUadeSubsongMax(),
                subsongDefault = NativeBridge.getUadeSubsongDefault(),
                currentSubsong = NativeBridge.getUadeCurrentSubsong(),
                moduleBytes = NativeBridge.getUadeModuleBytes(),
                songBytes = NativeBridge.getUadeSongBytes(),
                subsongBytes = NativeBridge.getUadeSubsongBytes()
            )
        )

        else -> common
    }
}
