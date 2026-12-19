//! Core-preference to native decoder option mapping.
//!
//! Translates persisted decoder preference keys into the core sample-rate or
//! option push the native bridge expects, including clamping/formatting
//! defaults. Kotlin only reads the stored value and performs the push.

use serde_json::{json, Value};

pub const DECODER_FFMPEG: &str = "FFmpeg";
pub const DECODER_LIB_OPEN_MPT: &str = "libopenmpt";
pub const DECODER_LIBXMP: &str = "libxmp";
pub const DECODER_UFMOD: &str = "uFMOD-C";
pub const DECODER_AYFLY: &str = "ayfly";
pub const DECODER_VGM_PLAY: &str = "VGMPlay";
pub const DECODER_GAME_MUSIC_EMU: &str = "Game Music Emu";
pub const DECODER_C_RSID: &str = "cRSID";
pub const DECODER_LIB_SID_PLAY_FP: &str = "libsidplayfp";
pub const DECODER_LAZY_USF2: &str = "lazyusf2";
pub const DECODER_VIO2_SF: &str = "vio2sf";
pub const DECODER_LIB_UPSE: &str = "libupse";
pub const DECODER_VIOGSF: &str = "viogsf";
pub const DECODER_NEZPLUGPP: &str = "NEZplug++";
pub const DECODER_SC68: &str = "SC68";
pub const DECODER_AD_PLUG: &str = "AdPlug";
pub const DECODER_UADE: &str = "UADE";
pub const DECODER_HIVELY_TRACKER: &str = "HivelyTracker";
pub const DECODER_KLYSTRACK: &str = "klystrack-plus";
pub const DECODER_FURNACE: &str = "Furnace";
pub const DECODER_LIB_DN_FAMITRACKER: &str = "libdnfamitracker";
pub const DECODER_FLUID_SYNTH: &str = "FluidSynth";

pub const POLICY_LIVE: &str = "live";
pub const POLICY_RESTART: &str = "restart";

#[derive(Debug, Clone, PartialEq)]
pub enum CorePush {
    Rate { core: String, rate_hz: i32 },
    Option {
        core: String,
        option: String,
        value: String,
        policy: &'static str,
        label: String,
    },
    None,
}

impl CorePush {
    pub fn to_json(&self) -> String {
        match self {
            CorePush::Rate { core, rate_hz } => json!({
                "kind": "rate",
                "core": core,
                "rate": rate_hz,
            })
            .to_string(),
            CorePush::Option {
                core,
                option,
                value,
                policy,
                label,
            } => json!({
                "kind": "option",
                "core": core,
                "option": option,
                "value": value,
                "policy": policy,
                "label": label,
            })
            .to_string(),
            CorePush::None => "{\"kind\":\"none\"}".to_string(),
        }
    }
}

fn plain_rate(raw: i64) -> i32 {
    if raw <= 0 {
        0
    } else {
        raw as i32
    }
}

fn clamped_rate(raw: i64) -> i32 {
    if raw <= 0 {
        0
    } else {
        raw.clamp(8000, 192000) as i32
    }
}

fn percent2(raw: i64) -> String {
    format!("{:.2}", raw as f64 / 100.0)
}

fn int_val(value: &Value, default: i64) -> i64 {
    match value {
        Value::Number(n) => n.as_i64().or_else(|| n.as_f64().map(|f| f as i64)).unwrap_or(default),
        Value::Bool(b) => {
            if *b {
                1
            } else {
                0
            }
        }
        _ => default,
    }
}

fn bool_val(value: &Value, default: bool) -> bool {
    match value {
        Value::Bool(b) => *b,
        _ => default,
    }
}

fn str_val(value: &Value, default: &str) -> String {
    match value {
        Value::String(s) => s.clone(),
        _ => default.to_string(),
    }
}

fn rate(core: &str, rate_hz: i32) -> CorePush {
    CorePush::Rate {
        core: core.to_string(),
        rate_hz,
    }
}

fn opt(
    core: &str,
    option: &str,
    value: String,
    policy: &'static str,
    label: &str,
) -> CorePush {
    CorePush::Option {
        core: core.to_string(),
        option: option.to_string(),
        value,
        policy,
        label: label.to_string(),
    }
}

/// Default chip-core selections for the VGMPlay per-chip emulator prefs.
/// Mirrors VgmPlayConfig.chipCoreSpecs.
pub fn vgm_chip_default(chip_key: &str) -> i64 {
    match chip_key {
        "YM2608" | "c6280" => 1,
        _ => 0,
    }
}

