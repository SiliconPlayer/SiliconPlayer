package com.flopster101.siliconplayer.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.flopster101.siliconplayer.DecoderNames
import com.flopster101.siliconplayer.formatTime
import com.flopster101.siliconplayer.matchesDecoderName
import java.util.Locale

internal data class TrackInfoRow(val label: String, val value: String)

internal data class TrackInfoCoreSection(
    val title: String,
    val rows: List<TrackInfoRow>
)

@Composable
internal fun TrackInfoDetailsRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/** Describes decoder-specific metadata rows. */
internal fun collectTrackInfoCoreSection(
    decoderName: String?,
    sampleRateHz: Int,
    metadata: TrackInfoLiveMetadata
): TrackInfoCoreSection? {
    val rows = ArrayList<TrackInfoRow>()
    fun row(label: String, value: String) {
        rows.add(TrackInfoRow(label, value))
    }
    val title: String = when {
        decoderName.equals(DecoderNames.LIB_OPEN_MPT, ignoreCase = true) -> {
            if (metadata.openMpt.typeLong.isNotBlank()) row("Module type", metadata.openMpt.typeLong)
            if (metadata.openMpt.tracker.isNotBlank()) row("Tracker", metadata.openMpt.tracker)
            row("Orders", metadata.openMpt.orderCount.toString())
            row("Patterns", metadata.openMpt.patternCount.toString())
            row("Instruments", metadata.openMpt.instrumentCount.toString())
            row("Samples", metadata.openMpt.sampleCount.toString())
            if (metadata.openMpt.songMessage.isNotBlank()) row("Message", metadata.openMpt.songMessage)
            if (metadata.openMpt.instrumentNames.isNotBlank()) row("Instrument names", metadata.openMpt.instrumentNames)
            if (metadata.openMpt.sampleNames.isNotBlank()) row("Sample names", metadata.openMpt.sampleNames)
            "OpenMPT"
        }

        decoderName.equals(DecoderNames.LIBXMP, ignoreCase = true) -> {
            if (metadata.xmp.formatName.isNotBlank()) row("Format", metadata.xmp.formatName)
            if (metadata.xmp.channelCount > 0) row("Channels", metadata.xmp.channelCount.toString())
            if (metadata.xmp.orderCount > 0) row("Orders", metadata.xmp.orderCount.toString())
            if (metadata.xmp.patternCount > 0) row("Patterns", metadata.xmp.patternCount.toString())
            if (metadata.xmp.trackCount > 0) row("Tracks", metadata.xmp.trackCount.toString())
            if (metadata.xmp.instrumentCount > 0) row("Instruments", metadata.xmp.instrumentCount.toString())
            if (metadata.xmp.sampleCount > 0) row("Samples", metadata.xmp.sampleCount.toString())
            if (metadata.xmp.initialSpeed > 0) row("Initial speed", metadata.xmp.initialSpeed.toString())
            if (metadata.xmp.initialBpm > 0) row("Initial tempo", "${metadata.xmp.initialBpm} BPM")
            if (metadata.xmp.restartPosition > 0) row("Restart position", metadata.xmp.restartPosition.toString())
            if (metadata.xmp.currentOrder >= 0) row("Current order", metadata.xmp.currentOrder.toString())
            if (metadata.xmp.currentPattern >= 0) row("Current pattern", metadata.xmp.currentPattern.toString())
            if (metadata.xmp.currentRow >= 0) row("Current row", metadata.xmp.currentRow.toString())
            if (metadata.xmp.currentTick >= 0) row("Current tick", metadata.xmp.currentTick.toString())
            if (metadata.xmp.currentSpeed > 0) row("Current speed", metadata.xmp.currentSpeed.toString())
            if (metadata.xmp.currentBpm > 0) row("Current tempo", "${metadata.xmp.currentBpm} BPM")
            if (metadata.xmp.loopCount > 0) row("Loops", metadata.xmp.loopCount.toString())
            if (metadata.xmp.mixerName.isNotBlank()) row("Mixer", metadata.xmp.mixerName)
            if (metadata.xmp.songMessage.isNotBlank()) row("Message", metadata.xmp.songMessage)
            if (metadata.xmp.moduleMd5.isNotBlank()) row("MD5", metadata.xmp.moduleMd5)
            if (metadata.xmp.instrumentNames.isNotBlank()) row("Instrument names", metadata.xmp.instrumentNames)
            if (metadata.xmp.sampleNames.isNotBlank()) row("Sample names", metadata.xmp.sampleNames)
            DecoderNames.LIBXMP
        }

        decoderName.equals(DecoderNames.UFMOD, ignoreCase = true) -> {
            if (metadata.ufmod.channelCount > 0) row("Channels", metadata.ufmod.channelCount.toString())
            if (metadata.ufmod.orderCount > 0) row("Orders", metadata.ufmod.orderCount.toString())
            if (metadata.ufmod.bpm > 0) row("Tempo", "${metadata.ufmod.bpm} BPM")
            if (metadata.ufmod.speed > 0) row("Speed", metadata.ufmod.speed.toString())
            if (metadata.ufmod.currentOrder >= 0) row("Current order", metadata.ufmod.currentOrder.toString())
            if (metadata.ufmod.currentRow >= 0) row("Current row", metadata.ufmod.currentRow.toString())
            if (metadata.ufmod.loopCount > 0) row("Loops", metadata.ufmod.loopCount.toString())
            if (metadata.ufmod.quirks > 0) row("Runtime quirks", metadata.ufmod.quirks.toString())
            DecoderNames.UFMOD
        }

        decoderName.equals(DecoderNames.AYFLY, ignoreCase = true) -> {
            if (metadata.ayfly.formatName.isNotBlank()) row("Format", metadata.ayfly.formatName)
            if (metadata.ayfly.channelCount > 0) row("Channels", metadata.ayfly.channelCount.toString())
            if (metadata.ayfly.chipName.isNotBlank()) row("Chip", metadata.ayfly.chipName)
            if (metadata.ayfly.playerName.isNotBlank()) row("Player", metadata.ayfly.playerName)
            if (metadata.ayfly.mixerName.isNotBlank()) row("Mixer", metadata.ayfly.mixerName)
            if (metadata.ayfly.interruptHz > 0) row("Interrupt", "${metadata.ayfly.interruptHz} Hz")
            if (metadata.ayfly.loopPointMs > 0) row("Loop start", formatTime(metadata.ayfly.loopPointMs / 1000.0))
            if (metadata.ayfly.subsongCount > 1) {
                row("Subsongs", metadata.ayfly.subsongCount.toString())
                row("Current subsong", metadata.ayfly.currentSubsong.toString())
            }
            DecoderNames.AYFLY
        }

        decoderName.equals(DecoderNames.VGM_PLAY, ignoreCase = true) -> {
            if (metadata.vgmPlay.gameName.isNotBlank()) row("Game", metadata.vgmPlay.gameName)
            if (metadata.vgmPlay.systemName.isNotBlank()) row("System", metadata.vgmPlay.systemName)
            if (metadata.vgmPlay.releaseDate.isNotBlank()) row("Release date", metadata.vgmPlay.releaseDate)
            if (metadata.vgmPlay.encodedBy.isNotBlank()) row("Encoded by", metadata.vgmPlay.encodedBy)
            if (metadata.vgmPlay.fileVersion.isNotBlank()) row("VGM version", metadata.vgmPlay.fileVersion)
            if (metadata.vgmPlay.deviceCount > 0) row("Used chips", metadata.vgmPlay.deviceCount.toString())
            if (metadata.vgmPlay.usedChipList.isNotBlank()) row("Chip list", metadata.vgmPlay.usedChipList)
            row("Has loop point", if (metadata.vgmPlay.hasLoopPoint) "Yes" else "No")
            if (metadata.vgmPlay.notes.isNotBlank()) row("Notes", metadata.vgmPlay.notes)
            DecoderNames.VGM_PLAY
        }

        decoderName.equals(DecoderNames.FFMPEG, ignoreCase = true) -> {
            if (metadata.ffmpeg.codecName.isNotBlank()) row("Codec", metadata.ffmpeg.codecName)
            if (metadata.ffmpeg.containerName.isNotBlank()) row("Container", metadata.ffmpeg.containerName)
            if (metadata.ffmpeg.sampleFormatName.isNotBlank()) row("Sample format", metadata.ffmpeg.sampleFormatName)
            if (metadata.ffmpeg.channelLayoutName.isNotBlank()) row("Channel layout", metadata.ffmpeg.channelLayoutName)
            if (metadata.ffmpeg.encoderName.isNotBlank()) row("Encoder", metadata.ffmpeg.encoderName)
            DecoderNames.FFMPEG
        }

        decoderName.equals(DecoderNames.PLATFORM_DOLBY, ignoreCase = true) -> {
            if (metadata.platformDolby.componentCodecName.isNotBlank()) row("System codec", metadata.platformDolby.componentCodecName)
            if (metadata.platformDolby.streamCodecName.isNotBlank()) row("Stream codec", metadata.platformDolby.streamCodecName)
            if (metadata.platformDolby.containerName.isNotBlank()) row("Container", metadata.platformDolby.containerName)
            if (metadata.platformDolby.channelLayoutName.isNotBlank()) row("Channel layout", metadata.platformDolby.channelLayoutName)
            "Dolby MediaCodec"
        }

        decoderName.equals(DecoderNames.GAME_MUSIC_EMU, ignoreCase = true) -> {
            if (metadata.gme.systemName.isNotBlank()) row("System", metadata.gme.systemName)
            if (metadata.gme.gameName.isNotBlank()) row("Game", metadata.gme.gameName)
            if (metadata.gme.trackCount > 0) row("Track count", metadata.gme.trackCount.toString())
            if (metadata.gme.voiceCount > 0) row("Voice count", metadata.gme.voiceCount.toString())
            row("Has loop point", if (metadata.gme.hasLoopPoint) "Yes" else "No")
            if (metadata.gme.loopStartMs >= 0) row("Loop start", formatTime(metadata.gme.loopStartMs / 1000.0))
            if (metadata.gme.loopLengthMs > 0) row("Loop length", formatTime(metadata.gme.loopLengthMs / 1000.0))
            if (metadata.gme.copyright.isNotBlank()) row("Copyright", metadata.gme.copyright)
            if (metadata.gme.dumper.isNotBlank()) row("Dumper", metadata.gme.dumper)
            if (metadata.gme.comment.isNotBlank()) row("Comment", metadata.gme.comment)
            "Game Music Emu"
        }

        decoderName.equals(DecoderNames.LAZY_USF2, ignoreCase = true) -> {
            if (metadata.lazyUsf2.gameName.isNotBlank()) row("Game", metadata.lazyUsf2.gameName)
            if (metadata.lazyUsf2.year.isNotBlank()) row("Year", metadata.lazyUsf2.year)
            if (metadata.lazyUsf2.usfBy.isNotBlank()) row("USF ripper", metadata.lazyUsf2.usfBy)
            if (metadata.lazyUsf2.copyright.isNotBlank()) row("Copyright", metadata.lazyUsf2.copyright)
            if (metadata.lazyUsf2.lengthTag.isNotBlank()) row("Tagged length", metadata.lazyUsf2.lengthTag)
            if (metadata.lazyUsf2.fadeTag.isNotBlank()) row("Tagged fade", metadata.lazyUsf2.fadeTag)
            row("Compare hack", if (metadata.lazyUsf2.enableCompare) "Enabled" else "Disabled")
            row("FIFO full hack", if (metadata.lazyUsf2.enableFifoFull) "Enabled" else "Disabled")
            "LazyUSF2"
        }

        decoderName.equals(DecoderNames.VIO2_SF, ignoreCase = true) -> {
            if (metadata.vio2sf.gameName.isNotBlank()) row("Game", metadata.vio2sf.gameName)
            if (metadata.vio2sf.year.isNotBlank()) row("Year", metadata.vio2sf.year)
            if (metadata.vio2sf.copyright.isNotBlank()) row("Copyright", metadata.vio2sf.copyright)
            if (metadata.vio2sf.lengthTag.isNotBlank()) row("Tagged length", metadata.vio2sf.lengthTag)
            if (metadata.vio2sf.fadeTag.isNotBlank()) row("Tagged fade", metadata.vio2sf.fadeTag)
            if (metadata.vio2sf.comment.isNotBlank()) row("Comment", metadata.vio2sf.comment)
            "Vio2SF"
        }

        decoderName.equals(DecoderNames.LIB_UPSE, ignoreCase = true) -> {
            if (metadata.libupse.gameName.isNotBlank()) row("Game", metadata.libupse.gameName)
            if (metadata.libupse.year.isNotBlank()) row("Year", metadata.libupse.year)
            if (metadata.libupse.copyright.isNotBlank()) row("Copyright", metadata.libupse.copyright)
            if (metadata.libupse.lengthTag.isNotBlank()) row("Tagged length", metadata.libupse.lengthTag)
            if (metadata.libupse.fadeTag.isNotBlank()) row("Tagged fade", metadata.libupse.fadeTag)
            if (metadata.libupse.comment.isNotBlank()) row("Comment", metadata.libupse.comment)
            "LibUPSE"
        }

        decoderName.equals(DecoderNames.NEZPLUGPP, ignoreCase = true) -> {
            if (metadata.nezplugpp.format.isNotBlank()) row("Format", metadata.nezplugpp.format)
            if (metadata.nezplugpp.songVoices.isNotBlank()) row("Channels", metadata.nezplugpp.songVoices)
            if (metadata.nezplugpp.subtuneInfo.isNotBlank()) row("Subtunes", metadata.nezplugpp.subtuneInfo)
            if (metadata.nezplugpp.copyright.isNotBlank()) row("Copyright", metadata.nezplugpp.copyright)
            if (metadata.nezplugpp.detail.isNotBlank()) row("Detail", metadata.nezplugpp.detail)
            DecoderNames.NEZPLUGPP
        }

        decoderName.equals(DecoderNames.FLUID_SYNTH, ignoreCase = true) -> {
            if (metadata.fluidsynth.format.isNotBlank()) row("Format", metadata.fluidsynth.format)
            row("SoundFont", metadata.fluidsynth.soundfont.ifBlank { "None loaded" })
            if (metadata.fluidsynth.tracks > 0) row("Tracks", metadata.fluidsynth.tracks.toString())
            if (metadata.fluidsynth.channelsUsed.isNotBlank()) row("Channels used", metadata.fluidsynth.channelsUsed)
            if (metadata.fluidsynth.division.isNotBlank()) row("Division", metadata.fluidsynth.division)
            if (metadata.fluidsynth.loopInfo.isNotBlank()) row("Loop", metadata.fluidsynth.loopInfo)
            DecoderNames.FLUID_SYNTH
        }

        decoderName.equals(DecoderNames.VIOGSF, ignoreCase = true) -> {
            if (metadata.viogsf.gameName.isNotBlank()) row("Game", metadata.viogsf.gameName)
            if (metadata.viogsf.year.isNotBlank()) row("Year", metadata.viogsf.year)
            if (metadata.viogsf.copyright.isNotBlank()) row("Copyright", metadata.viogsf.copyright)
            if (metadata.viogsf.lengthTag.isNotBlank()) row("Tagged length", metadata.viogsf.lengthTag)
            if (metadata.viogsf.fadeTag.isNotBlank()) row("Tagged fade", metadata.viogsf.fadeTag)
            if (metadata.viogsf.comment.isNotBlank()) row("Comment", metadata.viogsf.comment)
            DecoderNames.VIOGSF
        }

        decoderName.equals(DecoderNames.C_RSID, ignoreCase = true) ||
            decoderName.equals(DecoderNames.LIB_SID_PLAY_FP, ignoreCase = true) -> {
            if (metadata.sid.backendName.isNotBlank()) row("Engine", metadata.sid.backendName)
            if (metadata.sid.formatName.isNotBlank()) row("Format name", metadata.sid.formatName)
            if (metadata.sid.clockName.isNotBlank()) row("Declared clock", metadata.sid.clockName)
            if (metadata.sid.speedName.isNotBlank()) row("Playback timing", metadata.sid.speedName)
            if (metadata.sid.compatibilityName.isNotBlank()) row("Compatibility", metadata.sid.compatibilityName)
            if (metadata.sid.chipCount > 0) row("SID chips", metadata.sid.chipCount.toString())
            if (metadata.sid.modelSummary.isNotBlank()) row("SID models (declared)", metadata.sid.modelSummary)
            if (metadata.sid.currentModelSummary.isNotBlank()) row("SID models (current)", metadata.sid.currentModelSummary)
            if (metadata.sid.baseAddressSummary.isNotBlank()) row("SID base addresses", metadata.sid.baseAddressSummary)
            if (metadata.sid.commentSummary.isNotBlank()) row("Comments", metadata.sid.commentSummary)
            decoderName ?: DecoderNames.C_RSID
        }

        decoderName.equals(DecoderNames.SC68, ignoreCase = true) -> {
            if (metadata.sc68.formatName.isNotBlank()) row("Format name", metadata.sc68.formatName)
            if (metadata.sc68.hardwareName.isNotBlank()) row("Hardware", metadata.sc68.hardwareName)
            if (metadata.sc68.platformName.isNotBlank()) row("Platform", metadata.sc68.platformName)
            if (metadata.sc68.replayName.isNotBlank()) row("Replay", metadata.sc68.replayName)
            if (metadata.sc68.replayRateHz > 0) row("Replay rate", "${metadata.sc68.replayRateHz} Hz")
            if (sampleRateHz > 0) row("Frequency", "$sampleRateHz Hz")
            if (metadata.sc68.trackCount > 0) row("Track count", metadata.sc68.trackCount.toString())
            if (metadata.sc68.albumName.isNotBlank()) row("Album", metadata.sc68.albumName)
            if (metadata.sc68.year.isNotBlank()) row("Year", metadata.sc68.year)
            if (metadata.sc68.ripper.isNotBlank()) row("Ripper", metadata.sc68.ripper)
            if (metadata.sc68.converter.isNotBlank()) row("Converter", metadata.sc68.converter)
            if (metadata.sc68.timer.isNotBlank()) row("Timer", metadata.sc68.timer)
            row("Can aSID", if (metadata.sc68.canAsid) "Yes" else "No")
            row("Uses YM-2149", if (metadata.sc68.usesYm) "Yes" else "No")
            row("Uses STE", if (metadata.sc68.usesSte) "Yes" else "No")
            row("Uses Amiga Paula", if (metadata.sc68.usesAmiga) "Yes" else "No")
            "SC68"
        }

        decoderName.equals(DecoderNames.AD_PLUG, ignoreCase = true) -> {
            if (metadata.adplug.description.isNotBlank()) row("Description", metadata.adplug.description)
            if (metadata.adplug.orderCount > 0) row("Orders", metadata.adplug.orderCount.toString())
            if (metadata.adplug.orderCount > 0) row("Current order", metadata.adplug.currentOrder.toString())
            if (metadata.adplug.patternCount > 0) row("Patterns", metadata.adplug.patternCount.toString())
            if (metadata.adplug.patternCount > 0) row("Current pattern", metadata.adplug.currentPattern.toString())
            if (metadata.adplug.patternCount > 0) row("Current row", metadata.adplug.currentRow.toString())
            if (metadata.adplug.currentSpeed > 0) row("Current speed", metadata.adplug.currentSpeed.toString())
            if (metadata.adplug.instrumentCount > 0) row("Instruments", metadata.adplug.instrumentCount.toString())
            if (metadata.adplug.instrumentNames.isNotBlank()) row("Instrument names", metadata.adplug.instrumentNames)
            "AdPlug"
        }

        decoderName.equals(DecoderNames.HIVELY_TRACKER, ignoreCase = true) -> {
            if (metadata.hivelyTracker.formatName.isNotBlank()) row("Format", metadata.hivelyTracker.formatName)
            if (metadata.hivelyTracker.formatVersion > 0) row("Format version", metadata.hivelyTracker.formatVersion.toString())
            if (metadata.hivelyTracker.positionCount > 0) row("Positions", metadata.hivelyTracker.positionCount.toString())
            if (metadata.hivelyTracker.restartPosition >= 0) row("Restart position", metadata.hivelyTracker.restartPosition.toString())
            if (metadata.hivelyTracker.trackLengthRows > 0) row("Rows per track", metadata.hivelyTracker.trackLengthRows.toString())
            if (metadata.hivelyTracker.trackCount > 0) row("Tracks", metadata.hivelyTracker.trackCount.toString())
            if (metadata.hivelyTracker.instrumentCount > 0) row("Instruments", metadata.hivelyTracker.instrumentCount.toString())
            if (metadata.hivelyTracker.speedMultiplier > 0) row("Speed multiplier", metadata.hivelyTracker.speedMultiplier.toString())
            if (metadata.hivelyTracker.currentPosition >= 0) row("Current position", metadata.hivelyTracker.currentPosition.toString())
            if (metadata.hivelyTracker.currentRow >= 0) row("Current row", metadata.hivelyTracker.currentRow.toString())
            if (metadata.hivelyTracker.currentTempo > 0) row("Current tempo", metadata.hivelyTracker.currentTempo.toString())
            if (metadata.hivelyTracker.mixGainPercent > 0) row("Mix gain", "${metadata.hivelyTracker.mixGainPercent}%")
            if (metadata.hivelyTracker.instrumentNames.isNotBlank()) row("Instrument names", metadata.hivelyTracker.instrumentNames)
            "HivelyTracker"
        }

        decoderName.equals(DecoderNames.LIB_DN_FAMITRACKER, ignoreCase = true) -> {
            if (metadata.dnfamitracker.formatName.isNotBlank()) row("Format", metadata.dnfamitracker.formatName)
            if (metadata.dnfamitracker.systemName.isNotBlank()) row("System", metadata.dnfamitracker.systemName)
            if (metadata.dnfamitracker.expansionChips.isNotBlank()) row("Expansion chips", metadata.dnfamitracker.expansionChips)
            if (metadata.dnfamitracker.songChannelCount > 0) row("Channels", metadata.dnfamitracker.songChannelCount.toString())
            if (metadata.dnfamitracker.songCount > 1) {
                row("Songs", metadata.dnfamitracker.songCount.toString())
                if (metadata.dnfamitracker.currentSongTitle.isNotBlank()) row("Current song", metadata.dnfamitracker.currentSongTitle)
            }
            if (metadata.dnfamitracker.frameCount > 0) row("Frames", metadata.dnfamitracker.frameCount.toString())
            if (metadata.dnfamitracker.rowsPerPattern > 0) row("Rows per pattern", metadata.dnfamitracker.rowsPerPattern.toString())
            if (metadata.dnfamitracker.songSpeed > 0) row("Initial speed", metadata.dnfamitracker.songSpeed.toString())
            if (metadata.dnfamitracker.songTempo > 0) row("Initial tempo", "${metadata.dnfamitracker.songTempo} BPM")
            if (metadata.dnfamitracker.currentFrame >= 0) row("Current frame", metadata.dnfamitracker.currentFrame.toString())
            if (metadata.dnfamitracker.currentRow >= 0) row("Current row", metadata.dnfamitracker.currentRow.toString())
            if (metadata.dnfamitracker.instrumentNames.isNotBlank()) row("Instrument names", metadata.dnfamitracker.instrumentNames)
            if (metadata.dnfamitracker.sampleNames.isNotBlank()) row("Sample names", metadata.dnfamitracker.sampleNames)
            "Dn-FamiTracker"
        }

        decoderName.matchesDecoderName(DecoderNames.KLYSTRACK) -> {
            if (metadata.klystrack.formatName.isNotBlank()) row("Format", metadata.klystrack.formatName)
            if (metadata.klystrack.trackCount > 0) row("Tracks", metadata.klystrack.trackCount.toString())
            if (metadata.klystrack.instrumentCount > 0) row("Instruments", metadata.klystrack.instrumentCount.toString())
            if (metadata.klystrack.songLengthRows > 0) row("Length (rows)", metadata.klystrack.songLengthRows.toString())
            if (metadata.klystrack.currentRow >= 0) row("Current row", metadata.klystrack.currentRow.toString())
            if (metadata.klystrack.instrumentNames.isNotBlank()) row("Instrument names", metadata.klystrack.instrumentNames)
            DecoderNames.KLYSTRACK
        }

        decoderName.equals(DecoderNames.FURNACE, ignoreCase = true) -> {
            if (metadata.furnace.formatName.isNotBlank()) row("Format", metadata.furnace.formatName)
            if (metadata.furnace.songVersion > 0) row("Song format version", metadata.furnace.songVersion.toString())
            if (metadata.furnace.systemNames.isNotBlank()) row("Systems", metadata.furnace.systemNames)
            if (metadata.furnace.songChannelCount > 0) row("Channels", metadata.furnace.songChannelCount.toString())
            if (metadata.furnace.orderCount > 0) row("Orders", metadata.furnace.orderCount.toString())
            if (metadata.furnace.rowsPerPattern > 0) row("Rows per pattern", metadata.furnace.rowsPerPattern.toString())
            if (metadata.furnace.instrumentCount > 0) row("Instruments", metadata.furnace.instrumentCount.toString())
            if (metadata.furnace.wavetableCount > 0) row("Wavetables", metadata.furnace.wavetableCount.toString())
            if (metadata.furnace.sampleCount > 0) row("Samples", metadata.furnace.sampleCount.toString())
            if (metadata.furnace.currentOrder >= 0) row("Current order", metadata.furnace.currentOrder.toString())
            if (metadata.furnace.currentRow >= 0) row("Current row", metadata.furnace.currentRow.toString())
            if (metadata.furnace.currentTick >= 0) row("Current tick", metadata.furnace.currentTick.toString())
            if (metadata.furnace.currentSpeed > 0) row("Current speed", metadata.furnace.currentSpeed.toString())
            if (metadata.furnace.grooveLength > 0) row("Groove length", metadata.furnace.grooveLength.toString())
            if (metadata.furnace.currentHz > 0.0f) {
                row("Current Hz", String.format(Locale.US, "%.2f Hz", metadata.furnace.currentHz))
            }
            "Furnace"
        }

        decoderName.equals(DecoderNames.UADE, ignoreCase = true) -> {
            if (metadata.uade.formatName.isNotBlank()) row("Format name", metadata.uade.formatName)
            if (metadata.uade.moduleName.isNotBlank()) row("Module name", metadata.uade.moduleName)
            if (metadata.uade.playerName.isNotBlank()) row("Player name", metadata.uade.playerName)
            if (metadata.uade.detectionExtension.isNotBlank()) row("Detected extension", metadata.uade.detectionExtension)
            if (metadata.uade.detectedFormatName.isNotBlank()) row("Detected format", metadata.uade.detectedFormatName)
            if (metadata.uade.detectedFormatVersion.isNotBlank()) row("Detected version", metadata.uade.detectedFormatVersion)
            row("Detection source", if (metadata.uade.detectionByContent) "Content" else "Filename/extension")
            row("Custom format", if (metadata.uade.detectionIsCustom) "Yes" else "No")
            if (metadata.uade.subsongMax >= metadata.uade.subsongMin) {
                row("Subsong range", "${metadata.uade.subsongMin}..${metadata.uade.subsongMax}")
                row("Default subsong", metadata.uade.subsongDefault.toString())
                row("Current subsong", metadata.uade.currentSubsong.toString())
            }
            if (metadata.uade.moduleFileName.isNotBlank()) row("Module file", metadata.uade.moduleFileName)
            if (metadata.uade.playerFileName.isNotBlank()) row("Player file", metadata.uade.playerFileName)
            if (metadata.uade.moduleMd5.isNotBlank()) row("Module MD5", metadata.uade.moduleMd5)
            if (metadata.uade.moduleBytes > 0L) row("Module size", formatFileSize(metadata.uade.moduleBytes))
            if (metadata.uade.songBytes > 0L) row("Rendered bytes (song)", formatFileSize(metadata.uade.songBytes))
            if (metadata.uade.subsongBytes > 0L) row("Rendered bytes (subsong)", formatFileSize(metadata.uade.subsongBytes))
            "UADE"
        }

        else -> return null
    }
    return TrackInfoCoreSection(title = title, rows = rows)
}

@Composable
internal fun TrackInfoCoreSections(
    decoderName: String?,
    sampleRateHz: Int,
    metadata: TrackInfoLiveMetadata
) {
    val section = collectTrackInfoCoreSection(decoderName, sampleRateHz, metadata) ?: return
    TrackInfoSectionHeader(section.title)
    section.rows.forEach { row ->
        TrackInfoDetailsRow(row.label, row.value)
    }
}

internal fun appendCoreTrackInfoCopyRows(
    builder: StringBuilder,
    decoderName: String?,
    sampleRateHz: Int,
    metadata: TrackInfoLiveMetadata
) {
    val section = collectTrackInfoCoreSection(decoderName, sampleRateHz, metadata) ?: return
    builder.append('\n').append('[').append(section.title).append(']').append('\n')
    section.rows.forEach { row ->
        builder.append(row.label).append(": ").append(row.value).append('\n')
    }
}

@Composable
private fun TrackInfoSectionHeader(title: String) {
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary
    )
}
