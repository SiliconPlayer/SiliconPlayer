package com.flopster101.siliconplayer

internal enum class AboutEntityKind {
    Core,
    Library
}

internal data class AboutEntityLink(
    val label: String,
    val url: String
)

internal data class AboutEntity(
    val id: String,
    val kind: AboutEntityKind,
    val name: String,
    val description: String,
    val author: String,
    val license: String,
    val links: List<AboutEntityLink> = emptyList()
)

internal object AboutCatalog {
    private val coreEntries: List<AboutEntity> = listOf(
        AboutEntity(
            id = "core.ffmpeg",
            kind = AboutEntityKind.Core,
            name = DecoderNames.FFMPEG,
            description = "General-purpose decoding backend used for mainstream audio containers and codecs.",
            author = "FFmpeg Project contributors",
            license = "LGPL-2.1-or-later",
            links = listOf(
                AboutEntityLink("Project", "https://ffmpeg.org/"),
                AboutEntityLink("Source", "https://git.ffmpeg.org/ffmpeg.git")
            )
        ),
        AboutEntity(
            id = "core.libopenmpt",
            kind = AboutEntityKind.Core,
            name = DecoderNames.LIB_OPEN_MPT,
            description = "Tracker module playback library for MOD/XM/S3M/IT and related formats.",
            author = "OpenMPT Project developers and contributors",
            license = "BSD-3-Clause",
            links = listOf(
                AboutEntityLink("Project", "https://lib.openmpt.org/"),
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/openmpt.git")
            )
        ),
        AboutEntity(
            id = "core.vgmplay",
            kind = AboutEntityKind.Core,
            name = DecoderNames.VGM_PLAY,
            description = "Chip-focused VGM playback stack based on libvgm.",
            author = "Valley Bell and libvgm contributors",
            license = "Mixed per-chip licenses (BSD/LGPL/GPL and others; see upstream sources)",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/libvgm")
            )
        ),
        AboutEntity(
            id = "core.gme",
            kind = AboutEntityKind.Core,
            name = DecoderNames.GAME_MUSIC_EMU,
            description = "Multi-system game music emulator for formats like NSF, SPC, GBS, HES, and others.",
            author = "Shay Green, libgme maintainers, and contributors",
            license = "LGPL-2.1-or-later",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/game-music-emu")
            )
        ),
        AboutEntity(
            id = "core.crsid",
            kind = AboutEntityKind.Core,
            name = DecoderNames.C_RSID,
            description = "Integer-only Commodore 64 SID playback core.",
            author = "Hermit (Mihaly Horvath)",
            license = "Upstream custom permissive notice",
            links = listOf(
                AboutEntityLink("Project", "https://csdb.dk/release/?id=261057")
            )
        ),
        AboutEntity(
            id = "core.libsidplayfp",
            kind = AboutEntityKind.Core,
            name = DecoderNames.LIB_SID_PLAY_FP,
            description = "Cycle-based Commodore 64 SID playback core with selectable emulation backends.",
            author = "Simon White, Antti Lankila, Leandro Nini, and contributors",
            license = "GPL-2.0-or-later",
            links = listOf(
                AboutEntityLink("Project", "https://libsidplayfp.github.io/libsidplayfp/"),
                AboutEntityLink("Source", "https://github.com/libsidplayfp/libsidplayfp")
            )
        ),
        AboutEntity(
            id = "core.lazyusf2",
            kind = AboutEntityKind.Core,
            name = DecoderNames.LAZY_USF2,
            description = "Nintendo 64 USF playback core derived from Mupen64plus emulation code.",
            author = "lazyusf2 and Mupen64plus contributors",
            license = "GPL-2.0-or-later",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/lazyusf2")
            )
        ),
        AboutEntity(
            id = "core.vio2sf",
            kind = AboutEntityKind.Core,
            name = DecoderNames.VIO2_SF,
            description = "Nintendo DS 2SF playback core built around a DeSmuME-based audio state renderer.",
            author = "Christopher Snowhill and DeSmuME contributors",
            license = "GPL-2.0-or-later",
            links = listOf(
                AboutEntityLink("Source", "https://bitbucket.org/kode54/vio2sf")
            )
        ),
        AboutEntity(
            id = "core.libupse",
            kind = AboutEntityKind.Core,
            name = DecoderNames.LIB_UPSE,
            description = "PlayStation PSF playback core.",
            author = "William Pitcock and UPSE contributors",
            license = "GPL-2.0-only",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/libupse")
            )
        ),
        AboutEntity(
            id = "core.viogsf",
            kind = AboutEntityKind.Core,
            name = DecoderNames.VIOGSF,
            description = "Game Boy Advance GSF playback core.",
            author = "kode54 and VBA contributors",
            license = "GPL-2.0-only",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/viogsf")
            )
        ),
        AboutEntity(
            id = "core.sc68",
            kind = AboutEntityKind.Core,
            name = DecoderNames.SC68,
            description = "Atari ST music playback core for SC68 and SNDH tracks.",
            author = "Benjamin Gerard and sc68 contributors",
            license = "GPL-3.0-or-later",
            links = listOf(
                AboutEntityLink("Project", "https://sourceforge.net/p/sc68/"),
                AboutEntityLink("Source", "https://sourceforge.net/p/sc68/code/HEAD/tree/")
            )
        ),
        AboutEntity(
            id = "core.adplug",
            kind = AboutEntityKind.Core,
            name = DecoderNames.AD_PLUG,
            description = "OPL2/OPL3 replayer core for many DOS-era AdLib and OPL music formats.",
            author = "Simon Peter and AdPlug contributors",
            license = "LGPL-2.1-or-later",
            links = listOf(
                AboutEntityLink("Project", "https://adplug.github.io/"),
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/adplug")
            )
        ),
        AboutEntity(
            id = "core.fluidsynth",
            kind = AboutEntityKind.Core,
            name = DecoderNames.FLUID_SYNTH,
            description = "Software synthesizer based on the SoundFont 2 specifications.",
            author = "Josh Green and FluidSynth contributors",
            license = "LGPL-2.1-or-later",
            links = listOf(
                AboutEntityLink("Project", "https://www.fluidsynth.org/"),
                AboutEntityLink("Source", "https://github.com/FluidSynth/fluidsynth")
            )
        ),
        AboutEntity(
            id = "core.uade",
            kind = AboutEntityKind.Core,
            name = DecoderNames.UADE,
            description = "Amiga music playback core using Unix Amiga Delitracker Emulator format handlers.",
            author = "UADE contributors",
            license = "GPL-2.0-or-later",
            links = listOf(
                AboutEntityLink("Project", "https://zakalwe.fi/uade/"),
                AboutEntityLink("Source", "https://gitlab.com/mvtiaine/uade")
            )
        ),
        AboutEntity(
            id = "core.hivelytracker",
            kind = AboutEntityKind.Core,
            name = DecoderNames.HIVELY_TRACKER,
            description = "AHX/HVL tracker replayer core for Amiga-style chiptune modules.",
            author = "Xeron, Xigh, and HivelyTracker contributors",
            license = "BSD-3-Clause",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/hivelytracker")
            )
        ),
        AboutEntity(
            id = "core.klystrack",
            kind = AboutEntityKind.Core,
            name = DecoderNames.KLYSTRACK,
            description = "Module replay core for .kt modules using the klystron synthesis engine.",
            author = "Georgy Saraykin (LTVA1) and Klystrack-plus contributors",
            license = "MIT License",
            links = listOf(
                AboutEntityLink("Project", "https://github.com/LTVA1/klystrack"),
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/klystrack")
            )
        ),
        AboutEntity(
            id = "core.furnace",
            kind = AboutEntityKind.Core,
            name = DecoderNames.FURNACE,
            description = "Furnace Tracker playback core for .fur/.dmf modules plus imported tracker formats (.ftm, .fc, .tfm, .mod, .xm, .s3m, .it) using the upstream headless engine.",
            author = "tildearrow and Furnace contributors",
            license = "GPL-2.0-or-later",
            links = listOf(
                AboutEntityLink("Project", "https://tildearrow.org/furnace/"),
                AboutEntityLink("Source", "https://github.com/tildearrow/furnace")
            )
        ),
        AboutEntity(
            id = "core.dnfamitracker",
            kind = AboutEntityKind.Core,
            name = DecoderNames.LIB_DN_FAMITRACKER,
            description = "NES/Famicom tracker playback for .dnm and .ftm modules, including expansion-chip audio. Fork of Dn-FamiTracker decoupled as a headless library, with adaptations for SiliconPlayer.",
            author = "D.P.C.M., Jonathan Liss, Flopster101 and contributors",
            license = "GPL-3.0-or-later",
            links = listOf(
                AboutEntityLink("Project", "https://github.com/Dn-Programming-Core-Management/Dn-FamiTracker"),
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/Dn-FamiTracker")
            )
        ),
        AboutEntity(
            id = "core.ayfly",
            kind = AboutEntityKind.Core,
            name = DecoderNames.AYFLY,
            description = "AY-3-8910 chiptune playback core covering ZX Spectrum and YM tracker formats.",
            author = "Deryabin Andrew and contributors",
            license = "GPL-2.0-or-later",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/ayfly")
            )
        ),
        AboutEntity(
            id = "core.libxmp",
            kind = AboutEntityKind.Core,
            name = DecoderNames.LIBXMP,
            description = "Module player engine covering MOD, XM, S3M, IT and legacy tracker formats.",
            author = "Claudio Matsuoka, Hipolito Carraro Jr. and contributors",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/libxmp")
            )
        ),
        AboutEntity(
            id = "core.ufmod",
            kind = AboutEntityKind.Core,
            name = DecoderNames.UFMOD,
            description = "uFMOD rewritten in C for portable XM playback.",
            author = "Flopster101, Asterix and Quantum",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Project", "https://ufmod.sourceforge.io/"),
                AboutEntityLink("Source", "https://github.com/Flopster101/uFMOD-C")
            )
        ),
        AboutEntity(
            id = "core.nezplugpp",
            kind = AboutEntityKind.Core,
            name = DecoderNames.NEZPLUGPP,
            description = "Chiptune playback core for KSS, NSF, GBS, HES, SGC, NSD and AY tracks.",
            author = "Mamiya and NEZplug++ contributors",
            license = "Public Domain",
            links = listOf(
                AboutEntityLink("Project", "http://nezplug.sourceforge.net/"),
                AboutEntityLink("Source", "http://offgao.net/program/nezplug++.html")
            )
        ),
        AboutEntity(
            id = "core.platformdolby",
            kind = AboutEntityKind.Core,
            name = DecoderNames.PLATFORM_DOLBY,
            description = "Android system decoding backend for AC-3 and E-AC-3 with device-provided Dolby processing.",
            author = "SiliconPlayer integration and Android platform codec providers",
            license = "Platform-provided; SiliconPlayer integration is GPL-3.0-or-later",
            links = listOf(
                AboutEntityLink("Android MediaCodec", "https://developer.android.com/reference/android/media/MediaCodec")
            )
        )
    )

    private val libraryEntries: List<AboutEntity> = listOf(
        AboutEntity(
            id = "lib.openmpt_dsp_effects",
            kind = AboutEntityKind.Library,
            name = "OpenMPT DSP effects",
            description = "Audio DSP effect implementations adapted from OpenMPT sounddsp components (Bass Expansion, Reverb, Surround, BitCrush).",
            author = "OpenMPT Project developers and contributors",
            license = "BSD-3-Clause",
            links = listOf(
                AboutEntityLink("Project", "https://openmpt.org/"),
                AboutEntityLink("Source", "https://github.com/OpenMPT/openmpt.git")
            )
        ),
        AboutEntity(
            id = "lib.chipgoodizer",
            kind = AboutEntityKind.Library,
            name = "Chipgoodizer",
            description = "2-bus mastering effect for chiptune and tracker mixes: three-band dynamics and saturation, kick phase rotation, de-harshing, stereo width, room ambience and a soft-knee ceiling.",
            author = "Flopster101",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/Flopster101/chipgoodizer")
            )
        ),
        AboutEntity(
            id = "lib.psflib",
            kind = AboutEntityKind.Library,
            name = "PSFLib",
            description = "PSF/2SF container parsing and library dependency loading helper.",
            author = "Christopher Snowhill",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/kode54/psflib")
            )
        ),
        AboutEntity(
            id = "lib.mbedtls",
            kind = AboutEntityKind.Library,
            name = "mbedTLS",
            description = "Lightweight cryptographic and SSL/TLS library.",
            author = "Arm Limited and contributors",
            license = "Apache-2.0",
            links = listOf(
                AboutEntityLink("Project", "https://www.trustedfirmware.org/projects/mbed-tls/"),
                AboutEntityLink("Source", "https://github.com/Mbed-TLS/mbedtls")
            )
        ),
        AboutEntity(
            id = "lib.libsoxr",
            kind = AboutEntityKind.Library,
            name = "libsoxr",
            description = "High-quality sample-rate conversion library.",
            author = "Rob Sykes and contributors",
            license = "LGPL-2.1-or-later",
            links = listOf(
                AboutEntityLink("Source", "https://git.code.sf.net/p/soxr/code")
            )
        ),
        AboutEntity(
            id = "lib.libresidfp",
            kind = AboutEntityKind.Library,
            name = "libresidfp",
            description = "Floating-point SID chip emulation backend used by libsidplayfp.",
            author = "libsidplayfp/libresidfp contributors",
            license = "GPL-2.0-or-later",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/libsidplayfp/libresidfp")
            )
        ),
        AboutEntity(
            id = "lib.resid",
            kind = AboutEntityKind.Library,
            name = "reSID",
            description = "Original integer reSID implementation, kept as an alternative backend to reSIDfp.",
            author = "Dag Lem and contributors",
            license = "GPL-2.0-or-later",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/libsidplayfp/resid")
            )
        ),
        AboutEntity(
            id = "lib.libbinio",
            kind = AboutEntityKind.Library,
            name = "libbinio",
            description = "Binary I/O support library used by AdPlug loaders.",
            author = "Simon Peter and libbinio contributors",
            license = "LGPL-2.1-or-later",
            links = listOf(
                AboutEntityLink("Project", "https://adplug.github.io/libbinio/"),
                AboutEntityLink("Source", "https://github.com/adplug/libbinio")
            )
        ),
        AboutEntity(
            id = "lib.miniaudio",
            kind = AboutEntityKind.Library,
            name = "miniaudio",
            description = "Single-file audio playback and capture library used for cross-platform audio backend output.",
            author = "David Reid and miniaudio contributors",
            license = "Public Domain (Unlicense) / MIT-0",
            links = listOf(
                AboutEntityLink("Project", "https://miniaud.io/"),
                AboutEntityLink("Source", "https://github.com/SiliconPlayer/miniaudio.git")
            )
        ),
        AboutEntity(
            id = "lib.roboto",
            kind = AboutEntityKind.Library,
            name = "Roboto",
            description = "Typeface used for the VU meter labels and readouts.",
            author = "Christian Robertson and contributors",
            license = "Apache-2.0",
            links = listOf(
                AboutEntityLink("Project", "https://fonts.google.com/specimen/Roboto"),
                AboutEntityLink("Source", "https://github.com/google/roboto")
            )
        ),
        AboutEntity(
            id = "lib.tiny5mono",
            kind = AboutEntityKind.Library,
            name = "Tiny5 Mono / Tiny5 Code",
            description = "Compact 5-pixel variable font family inspired by 1980s-90s digital minimalism, with monospaced and proportional members.",
            author = "Stefan Schmidt (Tiny5 Project)",
            license = "SIL Open Font License 1.1",
            links = listOf(
                AboutEntityLink("Project", "https://github.com/Gissio/font_Tiny5Mono"),
                AboutEntityLink("Source", "https://gissio.github.io/font_Tiny5Mono")
            )
        ),
        AboutEntity(
            id = "lib.fairfax",
            kind = AboutEntityKind.Library,
            name = "Fairfax",
            description = "6x12 bitmap font family for terminals and editors, with wide Unicode and constructed-script coverage and several variants.",
            author = "Kreative Software",
            license = "SIL Open Font License 1.1",
            links = listOf(
                AboutEntityLink("Project", "https://www.kreativekorp.com/software/fonts/fairfax/")
            )
        ),
        AboutEntity(
            id = "lib.scientifica",
            kind = AboutEntityKind.Library,
            name = "scientifica",
            description = "Tall, condensed bitmap font for terminals, largely based on creep with readability tweaks; most characters are 4px wide.",
            author = "Akshay Oppiliappan",
            license = "SIL Open Font License 1.1",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/oppiliappan/scientifica")
            )
        ),
        AboutEntity(
            id = "lib.json",
            kind = AboutEntityKind.Library,
            name = "JSON-Java",
            description = "JSON parser bundled with the desktop build.",
            author = "JSON.org contributors",
            license = "JSON License",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/stleary/JSON-java")
            )
        ),
        AboutEntity(
            id = "lib.projectm",
            kind = AboutEntityKind.Library,
            name = "projectM",
            description = "MilkDrop-compatible music visualizer SDK.",
            author = "projectM Team",
            license = "LGPL-2.1-or-later",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/projectM-visualizer/projectm")
            )
        ),
        AboutEntity(
            id = "lib.fftw",
            kind = AboutEntityKind.Library,
            name = "FFTW",
            description = "Fast Fourier transform library used by Furnace.",
            author = "Matteo Frigo and Steven G. Johnson",
            license = "GPL-2.0-or-later",
            links = listOf(
                AboutEntityLink("Source", "https://www.fftw.org/")
            )
        ),
        AboutEntity(
            id = "lib.fmt",
            kind = AboutEntityKind.Library,
            name = "fmt",
            description = "Typesafe formatting library used by Furnace.",
            author = "Victor Zverovich and contributors",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/fmtlib/fmt")
            )
        ),
        AboutEntity(
            id = "lib.libsndfile",
            kind = AboutEntityKind.Library,
            name = "libsndfile",
            description = "Audio file IO library used by Furnace.",
            author = "Erik de Castro Lopo and contributors",
            license = "LGPL-2.1-or-later",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/libsndfile/libsndfile")
            )
        ),
        AboutEntity(
            id = "lib.dnfamitracker_nsfplay",
            kind = AboutEntityKind.Library,
            name = "NSFPlay",
            description = "NES APU and expansion-chip emulation used by Dn-FamiTracker.",
            author = "Brad Smith and contributors",
            license = "Informal permissive notice (see readme.txt)",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/bbbradsmith/nsfplay")
            )
        ),
        AboutEntity(
            id = "lib.dnfamitracker_emu2413_emu2149",
            kind = AboutEntityKind.Library,
            name = "emu2413 / emu2149",
            description = "VRC7 and Sunsoft 5B sound emulation used by Dn-FamiTracker.",
            author = "Mitsutaka Okazaki",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/digital-sound-antiques/emu2413"),
                AboutEntityLink("Source", "https://github.com/digital-sound-antiques/emu2149")
            )
        ),
        AboutEntity(
            id = "lib.dnfamitracker_mesen",
            kind = AboutEntityKind.Library,
            name = "Mesen",
            description = "FDS and N163 sound emulation used by Dn-FamiTracker.",
            author = "Sour",
            license = "GPL-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/SourMesen/Mesen2")
            )
        ),
        AboutEntity(
            id = "lib.dnfamitracker_blip_buffer",
            kind = AboutEntityKind.Library,
            name = "Blip_Buffer",
            description = "Band-limited audio synthesis helper used by Dn-FamiTracker.",
            author = "Shay Green",
            license = "LGPL-2.1",
            links = listOf(
                AboutEntityLink("Source", "https://www.slack.net/~ant/libs/audio.html#Blip_Buffer")
            )
        ),
        AboutEntity(
            id = "lib.dnfamitracker_nayuki_fft",
            kind = AboutEntityKind.Library,
            name = "Nayuki Small FFT",
            description = "Free FFT routines used by Dn-FamiTracker.",
            author = "Project Nayuki",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://www.nayuki.io/page/free-small-fft-in-multiple-languages")
            )
        ),
        AboutEntity(
            id = "lib.dnfamitracker_json",
            kind = AboutEntityKind.Library,
            name = "JSON for Modern C++",
            description = "JSON helper used by Dn-FamiTracker.",
            author = "Niels Lohmann",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/nlohmann/json")
            )
        ),
        AboutEntity(
            id = "lib.dnfamitracker_libsamplerate",
            kind = AboutEntityKind.Library,
            name = "libsamplerate",
            description = "Sample-rate conversion used by Dn-FamiTracker.",
            author = "Erik de Castro Lopo",
            license = "BSD-2-Clause",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/libsndfile/libsamplerate")
            )
        ),
        AboutEntity(
            id = "lib.mysofa",
            kind = AboutEntityKind.Library,
            name = "libmysofa",
            description = "SOFA HRTF file reader used to load custom head-related transfer functions.",
            author = "Christian Hoene and libmysofa contributors",
            license = "BSD-3-Clause",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/hoene/libmysofa")
            )
        ),
        AboutEntity(
            id = "lib.spatialaudio",
            kind = AboutEntityKind.Library,
            name = "libspatialaudio",
            description = "Ambisonics and loudspeaker binauralization engine used by the spatializer.",
            author = "VideoLAN and VideoLabs contributors",
            license = "LGPL-2.1-or-later",
            links = listOf(
                AboutEntityLink("Project", "https://spatialaudio.videolan.org/"),
                AboutEntityLink("Source", "https://github.com/videolan/libspatialaudio")
            )
        ),
        AboutEntity(
            id = "lib.steamaudio",
            kind = AboutEntityKind.Library,
            name = "Steam Audio",
            description = "Binaural and virtual surround engine used by the spatializer.",
            author = "Valve Corporation",
            license = "Apache-2.0",
            links = listOf(
                AboutEntityLink("Project", "https://valvesoftware.github.io/steam-audio/"),
                AboutEntityLink("Source", "https://github.com/valvesoftware/steam-audio")
            )
        ),
        AboutEntity(
            id = "lib.pffft",
            kind = AboutEntityKind.Library,
            name = "PFFFT",
            description = "FFT library used for the Steam Audio convolution and reverb processing.",
            author = "Julien Pommier and PFFFT contributors",
            license = "BSD-3-Clause",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/marton78/pffft")
            )
        ),
        AboutEntity(
            id = "lib.rust.adler2",
            kind = AboutEntityKind.Library,
            name = "adler2",
            description = "A simple clean-room implementation of the Adler-32 checksum.",
            author = "Jonas Schievink, oyvindln",
            license = "0BSD OR MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/oyvindln/adler2")
            )
        ),
        AboutEntity(
            id = "lib.rust.aead",
            kind = AboutEntityKind.Library,
            name = "aead",
            description = "Traits for Authenticated Encryption with Associated Data (AEAD) algorithms, such as AES-GCM as ChaCha20Poly1305, which provide a high-level API.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/traits")
            )
        ),
        AboutEntity(
            id = "lib.rust.aes",
            kind = AboutEntityKind.Library,
            name = "aes",
            description = "Pure Rust implementation of the Advanced Encryption Standard (a.k.a. Rijndael).",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/block-ciphers")
            )
        ),
        AboutEntity(
            id = "lib.rust.aes-gcm",
            kind = AboutEntityKind.Library,
            name = "aes-gcm",
            description = "Rust AES-GCM authenticated encryption with hardware acceleration support.",
            author = "RustCrypto Developers",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/AEADs")
            )
        ),
        AboutEntity(
            id = "lib.rust.base64",
            kind = AboutEntityKind.Library,
            name = "base64",
            description = "encodes and decodes base64 as bytes or utf8.",
            author = "Marshall Pierce",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/marshallpierce/rust-base64")
            )
        ),
        AboutEntity(
            id = "lib.rust.bitflags",
            kind = AboutEntityKind.Library,
            name = "bitflags",
            description = "A macro to generate structures which behave like bitflags.",
            author = "The Rust Project Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/bitflags/bitflags")
            )
        ),
        AboutEntity(
            id = "lib.rust.block-buffer",
            kind = AboutEntityKind.Library,
            name = "block-buffer",
            description = "Buffer types for block processing of data.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/utils")
            )
        ),
        AboutEntity(
            id = "lib.rust.bumpalo",
            kind = AboutEntityKind.Library,
            name = "bumpalo",
            description = "A fast bump allocation arena for Rust.",
            author = "Nick Fitzgerald",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/fitzgen/bumpalo")
            )
        ),
        AboutEntity(
            id = "lib.rust.bytes",
            kind = AboutEntityKind.Library,
            name = "bytes",
            description = "Types and traits for working with bytes.",
            author = "Carl Lerche, Sean McArthur",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/tokio-rs/bytes")
            )
        ),
        AboutEntity(
            id = "lib.rust.ccm",
            kind = AboutEntityKind.Library,
            name = "ccm",
            description = "Generic implementation of the Counter with CBC-MAC (CCM) mode.",
            author = "RustCrypto Developers",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/AEADs")
            )
        ),
        AboutEntity(
            id = "lib.rust.cesu8",
            kind = AboutEntityKind.Library,
            name = "cesu8",
            description = "Convert to and from CESU-8 encoding (similar to UTF-8).",
            author = "Eric Kidd",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/emk/cesu8-rs")
            )
        ),
        AboutEntity(
            id = "lib.rust.cfg-if",
            kind = AboutEntityKind.Library,
            name = "cfg-if",
            description = "A macro to ergonomically define an item depending on a large number of #[cfg] parameters.",
            author = "Alex Crichton",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-lang/cfg-if")
            )
        ),
        AboutEntity(
            id = "lib.rust.cipher",
            kind = AboutEntityKind.Library,
            name = "cipher",
            description = "Traits for describing block ciphers and stream ciphers.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/traits")
            )
        ),
        AboutEntity(
            id = "lib.rust.cmac",
            kind = AboutEntityKind.Library,
            name = "cmac",
            description = "Generic implementation of Cipher-based Message Authentication Code.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/MACs")
            )
        ),
        AboutEntity(
            id = "lib.rust.cmov",
            kind = AboutEntityKind.Library,
            name = "cmov",
            description = "Constant-time conditional move instructions for cryptographic operations.",
            author = "RustCrypto Developers",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/utils")
            )
        ),
        AboutEntity(
            id = "lib.rust.combine",
            kind = AboutEntityKind.Library,
            name = "combine",
            description = "Fast parser combinators on arbitrary streams with zero-copy support.",
            author = "Markus Westerlind",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/Marwes/combine")
            )
        ),
        AboutEntity(
            id = "lib.rust.const-oid",
            kind = AboutEntityKind.Library,
            name = "const-oid",
            description = "Object identifier (OID) encoding and decoding for cryptography.",
            author = "RustCrypto Developers",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/formats")
            )
        ),
        AboutEntity(
            id = "lib.rust.cpubits",
            kind = AboutEntityKind.Library,
            name = "cpubits",
            description = "Compile-time detection of the target CPU word size.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/utils")
            )
        ),
        AboutEntity(
            id = "lib.rust.cpufeatures",
            kind = AboutEntityKind.Library,
            name = "cpufeatures",
            description = "Lightweight runtime CPU feature detection for aarch64, loongarch64, and x86/x86_64 targets, with no_std support and support for mobile targets including Android and iOS.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/utils")
            )
        ),
        AboutEntity(
            id = "lib.rust.crc32fast",
            kind = AboutEntityKind.Library,
            name = "crc32fast",
            description = "Fast, SIMD-accelerated CRC32 (IEEE) checksum computation.",
            author = "Sam Rijs, Alex Crichton",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/srijs/rust-crc32fast")
            )
        ),
        AboutEntity(
            id = "lib.rust.crypto-common",
            kind = AboutEntityKind.Library,
            name = "crypto-common",
            description = "Common traits used by cryptographic algorithms.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/traits")
            )
        ),
        AboutEntity(
            id = "lib.rust.ctr",
            kind = AboutEntityKind.Library,
            name = "ctr",
            description = "CTR block modes of operation.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/block-modes")
            )
        ),
        AboutEntity(
            id = "lib.rust.ctutils",
            kind = AboutEntityKind.Library,
            name = "ctutils",
            description = "Constant-time utility functions for cryptographic applications.",
            author = "RustCrypto Developers",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/utils")
            )
        ),
        AboutEntity(
            id = "lib.rust.dbl",
            kind = AboutEntityKind.Library,
            name = "dbl",
            description = "Galois field doubling operations used by cryptographic algorithms.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/utils")
            )
        ),
        AboutEntity(
            id = "lib.rust.digest",
            kind = AboutEntityKind.Library,
            name = "digest",
            description = "Traits for cryptographic hash functions and message authentication codes.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/traits")
            )
        ),
        AboutEntity(
            id = "lib.rust.equivalent",
            kind = AboutEntityKind.Library,
            name = "equivalent",
            description = "Traits for key comparison in maps.",
            author = "equivalent contributors",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/indexmap-rs/equivalent")
            )
        ),
        AboutEntity(
            id = "lib.rust.fallible-iterator",
            kind = AboutEntityKind.Library,
            name = "fallible-iterator",
            description = "Fallible iterator traits.",
            author = "Steven Fackler",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/sfackler/rust-fallible-iterator")
            )
        ),
        AboutEntity(
            id = "lib.rust.fallible-streaming-iterator",
            kind = AboutEntityKind.Library,
            name = "fallible-streaming-iterator",
            description = "Fallible streaming iteration.",
            author = "Steven Fackler",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/sfackler/fallible-streaming-iterator")
            )
        ),
        AboutEntity(
            id = "lib.rust.flate2",
            kind = AboutEntityKind.Library,
            name = "flate2",
            description = "DEFLATE compression and decompression exposed as Read/BufRead/Write streams.",
            author = "Alex Crichton, Josh Triplett",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-lang/flate2-rs")
            )
        ),
        AboutEntity(
            id = "lib.rust.foldhash",
            kind = AboutEntityKind.Library,
            name = "foldhash",
            description = "A fast, non-cryptographic, minimally DoS-resistant hashing algorithm.",
            author = "Orson Peters",
            license = "Zlib",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/orlp/foldhash")
            )
        ),
        AboutEntity(
            id = "lib.rust.form_urlencoded",
            kind = AboutEntityKind.Library,
            name = "form_urlencoded",
            description = "Parser and serializer for the application/x-www-form-urlencoded syntax, as used by HTML forms.",
            author = "The rust-url developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/servo/rust-url")
            )
        ),
        AboutEntity(
            id = "lib.rust.futures-core",
            kind = AboutEntityKind.Library,
            name = "futures-core",
            description = "Core traits and types for asynchronous futures.",
            author = "futures-core contributors",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-lang/futures-rs")
            )
        ),
        AboutEntity(
            id = "lib.rust.futures-task",
            kind = AboutEntityKind.Library,
            name = "futures-task",
            description = "Tools for working with tasks.",
            author = "futures-task contributors",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-lang/futures-rs")
            )
        ),
        AboutEntity(
            id = "lib.rust.futures-util",
            kind = AboutEntityKind.Library,
            name = "futures-util",
            description = "Common utilities and extension traits for the futures-rs library.",
            author = "futures-util contributors",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-lang/futures-rs")
            )
        ),
        AboutEntity(
            id = "lib.rust.getrandom",
            kind = AboutEntityKind.Library,
            name = "getrandom",
            description = "A small cross-platform library for retrieving random data from system source.",
            author = "The Rand Project Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-random/getrandom")
            )
        ),
        AboutEntity(
            id = "lib.rust.ghash",
            kind = AboutEntityKind.Library,
            name = "ghash",
            description = "Universal hash over GF(2^128) useful for constructing a Message Authentication Code (MAC), as in the AES-GCM authenticated encryption cipher.",
            author = "RustCrypto Developers",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/universal-hashes")
            )
        ),
        AboutEntity(
            id = "lib.rust.hashbrown",
            kind = AboutEntityKind.Library,
            name = "hashbrown",
            description = "A Rust port of Google's SwissTable hash map.",
            author = "hashbrown contributors",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-lang/hashbrown")
            )
        ),
        AboutEntity(
            id = "lib.rust.hashlink",
            kind = AboutEntityKind.Library,
            name = "hashlink",
            description = "HashMap-like containers that hold their key-value pairs in a user controllable order.",
            author = "kyren",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/kyren/hashlink")
            )
        ),
        AboutEntity(
            id = "lib.rust.hmac",
            kind = AboutEntityKind.Library,
            name = "hmac",
            description = "Generic implementation of Hash-based Message Authentication Code (HMAC).",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/MACs")
            )
        ),
        AboutEntity(
            id = "lib.rust.hybrid-array",
            kind = AboutEntityKind.Library,
            name = "hybrid-array",
            description = "Array types combining typenum-based lengths and const generics.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/hybrid-array")
            )
        ),
        AboutEntity(
            id = "lib.rust.icu_collections",
            kind = AboutEntityKind.Library,
            name = "icu_collections",
            description = "Collection of API for use in ICU libraries.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.icu_locale_core",
            kind = AboutEntityKind.Library,
            name = "icu_locale_core",
            description = "API for managing Unicode Language and Locale Identifiers.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.icu_normalizer",
            kind = AboutEntityKind.Library,
            name = "icu_normalizer",
            description = "API for normalizing text into Unicode Normalization Forms.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.icu_normalizer_data",
            kind = AboutEntityKind.Library,
            name = "icu_normalizer_data",
            description = "Data for the icu_normalizer crate.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.icu_properties",
            kind = AboutEntityKind.Library,
            name = "icu_properties",
            description = "Definitions for Unicode properties.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.icu_properties_data",
            kind = AboutEntityKind.Library,
            name = "icu_properties_data",
            description = "Data for the icu_properties crate.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.icu_provider",
            kind = AboutEntityKind.Library,
            name = "icu_provider",
            description = "Trait and struct definitions for the ICU data provider.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.idna",
            kind = AboutEntityKind.Library,
            name = "idna",
            description = "IDNA (Internationalizing Domain Names in Applications) and Punycode.",
            author = "The rust-url developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/servo/rust-url/")
            )
        ),
        AboutEntity(
            id = "lib.rust.idna_adapter",
            kind = AboutEntityKind.Library,
            name = "idna_adapter",
            description = "Back end adapter for idna.",
            author = "The rust-url developers",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/hsivonen/idna_adapter")
            )
        ),
        AboutEntity(
            id = "lib.rust.indexmap",
            kind = AboutEntityKind.Library,
            name = "indexmap",
            description = "A hash table with consistent order and fast iteration.",
            author = "indexmap contributors",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/indexmap-rs/indexmap")
            )
        ),
        AboutEntity(
            id = "lib.rust.inout",
            kind = AboutEntityKind.Library,
            name = "inout",
            description = "Custom reference types for code generic over in-place and buffer-to-buffer modes of operation.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/utils")
            )
        ),
        AboutEntity(
            id = "lib.rust.itoa",
            kind = AboutEntityKind.Library,
            name = "itoa",
            description = "Fast integer primitive to string conversion.",
            author = "David Tolnay",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/dtolnay/itoa")
            )
        ),
        AboutEntity(
            id = "lib.rust.jni",
            kind = AboutEntityKind.Library,
            name = "jni",
            description = "Rust bindings for the Java Native Interface.",
            author = "Josh Chase",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/jni-rs/jni-rs")
            )
        ),
        AboutEntity(
            id = "lib.rust.jni-sys",
            kind = AboutEntityKind.Library,
            name = "jni-sys",
            description = "Low-level Java Native Interface bindings.",
            author = "Steven Fackler, Robert Bragg",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/jni-rs/jni-sys")
            )
        ),
        AboutEntity(
            id = "lib.rust.libc",
            kind = AboutEntityKind.Library,
            name = "libc",
            description = "Raw FFI bindings to platform libraries like libc.",
            author = "The Rust Project Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-lang/libc")
            )
        ),
        AboutEntity(
            id = "lib.rust.libloading",
            kind = AboutEntityKind.Library,
            name = "libloading",
            description = "Bindings around the platform's dynamic library loading primitives with greatly improved memory safety.",
            author = "Simonas Kazlauskas",
            license = "ISC",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/nagisa/rust_libloading/")
            )
        ),
        AboutEntity(
            id = "lib.rust.libsqlite3-sys",
            kind = AboutEntityKind.Library,
            name = "libsqlite3-sys",
            description = "Rust FFI bindings and bundled SQLite implementation.",
            author = "The rusqlite developers",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rusqlite/rusqlite")
            )
        ),
        AboutEntity(
            id = "lib.rust.litemap",
            kind = AboutEntityKind.Library,
            name = "litemap",
            description = "A key-value Map implementation based on a flat, sorted Vec.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.log",
            kind = AboutEntityKind.Library,
            name = "log",
            description = "A lightweight logging facade for Rust.",
            author = "The Rust Project Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-lang/log")
            )
        ),
        AboutEntity(
            id = "lib.rust.lz4rip",
            kind = AboutEntityKind.Library,
            name = "lz4rip",
            description = "Fast, memory-safe Rust implementation of LZ4 compression with built-in dictionary training and no-alloc support.",
            author = "lz4rip contributors",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/paddor/lz4rip")
            )
        ),
        AboutEntity(
            id = "lib.rust.lz4rip-core",
            kind = AboutEntityKind.Library,
            name = "lz4rip-core",
            description = "Shared types and constants for lz4rip encode/decode crates.",
            author = "lz4rip-core contributors",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/paddor/lz4rip")
            )
        ),
        AboutEntity(
            id = "lib.rust.lz4rip-decode",
            kind = AboutEntityKind.Library,
            name = "lz4rip-decode",
            description = "LZ4 block decompression for lz4rip.",
            author = "lz4rip-decode contributors",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/paddor/lz4rip")
            )
        ),
        AboutEntity(
            id = "lib.rust.lz4rip-encode",
            kind = AboutEntityKind.Library,
            name = "lz4rip-encode",
            description = "LZ4 block compression for lz4rip.",
            author = "lz4rip-encode contributors",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/paddor/lz4rip")
            )
        ),
        AboutEntity(
            id = "lib.rust.md-5",
            kind = AboutEntityKind.Library,
            name = "md-5",
            description = "MD5 hash function.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/hashes")
            )
        ),
        AboutEntity(
            id = "lib.rust.md4",
            kind = AboutEntityKind.Library,
            name = "md4",
            description = "MD4 hash function.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/hashes")
            )
        ),
        AboutEntity(
            id = "lib.rust.memchr",
            kind = AboutEntityKind.Library,
            name = "memchr",
            description = "Provides extremely fast (uses SIMD on x86_64, aarch64 and wasm32) routines for 1, 2 or 3 byte search and single substring search.",
            author = "Andrew Gallant, bluss",
            license = "Unlicense OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/BurntSushi/memchr")
            )
        ),
        AboutEntity(
            id = "lib.rust.miniz_oxide",
            kind = AboutEntityKind.Library,
            name = "miniz_oxide",
            description = "DEFLATE compression and decompression library rewritten in Rust based on miniz.",
            author = "Frommi, oyvindln, Rich Geldreich richgel99@gmail.com",
            license = "MIT OR Zlib OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/Frommi/miniz_oxide/tree/master/miniz_oxide")
            )
        ),
        AboutEntity(
            id = "lib.rust.mio",
            kind = AboutEntityKind.Library,
            name = "mio",
            description = "Lightweight non-blocking I/O.",
            author = "Carl Lerche, Thomas de Zeeuw, Tokio Contributors",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/tokio-rs/mio")
            )
        ),
        AboutEntity(
            id = "lib.rust.num_enum",
            kind = AboutEntityKind.Library,
            name = "num_enum",
            description = "Procedural macros to make inter-operation between primitives and enums easier.",
            author = "Daniel Wagner-Hall, Daniel Henry-Mantilla, Vincent Esche",
            license = "BSD-3-Clause OR MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/illicitonion/num_enum")
            )
        ),
        AboutEntity(
            id = "lib.rust.once_cell",
            kind = AboutEntityKind.Library,
            name = "once_cell",
            description = "Single assignment cells and lazy values.",
            author = "Aleksey Kladov",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/matklad/once_cell")
            )
        ),
        AboutEntity(
            id = "lib.rust.pbkdf2",
            kind = AboutEntityKind.Library,
            name = "pbkdf2",
            description = "Generic implementation of PBKDF2.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/password-hashes")
            )
        ),
        AboutEntity(
            id = "lib.rust.percent-encoding",
            kind = AboutEntityKind.Library,
            name = "percent-encoding",
            description = "Percent encoding and decoding.",
            author = "The rust-url developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/servo/rust-url/")
            )
        ),
        AboutEntity(
            id = "lib.rust.pin-project-lite",
            kind = AboutEntityKind.Library,
            name = "pin-project-lite",
            description = "A lightweight version of pin-project written with declarative macros.",
            author = "pin-project-lite contributors",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/taiki-e/pin-project-lite")
            )
        ),
        AboutEntity(
            id = "lib.rust.polyval",
            kind = AboutEntityKind.Library,
            name = "polyval",
            description = "POLYVAL is a GHASH-like universal hash over GF(2^128) useful for constructing a Message Authentication Code (MAC).",
            author = "RustCrypto Developers",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/universal-hashes")
            )
        ),
        AboutEntity(
            id = "lib.rust.potential_utf",
            kind = AboutEntityKind.Library,
            name = "potential_utf",
            description = "Unvalidated string and character types.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.quick-xml",
            kind = AboutEntityKind.Library,
            name = "quick-xml",
            description = "High performance xml reader and writer.",
            author = "quick-xml contributors",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/tafia/quick-xml")
            )
        ),
        AboutEntity(
            id = "lib.rust.rand_core",
            kind = AboutEntityKind.Library,
            name = "rand_core",
            description = "Core random number generation traits and tools for implementation.",
            author = "The Rand Project Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-random/rand_core")
            )
        ),
        AboutEntity(
            id = "lib.rust.ring",
            kind = AboutEntityKind.Library,
            name = "ring",
            description = "Cryptographic primitives used by the Rust TLS backend.",
            author = "Brian Smith and ring contributors",
            license = "Apache-2.0 AND ISC",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/briansmith/ring")
            )
        ),
        AboutEntity(
            id = "lib.rust.rusqlite",
            kind = AboutEntityKind.Library,
            name = "rusqlite",
            description = "Rust SQLite bindings for the music library database.",
            author = "The rusqlite developers",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rusqlite/rusqlite")
            )
        ),
        AboutEntity(
            id = "lib.rust.rustls",
            kind = AboutEntityKind.Library,
            name = "rustls",
            description = "TLS protocol implementation used by the Rust HTTP client.",
            author = "rustls contributors",
            license = "Apache-2.0 OR ISC OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rustls/rustls")
            )
        ),
        AboutEntity(
            id = "lib.rust.rustls-pki-types",
            kind = AboutEntityKind.Library,
            name = "rustls-pki-types",
            description = "Shared types for the rustls PKI ecosystem.",
            author = "rustls-pki-types contributors",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rustls/pki-types")
            )
        ),
        AboutEntity(
            id = "lib.rust.rustls-webpki",
            kind = AboutEntityKind.Library,
            name = "rustls-webpki",
            description = "Web PKI X.509 certificate verification.",
            author = "rustls-webpki contributors",
            license = "ISC",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rustls/webpki")
            )
        ),
        AboutEntity(
            id = "lib.rust.serde",
            kind = AboutEntityKind.Library,
            name = "serde",
            description = "A generic serialization/deserialization framework.",
            author = "Erick Tryzelaar, David Tolnay",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/serde-rs/serde")
            )
        ),
        AboutEntity(
            id = "lib.rust.serde_core",
            kind = AboutEntityKind.Library,
            name = "serde_core",
            description = "Serde traits only, with no support for derive -- use the serde crate instead.",
            author = "Erick Tryzelaar, David Tolnay",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/serde-rs/serde")
            )
        ),
        AboutEntity(
            id = "lib.rust.serde_json",
            kind = AboutEntityKind.Library,
            name = "serde_json",
            description = "A JSON serialization file format.",
            author = "Erick Tryzelaar, David Tolnay",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/serde-rs/json")
            )
        ),
        AboutEntity(
            id = "lib.rust.sha1",
            kind = AboutEntityKind.Library,
            name = "sha1",
            description = "SHA-1 hash function.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/hashes")
            )
        ),
        AboutEntity(
            id = "lib.rust.sha2",
            kind = AboutEntityKind.Library,
            name = "sha2",
            description = "Pure Rust implementation of the SHA-2 hash function family including SHA-224, SHA-256, SHA-384, and SHA-512.",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/hashes")
            )
        ),
        AboutEntity(
            id = "lib.rust.simd-adler32",
            kind = AboutEntityKind.Library,
            name = "simd-adler32",
            description = "A SIMD-accelerated Adler-32 hash algorithm implementation.",
            author = "Marvin Countryman",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/mcountryman/simd-adler32")
            )
        ),
        AboutEntity(
            id = "lib.rust.slab",
            kind = AboutEntityKind.Library,
            name = "slab",
            description = "Pre-allocated storage for a uniform data type.",
            author = "Carl Lerche",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/tokio-rs/slab")
            )
        ),
        AboutEntity(
            id = "lib.rust.smallvec",
            kind = AboutEntityKind.Library,
            name = "smallvec",
            description = "'Small vector' optimization: store up to a small number of items on the stack.",
            author = "The Servo Project Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/servo/rust-smallvec")
            )
        ),
        AboutEntity(
            id = "lib.smb2",
            kind = AboutEntityKind.Library,
            name = "smb2",
            description = "Rust SMB2/3 client for network share browsing and streaming.",
            author = "David Veszelovszki and contributors",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/vdavid/smb2")
            )
        ),
        AboutEntity(
            id = "lib.rust.socket2",
            kind = AboutEntityKind.Library,
            name = "socket2",
            description = "Utilities for handling networking sockets with a maximal amount of configuration possible intended.",
            author = "Alex Crichton, Thomas de Zeeuw",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-lang/socket2")
            )
        ),
        AboutEntity(
            id = "lib.rust.stable_deref_trait",
            kind = AboutEntityKind.Library,
            name = "stable_deref_trait",
            description = "An unsafe marker trait for types like Box and Rc that dereference to a stable address even when moved, and hence can be used with libraries such as owning_ref and rental.",
            author = "Robert Grosse",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/storyyeller/stable_deref_trait")
            )
        ),
        AboutEntity(
            id = "lib.rust.subtle",
            kind = AboutEntityKind.Library,
            name = "subtle",
            description = "Pure-Rust traits and utilities for constant-time cryptographic implementations.",
            author = "Isis Lovecruft, Henry de Valence",
            license = "BSD-3-Clause",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/dalek-cryptography/subtle")
            )
        ),
        AboutEntity(
            id = "lib.rust.thiserror",
            kind = AboutEntityKind.Library,
            name = "thiserror",
            description = "derive(Error).",
            author = "David Tolnay",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/dtolnay/thiserror")
            )
        ),
        AboutEntity(
            id = "lib.rust.tinystr",
            kind = AboutEntityKind.Library,
            name = "tinystr",
            description = "A small ASCII-only bounded length string representation.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.tokio",
            kind = AboutEntityKind.Library,
            name = "tokio",
            description = "An event-driven, non-blocking I/O platform for writing asynchronous I/O backed applications.",
            author = "Tokio Contributors",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/tokio-rs/tokio")
            )
        ),
        AboutEntity(
            id = "lib.rust.typenum",
            kind = AboutEntityKind.Library,
            name = "typenum",
            description = "Compile-time type-level integers and numeric operations.",
            author = "typenum contributors",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/paholg/typenum")
            )
        ),
        AboutEntity(
            id = "lib.rust.universal-hash",
            kind = AboutEntityKind.Library,
            name = "universal-hash",
            description = "Traits which describe the functionality of universal hash functions (UHFs).",
            author = "RustCrypto Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/traits")
            )
        ),
        AboutEntity(
            id = "lib.rust.untrusted",
            kind = AboutEntityKind.Library,
            name = "untrusted",
            description = "Safe, fast, zero-panic, zero-crashing, zero-allocation parsing of untrusted inputs in Rust.",
            author = "Brian Smith",
            license = "ISC",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/briansmith/untrusted")
            )
        ),
        AboutEntity(
            id = "lib.ureq",
            kind = AboutEntityKind.Library,
            name = "ureq",
            description = "HTTP client for network browsing and downloads.",
            author = "ureq contributors",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/algesten/ureq")
            )
        ),
        AboutEntity(
            id = "lib.rust.url",
            kind = AboutEntityKind.Library,
            name = "url",
            description = "URL library for Rust, based on the WHATWG URL Standard.",
            author = "The rust-url developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/servo/rust-url")
            )
        ),
        AboutEntity(
            id = "lib.rust.utf8_iter",
            kind = AboutEntityKind.Library,
            name = "utf8_iter",
            description = "Iterator by char over potentially-invalid UTF-8 in &[u8].",
            author = "Henri Sivonen",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/hsivonen/utf8_iter")
            )
        ),
        AboutEntity(
            id = "lib.rust.webpki-roots",
            kind = AboutEntityKind.Library,
            name = "webpki-roots",
            description = "Mozilla CA root certificates used by the TLS backend.",
            author = "webpki-roots contributors",
            license = "CDLA-Permissive-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rustls/webpki-roots")
            )
        ),
        AboutEntity(
            id = "lib.rust.writeable",
            kind = AboutEntityKind.Library,
            name = "writeable",
            description = "A more efficient alternative to fmt::Display.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.yoke",
            kind = AboutEntityKind.Library,
            name = "yoke",
            description = "Abstraction allowing borrowed data to be carried along with the backing data it borrows from.",
            author = "Manish Goregaokar",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.zerofrom",
            kind = AboutEntityKind.Library,
            name = "zerofrom",
            description = "ZeroFrom trait for constructing.",
            author = "Manish Goregaokar",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.zeroize",
            kind = AboutEntityKind.Library,
            name = "zeroize",
            description = "Secure erasure of sensitive data from memory.",
            author = "The RustCrypto Project Developers",
            license = "Apache-2.0 OR MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/RustCrypto/utils")
            )
        ),
        AboutEntity(
            id = "lib.rust.zerotrie",
            kind = AboutEntityKind.Library,
            name = "zerotrie",
            description = "A data structure that efficiently maps strings to integers.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.zerovec",
            kind = AboutEntityKind.Library,
            name = "zerovec",
            description = "Zero-copy vector backed by a byte array.",
            author = "The ICU4X Project Developers",
            license = "Unicode-3.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/unicode-org/icu4x")
            )
        ),
        AboutEntity(
            id = "lib.rust.zip",
            kind = AboutEntityKind.Library,
            name = "zip",
            description = "Library to support the reading and writing of zip files.",
            author = "Mathijs van de Nes, Marli Frost, Ryan Levick, Chris Hennick",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/zip-rs/zip2.git")
            )
        ),
        AboutEntity(
            id = "lib.rust.zmij",
            kind = AboutEntityKind.Library,
            name = "zmij",
            description = "A double-to-string conversion algorithm based on Schubfach and yy.",
            author = "David Tolnay",
            license = "MIT",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/dtolnay/zmij")
            )
        ),
        AboutEntity(
            id = "lib.rust.zopfli",
            kind = AboutEntityKind.Library,
            name = "zopfli",
            description = "A Rust implementation of the Zopfli compression algorithm.",
            author = "zopfli contributors",
            license = "Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/zopfli-rs/zopfli")
            )
        ),
        AboutEntity(
            id = "lib.rust.sqlite",
            kind = AboutEntityKind.Library,
            name = "SQLite",
            description = "Embedded SQL database engine used by rusqlite.",
            author = "D. Richard Hipp and SQLite contributors",
            license = "Public domain",
            links = listOf(
                AboutEntityLink("Source", "https://sqlite.org/")
            )
        ),
        AboutEntity(
            id = "lib.rust.std",
            kind = AboutEntityKind.Library,
            name = "Rust Standard Library",
            description = "Standard library and runtime linked into the Rust application core.",
            author = "The Rust Project Developers",
            license = "MIT OR Apache-2.0",
            links = listOf(
                AboutEntityLink("Source", "https://github.com/rust-lang/rust/tree/master/library"),
                AboutEntityLink("Licenses", "https://www.rust-lang.org/policies/licenses")
            )
        )
    )

    private val pluginNameToCoreId: Map<String, String> = mapOf(
        DecoderNames.PLATFORM_DOLBY to "core.platformdolby",
        DecoderNames.FFMPEG to "core.ffmpeg",
        DecoderNames.LIB_OPEN_MPT to "core.libopenmpt",
        DecoderNames.VGM_PLAY to "core.vgmplay",
        DecoderNames.GAME_MUSIC_EMU to "core.gme",
        DecoderNames.C_RSID to "core.crsid",
        DecoderNames.LIB_SID_PLAY_FP to "core.libsidplayfp",
        DecoderNames.LAZY_USF2 to "core.lazyusf2",
        DecoderNames.VIO2_SF to "core.vio2sf",
        DecoderNames.LIB_UPSE to "core.libupse",
        DecoderNames.VIOGSF to "core.viogsf",
        DecoderNames.SC68 to "core.sc68",
        DecoderNames.AD_PLUG to "core.adplug",
        DecoderNames.FLUID_SYNTH to "core.fluidsynth",
        DecoderNames.UADE to "core.uade",
        DecoderNames.HIVELY_TRACKER to "core.hivelytracker",
        DecoderNames.KLYSTRACK to "core.klystrack",
        DecoderNames.FURNACE to "core.furnace",
        DecoderNames.LIB_DN_FAMITRACKER to "core.dnfamitracker",
        DecoderNames.AYFLY to "core.ayfly",
        DecoderNames.LIBXMP to "core.libxmp",
        DecoderNames.UFMOD to "core.ufmod",
        DecoderNames.NEZPLUGPP to "core.nezplugpp"
    )

    private val entityById: Map<String, AboutEntity> = (coreEntries + libraryEntries).associateBy { it.id }

    val cores: List<AboutEntity>
        get() = coreEntries

    private val libraryGroups = libraryEntries.partition { entry ->
        entry.id == "lib.smb2" || entry.id == "lib.ureq" ||
            (entry.id.startsWith("lib.rust.") && entry.id != "lib.rust.sqlite")
    }

    val libraries: List<AboutEntity>
        get() = libraryGroups.second

    val rustCrates: List<AboutEntity>
        get() = libraryGroups.first

    private val generatedVersionResolver: (String) -> String? = { entityId ->
        try {
            val clazz = Class.forName("com.flopster101.siliconplayer.GeneratedAboutVersions")
            val method = clazz.getMethod("versionForId", String::class.java)
            method.invoke(null, entityId) as? String
        } catch (_: Throwable) {
            null
        }
    }

    fun resolveVersion(entityId: String): String? {
        return generatedVersionResolver(entityId)
    }

    private val generatedLicenseAssetResolver: (String) -> List<String> = { entityId ->
        try {
            val clazz = Class.forName("com.flopster101.siliconplayer.GeneratedLicenseAssets")
            val method = clazz.getMethod("assetsForId", String::class.java)
            @Suppress("UNCHECKED_CAST")
            (method.invoke(null, entityId) as? List<String>) ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    val applicationEntity = AboutEntity(
        id = "app.siliconplayer",
        kind = AboutEntityKind.Library,
        name = "Silicon Player",
        description = "Open-source, multi-format chiptune, tracker and modern music player.",
        author = "Nahuel Gomez (Flopster101) and contributors",
        license = "GPL-3.0",
        links = listOf(
            AboutEntityLink("GitHub", "https://github.com/SiliconPlayer/SiliconPlayer")
        )
    )

    /** Bundled license assets for [entityId]; empty when the library ships none. */
    fun resolveLicenseAssets(entityId: String): List<String> {
        return generatedLicenseAssetResolver(entityId)
    }

    fun resolveCoreForPlugin(pluginName: String): AboutEntity? {
        val canonicalName = canonicalDecoderNameForAlias(pluginName) ?: pluginName
        val id = pluginNameToCoreId[canonicalName] ?: return null
        return entityById[id]
    }
}