/// Plan the native push for one stored preference key. `value` is the stored
/// pref value (or `Null` when the key is not present); `extra` carries the
/// already-resolved soundfont path list for `fluidsynth_soundfonts`.
pub fn plan_core_push(key: &str, value: &Value, extra: Option<&str>) -> CorePush {
    let int = |default: i64| int_val(value, default);
    let bool_of = |default: bool| bool_val(value, default);
    let str_or = |default: &str| str_val(value, default);

    match key {
        "core_rate_ffmpeg" => rate(DECODER_FFMPEG, plain_rate(int(0))),
        "ffmpeg_gapless_repeat_track" => opt(
            DECODER_FFMPEG,
            "ffmpeg.gapless_repeat_track",
            bool_of(false).to_string(),
            POLICY_LIVE,
            "Gapless repeat track",
        ),
        "core_rate_openmpt" => rate(DECODER_LIB_OPEN_MPT, plain_rate(int(0))),
        "core_rate_vgmplay" => rate(DECODER_VGM_PLAY, plain_rate(int(0))),
        "core_rate_gme" => rate(DECODER_GAME_MUSIC_EMU, plain_rate(int(0))),
        "core_rate_crsid" => rate(DECODER_C_RSID, plain_rate(int(0))),
        "core_rate_sidplayfp" => rate(DECODER_LIB_SID_PLAY_FP, plain_rate(int(0))),
        "core_rate_lazyusf2" => rate(DECODER_LAZY_USF2, plain_rate(int(0))),
        "core_rate_adplug" => rate(DECODER_AD_PLUG, clamped_rate(int(0))),
        "core_rate_xmp" => rate(DECODER_LIBXMP, clamped_rate(int(0))),
        "core_rate_ufmod" => rate(DECODER_UFMOD, clamped_rate(int(0))),
        "core_rate_ayfly" => rate(DECODER_AYFLY, clamped_rate(int(0))),
        "core_rate_hivelytracker" => rate(DECODER_HIVELY_TRACKER, clamped_rate(int(0))),
        "core_rate_klystrack" => rate(DECODER_KLYSTRACK, clamped_rate(int(0))),
        "core_rate_dnfamitracker" => rate(DECODER_LIB_DN_FAMITRACKER, clamped_rate(int(0))),
        "core_rate_furnace" => rate(DECODER_FURNACE, clamped_rate(int(0))),
        "core_rate_uade" => rate(DECODER_UADE, clamped_rate(int(0))),
        "core_rate_sc68" => rate(DECODER_SC68, clamped_rate(int(0))),
        "xmp_interpolation" => {
            let v = int(0).clamp(0, 2);
            let option_value = match v {
                0 => "nearest",
                2 => "spline",
                _ => "linear",
            };
            opt(
                DECODER_LIBXMP,
                "xmp.interpolation",
                option_value.to_string(),
                POLICY_LIVE,
                "Interpolation",
            )
        }
        "xmp_stereo_separation_percent" => opt(
            DECODER_LIBXMP,
            "xmp.stereo_separation",
            int(100).clamp(-100, 100).to_string(),
            POLICY_LIVE,
            "Stereo separation",
        ),
        "xmp_amiga_stereo_separation_percent" => opt(
            DECODER_LIBXMP,
            "xmp.amiga_stereo_separation",
            int(100).clamp(-100, 100).to_string(),
            POLICY_LIVE,
            "Amiga stereo separation",
        ),
        "xmp_amiga_model" => opt(
            DECODER_LIBXMP,
            "xmp.amiga_model",
            int(0).clamp(0, 2).to_string(),
            POLICY_LIVE,
            "Amiga mixing",
        ),
        "ayfly_oversample" => opt(
            DECODER_AYFLY,
            "ayfly.oversample",
            int(0).clamp(1, 8).to_string(),
            POLICY_LIVE,
            "Oversampling",
        ),
        "ayfly_chip_type" => opt(
            DECODER_AYFLY,
            "ayfly.chip_type",
            int(0).clamp(-1, 1).to_string(),
            POLICY_LIVE,
            "Chip model",
        ),
        "ayfly_mix_type" => opt(
            DECODER_AYFLY,
            "ayfly.mix_type",
            int(0).clamp(-1, 5).to_string(),
            POLICY_LIVE,
            "Stereo mix order",
        ),
        "ayfly_int_freq" => opt(
            DECODER_AYFLY,
            "ayfly.int_freq",
            int(0).clamp(0, 1000).to_string(),
            POLICY_LIVE,
            "Interrupt frequency",
        ),
        "ayfly_stereo_separation_percent" => opt(
            DECODER_AYFLY,
            "ayfly.stereo_separation",
            int(67).clamp(0, 100).to_string(),
            POLICY_LIVE,
            "Stereo separation",
        ),
        "core_rate_fluidsynth" => rate(DECODER_FLUID_SYNTH, clamped_rate(int(0))),
        "fluidsynth_gain_percent" => opt(
            DECODER_FLUID_SYNTH,
            "fluidsynth.gain",
            int(100).clamp(0, 200).to_string(),
            POLICY_LIVE,
            "Master gain",
        ),
        "fluidsynth_polyphony" => opt(
            DECODER_FLUID_SYNTH,
            "fluidsynth.polyphony",
            int(64).clamp(16, 256).to_string(),
            POLICY_RESTART,
            "Polyphony",
        ),
        "fluidsynth_reverb" => opt(
            DECODER_FLUID_SYNTH,
            "fluidsynth.reverb",
            bool_of(true).to_string(),
            POLICY_LIVE,
            "Reverb",
        ),
        "fluidsynth_chorus" => opt(
            DECODER_FLUID_SYNTH,
            "fluidsynth.chorus",
            bool_of(true).to_string(),
            POLICY_LIVE,
            "Chorus",
        ),
        "fluidsynth_soundfonts" => opt(
            DECODER_FLUID_SYNTH,
            "fluidsynth.soundfonts",
            extra.map(|s| s.to_string()).unwrap_or_else(|| str_or("")),
            POLICY_RESTART,
            "SoundFont",
        ),
        "adplug_opl_engine" => opt(
            DECODER_AD_PLUG,
            "adplug.opl_engine",
            int(0).clamp(0, 3).to_string(),
            POLICY_RESTART,
            "Adlib core",
        ),
        "lazyusf2_use_hle_audio" => opt(
            DECODER_LAZY_USF2,
            "lazyusf2.use_hle_audio",
            bool_of(true).to_string(),
            POLICY_RESTART,
            "Use HLE audio",
        ),
        "vio2sf_interpolation_quality" => opt(
            DECODER_VIO2_SF,
            "vio2sf.interpolation_quality",
            int(0).clamp(0, 4).to_string(),
            POLICY_LIVE,
            "Interpolation quality",
        ),
        "sc68_asid" => opt(
            DECODER_SC68,
            "sc68.asid",
            int(0).clamp(0, 2).to_string(),
            POLICY_RESTART,
            "aSID filter",
        ),
        "sc68_default_time_seconds" => opt(
            DECODER_SC68,
            "sc68.default_time_seconds",
            int(0).clamp(0, 24 * 60 * 60 - 1).to_string(),
            POLICY_RESTART,
            "Default track time",
        ),
        "sc68_ym_engine" => opt(
            DECODER_SC68,
            "sc68.ym_engine",
            int(0).clamp(0, 1).to_string(),
            POLICY_RESTART,
            "YM engine",
        ),
        "sc68_ym_volmodel" => opt(
            DECODER_SC68,
            "sc68.ym_volmodel",
            int(0).clamp(0, 1).to_string(),
            POLICY_RESTART,
            "YM volume model",
        ),
        "sc68_amiga_filter" => opt(
            DECODER_SC68,
            "sc68.amiga_filter",
            bool_of(false).to_string(),
            POLICY_RESTART,
            "Amiga filter",
        ),
        "sc68_amiga_blend" => opt(
            DECODER_SC68,
            "sc68.amiga_blend",
            int(0).clamp(0, 255).to_string(),
            POLICY_RESTART,
            "Amiga blend",
        ),
        "sc68_amiga_clock" => opt(
            DECODER_SC68,
            "sc68.amiga_clock",
            int(0).clamp(0, 1).to_string(),
            POLICY_RESTART,
            "Amiga clock",
        ),
        "uade_filter_enabled" => opt(
            DECODER_UADE,
            "uade.filter_enabled",
            bool_of(true).to_string(),
            POLICY_RESTART,
            "Paula filter",
        ),
        "uade_ntsc_mode" => opt(
            DECODER_UADE,
            "uade.ntsc_mode",
            bool_of(false).to_string(),
            POLICY_RESTART,
            "NTSC mode",
        ),
        "uade_panning_mode" => opt(
            DECODER_UADE,
            "uade.panning_mode",
            int(0).clamp(0, 4).to_string(),
            POLICY_RESTART,
            "Panning",
        ),
        "hivelytracker_panning_mode" => opt(
            DECODER_HIVELY_TRACKER,
            "hivelytracker.panning_mode",
            int(0).clamp(-1, 4).to_string(),
            POLICY_LIVE,
            "Stereo panning",
        ),
        "hivelytracker_mix_gain_percent" => {
            let raw = int(100);
            let v = if raw < 0 {
                -1
            } else {
                raw.clamp(25, 300)
            };
            opt(
                DECODER_HIVELY_TRACKER,
                "hivelytracker.mix_gain_percent",
                v.to_string(),
                POLICY_LIVE,
                "Replay mix gain",
            )
        }
        "klystrack_player_quality" => opt(
            DECODER_KLYSTRACK,
            "klystrack.player_quality",
            int(0).clamp(0, 4).to_string(),
            POLICY_LIVE,
            "Replay quality",
        ),
        "dnfamitracker_seek_exact" => opt(
            DECODER_LIB_DN_FAMITRACKER,
            "dnfamitracker.seek_exact",
            bool_of(false).to_string(),
            POLICY_LIVE,
            "Exact seeking",
        ),
        "dnfamitracker_scope_dc_block" => opt(
            DECODER_LIB_DN_FAMITRACKER,
            "dnfamitracker.scope_dc_block",
            bool_of(true).to_string(),
            POLICY_LIVE,
            "Scope DC blocker",
        ),
        "furnace_scope_dc_block" => opt(
            DECODER_FURNACE,
            "furnace.scope_dc_block",
            bool_of(true).to_string(),
            POLICY_LIVE,
            "Scope DC blocker",
        ),
        "furnace_ym2612_core" => opt(
            DECODER_FURNACE,
            "furnace.ym2612_core",
            int(0).clamp(0, 2).to_string(),
            POLICY_RESTART,
            "YM2612 core",
        ),
        "furnace_sn_core" => opt(
            DECODER_FURNACE,
            "furnace.sn_core",
            int(0).clamp(0, 1).to_string(),
            POLICY_RESTART,
            "SN76489 core",
        ),
        "furnace_nes_core" => opt(
            DECODER_FURNACE,
            "furnace.nes_core",
            int(0).clamp(0, 1).to_string(),
            POLICY_RESTART,
            "NES core",
        ),
        "furnace_c64_core" => opt(
            DECODER_FURNACE,
            "furnace.c64_core",
            int(0).clamp(0, 2).to_string(),
            POLICY_RESTART,
            "C64 core",
        ),
        "furnace_gb_quality" => opt(
            DECODER_FURNACE,
            "furnace.gb_quality",
            int(0).clamp(0, 5).to_string(),
            POLICY_LIVE,
            "Game Boy quality",
        ),
        "furnace_dsid_quality" => opt(
            DECODER_FURNACE,
            "furnace.dsid_quality",
            int(0).clamp(0, 5).to_string(),
            POLICY_LIVE,
            "dSID quality",
        ),
        "furnace_ay_core" => opt(
            DECODER_FURNACE,
            "furnace.ay_core",
            int(0).clamp(0, 1).to_string(),
            POLICY_LIVE,
            "AY core",
        ),
        "crsid_clock_mode" => opt(
            DECODER_C_RSID,
            "crsid.clock_mode",
            int(0).clamp(0, 2).to_string(),
            POLICY_RESTART,
            "Timing standard",
        ),
        "crsid_sid_model_mode" => opt(
            DECODER_C_RSID,
            "crsid.sid_model_mode",
            int(0).clamp(0, 2).to_string(),
            POLICY_RESTART,
            "SID model",
        ),
        "crsid_quality_mode" => opt(
            DECODER_C_RSID,
            "crsid.quality_mode",
            int(0).clamp(0, 2).to_string(),
            POLICY_RESTART,
            "Emulation quality",
        ),
        "crsid_filter_6581_preset" => opt(
            DECODER_C_RSID,
            "crsid.filter_6581_preset",
            int(0).clamp(0, 3).to_string(),
            POLICY_RESTART,
            "6581 filter preset",
        ),
        "sidplayfp_backend" => {
            let v = int(0).clamp(0, 2);
            let engine = match v {
                1 => "sidlite",
                2 => "resid",
                _ => "residfp",
            };
            opt(
                DECODER_LIB_SID_PLAY_FP,
                "sidplayfp.backend",
                engine.to_string(),
                POLICY_LIVE,
                "Engine",
            )
        }
        "sidplayfp_clock_mode" => opt(
            DECODER_LIB_SID_PLAY_FP,
            "sidplayfp.clock_mode",
            int(0).clamp(0, 2).to_string(),
            POLICY_LIVE,
            "Timing standard",
        ),
        "sidplayfp_sid_model_mode" => opt(
            DECODER_LIB_SID_PLAY_FP,
            "sidplayfp.sid_model_mode",
            int(0).clamp(0, 2).to_string(),
            POLICY_LIVE,
            "SID model",
        ),
        "sidplayfp_filter_6581_enabled" => opt(
            DECODER_LIB_SID_PLAY_FP,
            "sidplayfp.filter_6581_enabled",
            bool_of(true).to_string(),
            POLICY_LIVE,
            "Filter for MOS6581",
        ),
        "sidplayfp_filter_8580_enabled" => opt(
            DECODER_LIB_SID_PLAY_FP,
            "sidplayfp.filter_8580_enabled",
            bool_of(true).to_string(),
            POLICY_LIVE,
            "Filter for MOS8580",
        ),
        "sidplayfp_digiboost_8580" => opt(
            DECODER_LIB_SID_PLAY_FP,
            "sidplayfp.digiboost_8580",
            bool_of(false).to_string(),
            POLICY_RESTART,
            "Digi boost (8580)",
        ),
        "sidplayfp_filter_curve_6581" => opt(
            DECODER_LIB_SID_PLAY_FP,
            "sidplayfp.filter_curve_6581",
            percent2(int(50).clamp(0, 100)),
            POLICY_LIVE,
            "Filter curve 6581",
        ),
        "sidplayfp_filter_range_6581" => opt(
            DECODER_LIB_SID_PLAY_FP,
            "sidplayfp.filter_range_6581",
            percent2(int(50).clamp(0, 100)),
            POLICY_LIVE,
            "Filter range 6581",
        ),
        "sidplayfp_filter_curve_8580" => opt(
            DECODER_LIB_SID_PLAY_FP,
            "sidplayfp.filter_curve_8580",
            percent2(int(50).clamp(0, 100)),
            POLICY_LIVE,
            "Filter curve 8580",
        ),
        "sidplayfp_residfp_fast_sampling" => opt(
            DECODER_LIB_SID_PLAY_FP,
            "sidplayfp.residfp_fast_sampling",
            bool_of(false).to_string(),
            POLICY_RESTART,
            "Fast sampling",
        ),
        "sidplayfp_residfp_combined_waveforms_strength" => opt(
            DECODER_LIB_SID_PLAY_FP,
            "sidplayfp.residfp_combined_waveforms_strength",
            int(50).clamp(0, 2).to_string(),
            POLICY_LIVE,
            "Combined waveforms",
        ),
        "gme_tempo_percent" => opt(
            DECODER_GAME_MUSIC_EMU,
            "gme.tempo",
            percent2(int(100).clamp(50, 200)),
            POLICY_LIVE,
            "Tempo",
        ),
        "gme_stereo_separation_percent" => opt(
            DECODER_GAME_MUSIC_EMU,
            "gme.stereo_separation",
            percent2(int(100).clamp(0, 100)),
            POLICY_LIVE,
            "Stereo separation",
        ),
        "gme_echo_enabled" => opt(
            DECODER_GAME_MUSIC_EMU,
            "gme.echo_enabled",
            bool_of(false).to_string(),
            POLICY_LIVE,
            "SPC echo",
        ),
        "gme_accuracy_enabled" => opt(
            DECODER_GAME_MUSIC_EMU,
            "gme.accuracy_enabled",
            bool_of(true).to_string(),
            POLICY_LIVE,
            "High accuracy emulation",
        ),
        "gme_eq_treble_decibel" => opt(
            DECODER_GAME_MUSIC_EMU,
            "gme.eq_treble_db",
            int(0).clamp(-50, 5).to_string(),
            POLICY_LIVE,
            "EQ treble",
        ),
        "gme_eq_bass_hz" => opt(
            DECODER_GAME_MUSIC_EMU,
            "gme.eq_bass_hz",
            int(0).clamp(1, 1000).to_string(),
            POLICY_LIVE,
            "EQ bass",
        ),
        "gme_spc_use_builtin_fade" => opt(
            DECODER_GAME_MUSIC_EMU,
            "gme.spc_use_builtin_fade",
            bool_of(true).to_string(),
            POLICY_RESTART,
            "SPC built-in fade",
        ),
        "gme_spc_interpolation" => opt(
            DECODER_GAME_MUSIC_EMU,
            "gme.spc_interpolation",
            int(0).clamp(-2, 2).to_string(),
            POLICY_RESTART,
            "SPC interpolation",
        ),
        "gme_spc_use_native_sample_rate" => opt(
            DECODER_GAME_MUSIC_EMU,
            "gme.spc_use_native_sample_rate",
            bool_of(false).to_string(),
            POLICY_RESTART,
            "Use native SPC sample rate",
        ),
        // Unknown-duration is a single pref pushed to four cores; Kotlin
        // expands the multi-push plan.
        "unknown_track_duration_seconds" => CorePush::None,
        "vgmplay_loop_count" => opt(
            DECODER_VGM_PLAY,
            "vgmplay.loop_count",
            int(2).clamp(1, 99).to_string(),
            POLICY_LIVE,
            "Loop count",
        ),
        "vgmplay_allow_non_looping_loop" => opt(
            DECODER_VGM_PLAY,
            "vgmplay.allow_non_looping_loop",
            bool_of(false).to_string(),
            POLICY_LIVE,
            "Allow non-looping loop",
        ),
        "vgmplay_vsync_rate" => {
            let raw = int(60);
            let v = if raw == 50 || raw == 60 { raw } else { 0 };
            opt(
                DECODER_VGM_PLAY,
                "vgmplay.vsync_rate_hz",
                v.to_string(),
                POLICY_LIVE,
                "VSync mode",
            )
        }
        "vgmplay_resample_mode" => opt(
            DECODER_VGM_PLAY,
            "vgmplay.resample_mode",
            int(0).clamp(0, 2).to_string(),
            POLICY_RESTART,
            "Resampling mode",
        ),
        "vgmplay_chip_sample_mode" => opt(
            DECODER_VGM_PLAY,
            "vgmplay.chip_sample_mode",
            int(0).clamp(0, 2).to_string(),
            POLICY_RESTART,
            "Chip sample mode",
        ),
        "vgmplay_chip_sample_rate" => opt(
            DECODER_VGM_PLAY,
            "vgmplay.chip_sample_rate_hz",
            int(0).clamp(8000, 192000).to_string(),
            POLICY_RESTART,
            "Chip sample rate",
        ),
        "openmpt_stereo_separation_percent" => opt(
            DECODER_LIB_OPEN_MPT,
            "openmpt.stereo_separation_percent",
            int(100).to_string(),
            POLICY_LIVE,
            "Stereo separation",
        ),
        "openmpt_stereo_separation_amiga_percent" => opt(
            DECODER_LIB_OPEN_MPT,
            "openmpt.stereo_separation_amiga_percent",
            int(100).to_string(),
            POLICY_LIVE,
            "Amiga stereo separation",
        ),
        "openmpt_interpolation_filter_length" => opt(
            DECODER_LIB_OPEN_MPT,
            "openmpt.interpolation_filter_length",
            int(8).to_string(),
            POLICY_LIVE,
            "Interpolation filter",
        ),
        "openmpt_amiga_resampler_mode" => opt(
            DECODER_LIB_OPEN_MPT,
            "openmpt.amiga_resampler_mode",
            int(0).to_string(),
            POLICY_LIVE,
            "Amiga resampler",
        ),
        "openmpt_amiga_resampler_apply_all_modules" => opt(
            DECODER_LIB_OPEN_MPT,
            "openmpt.amiga_resampler_apply_all_modules",
            bool_of(false).to_string(),
            POLICY_LIVE,
            "Apply Amiga resampler to all modules",
        ),
        "openmpt_volume_ramping_strength" => opt(
            DECODER_LIB_OPEN_MPT,
            "openmpt.volume_ramping_strength",
            int(-1).to_string(),
            POLICY_LIVE,
            "Volume ramping strength",
        ),
        "openmpt_ft2_xm_volume_ramping" => opt(
            DECODER_LIB_OPEN_MPT,
            "openmpt.ft2_xm_volume_ramping",
            bool_of(false).to_string(),
            POLICY_LIVE,
            "FT2 5ms XM ramping",
        ),
        "openmpt_master_gain_millibel" => opt(
            DECODER_LIB_OPEN_MPT,
            "openmpt.master_gain_millibel",
            int(0).to_string(),
            POLICY_LIVE,
            "Master gain",
        ),
        "openmpt_surround_enabled" => opt(
            DECODER_LIB_OPEN_MPT,
            "openmpt.surround_enabled",
            bool_of(false).to_string(),
            POLICY_LIVE,
            "Enable surround sound",
        ),
        other => {
            if let Some(chip_key) = other.strip_prefix("vgmplay_chip_core_") {
                if chip_key.is_empty() {
                    return CorePush::None;
                }
                let default = vgm_chip_default(chip_key);
                let raw = match value {
                    Value::Number(n) => n.as_i64().unwrap_or(default),
                    _ => default,
                };
                opt(
                    DECODER_VGM_PLAY,
                    &format!("vgmplay.chip_core_{chip_key}"),
                    raw.to_string(),
                    POLICY_RESTART,
                    &format!("{chip_key} emulator core"),
                )
            } else {
                CorePush::None
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rate_planning_clamps_or_passes_through() {
        assert_eq!(
            plan_core_push("core_rate_adplug", &json!(12345), None),
            CorePush::Rate {
                core: DECODER_AD_PLUG.to_string(),
                rate_hz: 12345
            }
        );
        assert_eq!(
            plan_core_push("core_rate_adplug", &json!(100), None),
            CorePush::Rate {
                core: DECODER_AD_PLUG.to_string(),
                rate_hz: 8000
            }
        );
        assert_eq!(
            plan_core_push("core_rate_ffmpeg", &json!(100), None),
            CorePush::Rate {
                core: DECODER_FFMPEG.to_string(),
                rate_hz: 100
            }
        );
        assert_eq!(
            plan_core_push("core_rate_xmp", &json!(0), None),
            CorePush::Rate {
                core: DECODER_LIBXMP.to_string(),
                rate_hz: 0
            }
        );
    }

    #[test]
    fn option_planning_formats_values_and_labels() {
        match plan_core_push("gme_tempo_percent", &json!(150), None) {
            CorePush::Option {
                core,
                option,
                value,
                policy,
                label,
            } => {
                assert_eq!(core, DECODER_GAME_MUSIC_EMU);
                assert_eq!(option, "gme.tempo");
                assert_eq!(value, "1.50");
                assert_eq!(policy, POLICY_LIVE);
                assert_eq!(label, "Tempo");
            }
            other => panic!("unexpected {other:?}"),
        }
        match plan_core_push("sidplayfp_backend", &json!(2), None) {
            CorePush::Option { value, .. } => assert_eq!(value, "resid"),
            other => panic!("unexpected {other:?}"),
        }
        match plan_core_push("hivelytracker_mix_gain_percent", &json!(-5), None) {
            CorePush::Option { value, .. } => assert_eq!(value, "-1"),
            other => panic!("unexpected {other:?}"),
        }
        match plan_core_push("vgmplay_vsync_rate", &json!(75), None) {
            CorePush::Option { value, .. } => assert_eq!(value, "0"),
            other => panic!("unexpected {other:?}"),
        }
        assert_eq!(plan_core_push("unknown_key", &json!(1), None), CorePush::None);
    }

    #[test]
    fn vgm_chip_keys_use_known_defaults() {
        match plan_core_push("vgmplay_chip_core_YM2608", &Value::Null, None) {
            CorePush::Option {
                option,
                value,
                label,
                policy,
                ..
            } => {
                assert_eq!(option, "vgmplay.chip_core_YM2608");
                assert_eq!(value, "1");
                assert_eq!(label, "YM2608 emulator core");
                assert_eq!(policy, POLICY_RESTART);
            }
            other => panic!("unexpected {other:?}"),
        }
    }
}

/// Storage type and default for a core preference key, so the platform layer
/// reads the stored value with the matching typed getter.
///
/// Returns `(type_tag, default_json)` where `type_tag` is `"b"` (boolean),
/// `"i"` (int) or `"s"` (string). Defaults mirror the getters in the Kotlin
/// preference applier, including the per-chip VGMPlay defaults.
pub fn core_pref_value_spec(key: &str) -> Option<(&'static str, Value)> {
    let bool_true = || ("b", json!(true));
    let bool_false = || ("b", json!(false));
    let int = |v: i64| ("i", json!(v));
    let spec = match key {
        "core_rate_ffmpeg" | "core_rate_openmpt" | "core_rate_vgmplay" | "core_rate_gme"
        | "core_rate_crsid" | "core_rate_sidplayfp" | "core_rate_lazyusf2"
        | "core_rate_adplug" | "core_rate_xmp" | "core_rate_ufmod" | "core_rate_ayfly"
        | "core_rate_hivelytracker" | "core_rate_klystrack"
        | "core_rate_dnfamitracker" | "core_rate_furnace" | "core_rate_uade"
        | "core_rate_sc68" | "core_rate_fluidsynth" => int(0),
        "ffmpeg_gapless_repeat_track" => bool_false(),
        "xmp_interpolation" => int(0),
        "xmp_stereo_separation_percent" => int(100),
        "xmp_amiga_stereo_separation_percent" => int(100),
        "xmp_amiga_model" => int(0),
        "ayfly_oversample" => int(0),
        "ayfly_chip_type" => int(0),
        "ayfly_mix_type" => int(0),
        "ayfly_int_freq" => int(0),
        "ayfly_stereo_separation_percent" => int(67),
        "fluidsynth_gain_percent" => int(100),
        "fluidsynth_polyphony" => int(64),
        "fluidsynth_reverb" => bool_true(),
        "fluidsynth_chorus" => bool_true(),
        "fluidsynth_soundfonts" => ("s", json!("")),
        "adplug_opl_engine" => int(0),
        "lazyusf2_use_hle_audio" => bool_true(),
        "vio2sf_interpolation_quality" => int(0),
        "sc68_asid" => int(0),
        "sc68_default_time_seconds" => int(0),
        "sc68_ym_engine" => int(0),
        "sc68_ym_volmodel" => int(0),
        "sc68_amiga_filter" => bool_false(),
        "sc68_amiga_blend" => int(0),
        "sc68_amiga_clock" => int(0),
        "uade_filter_enabled" => bool_true(),
        "uade_ntsc_mode" => bool_false(),
        "uade_panning_mode" => int(0),
        "hivelytracker_panning_mode" => int(0),
        "hivelytracker_mix_gain_percent" => int(100),
        "klystrack_player_quality" => int(0),
        "dnfamitracker_seek_exact" => bool_false(),
        "dnfamitracker_scope_dc_block" => bool_true(),
        "furnace_scope_dc_block" => bool_true(),
        "furnace_ym2612_core" => int(0),
        "furnace_sn_core" => int(0),
        "furnace_nes_core" => int(0),
        "furnace_c64_core" => int(0),
        "furnace_gb_quality" => int(0),
        "furnace_dsid_quality" => int(0),
        "furnace_ay_core" => int(0),
        "crsid_clock_mode" => int(0),
        "crsid_sid_model_mode" => int(0),
        "crsid_quality_mode" => int(0),
        "crsid_filter_6581_preset" => int(0),
        "sidplayfp_backend" => int(0),
        "sidplayfp_clock_mode" => int(0),
        "sidplayfp_sid_model_mode" => int(0),
        "sidplayfp_filter_6581_enabled" => bool_true(),
        "sidplayfp_filter_8580_enabled" => bool_true(),
        "sidplayfp_digiboost_8580" => bool_false(),
        "sidplayfp_filter_curve_6581" => int(50),
        "sidplayfp_filter_range_6581" => int(50),
        "sidplayfp_filter_curve_8580" => int(50),
        "sidplayfp_residfp_fast_sampling" => bool_false(),
        "sidplayfp_residfp_combined_waveforms_strength" => int(50),
        "gme_tempo_percent" => int(100),
        "gme_stereo_separation_percent" => int(100),
        "gme_echo_enabled" => bool_false(),
        "gme_accuracy_enabled" => bool_true(),
        "gme_eq_treble_decibel" => int(0),
        "gme_eq_bass_hz" => int(0),
        "gme_spc_use_builtin_fade" => bool_true(),
        "gme_spc_interpolation" => int(0),
        "gme_spc_use_native_sample_rate" => bool_false(),
        "unknown_track_duration_seconds" => int(0),
        "vgmplay_loop_count" => int(2),
        "vgmplay_allow_non_looping_loop" => bool_false(),
        "vgmplay_vsync_rate" => int(60),
        "vgmplay_resample_mode" => int(0),
        "vgmplay_chip_sample_mode" => int(0),
        "vgmplay_chip_sample_rate" => int(0),
        "openmpt_stereo_separation_percent" => int(100),
        "openmpt_stereo_separation_amiga_percent" => int(100),
        "openmpt_interpolation_filter_length" => int(8),
        "openmpt_amiga_resampler_mode" => int(0),
        "openmpt_amiga_resampler_apply_all_modules" => bool_false(),
        "openmpt_volume_ramping_strength" => int(-1),
        "openmpt_ft2_xm_volume_ramping" => bool_false(),
        "openmpt_master_gain_millibel" => int(0),
        "openmpt_surround_enabled" => bool_false(),
        other => {
            let chip_key = other.strip_prefix("vgmplay_chip_core_")?;
            if chip_key.is_empty() || chip_key.contains('_') && !chip_key.starts_with("NES_") {
                return None;
            }
            if !["SN76496", "YM2151", "YM2413", "YM2612", "YM2203", "YM2608", "YM2610",
                "YM3812", "YMF262", "AY8910", "NES_APU", "qsound", "saa1099", "c6280"]
                .contains(&chip_key)
            {
                return None;
            }
            int(vgm_chip_default(chip_key))
        }
    };
    Some(spec)
}

#[cfg(test)]
mod value_spec_tests {
    use super::*;

    #[test]
    fn value_spec_matches_known_and_chip_keys() {
        assert_eq!(core_pref_value_spec("fluidsynth_reverb"), Some(("b", json!(true))));
        assert_eq!(core_pref_value_spec("vgmplay_loop_count"), Some(("i", json!(2))));
        assert_eq!(
            core_pref_value_spec("vgmplay_chip_core_YM2608"),
            Some(("i", json!(1)))
        );
        assert_eq!(core_pref_value_spec("fluidsynth_soundfonts"), Some(("s", json!(""))));
        assert_eq!(core_pref_value_spec("not_a_core_pref"), None);
    }
}
