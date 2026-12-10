package com.flopster101.siliconplayer

internal object FluidSynthOptionKeys {
    const val GAIN = "fluidsynth.gain"
    const val POLYPHONY = "fluidsynth.polyphony"
    const val REVERB = "fluidsynth.reverb"
    const val CHORUS = "fluidsynth.chorus"
    const val SOUNDFONTS = "fluidsynth.soundfonts"
}

internal object FluidSynthConfig {
    // 100% is FluidSynth's own default gain; the option scales it.
    val gainPercentRange = 0..200
    val polyphonyRange = 16..256
    const val defaultGainPercent = 100
    const val defaultPolyphony = 64
    val polyphonyChoices = listOf(16, 32, 64, 96, 128, 192, 256)

    const val soundFontDirectoryName = "soundfonts"
    const val downloadFileName = "GeneralUser-GS.sf2"
    const val downloadUrl = "https://github.com/mrbumpy409/GeneralUser-GS/raw/main/GeneralUser-GS.sf2"
    const val downloadLabel = "GeneralUser GS"
    const val downloadSizeLabel = "~32 MB"
}
