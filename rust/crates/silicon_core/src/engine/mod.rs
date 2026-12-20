pub mod io;

use libloading::Library;
use std::ffi::{c_char, c_void};
use std::path::{Path, PathBuf};

pub const ABI_VERSION: u32 = 1;

macro_rules! buffer {
    ($name:ident, $element:ty) => {
        #[repr(C)]
        pub struct $name {
            pub data: *mut $element,
            pub length: usize,
        }
    };
}

buffer!(SpString, c_char);
buffer!(SpStringArray, SpString);
buffer!(SpFloatArray, f32);
buffer!(SpIntArray, i32);
buffer!(SpByteArray, u8);

#[repr(C)]
pub struct SpTrackMetadata {
    pub title: SpString,
    pub artist: SpString,
    pub album: SpString,
    pub duration_seconds: f64,
    pub valid: u8,
}

macro_rules! engine_api {
    ($($name:ident($($arg:ty),*) -> $result:ty;)*) => {
        pub struct EngineApi {
            $(pub $name: unsafe extern "C" fn($($arg),*) -> $result,)*
            pub set_io_provider: unsafe extern "C" fn(*const io::IoProvider),
        }

        impl EngineApi {
            /// The path must identify a trusted native engine with the matching C ABI.
            pub unsafe fn load(path: &Path) -> Result<Self, String> {
                let library = unsafe { Library::new(path) }.map_err(|error| error.to_string())?;
                let version = unsafe {
                    library.get::<unsafe extern "C" fn() -> u32>(b"siliconplayer_engine_abi_version\0")
                }.map_err(|error| error.to_string())?;
                let version = unsafe { version() };
                if version != ABI_VERSION {
                    return Err(format!("Engine ABI {version}, expected {ABI_VERSION}"));
                }
                let api = Self {
                    $($name: *unsafe {
                        library.get(concat!("siliconplayer_engine_", stringify!($name), "\0").as_bytes())
                    }.map_err(|error| error.to_string())?,)*
                    set_io_provider: *unsafe {
                        library.get(b"siliconplayer_set_io_provider\0")
                    }.map_err(|error| error.to_string())?,
                };
                // The engine singleton and decoder threads have process lifetime.
                std::mem::forget(library);
                unsafe { (api.initialize)() };
                Ok(api)
            }
        }
    };
}

engine_api! {
    free(*mut c_void) -> ();
    free_strings(SpStringArray) -> ();
    free_track_metadata(SpTrackMetadata) -> ();
    abi_version() -> u32;
    initialize() -> ();
    is_audio_backend_supported(i32) -> u8;
    start() -> ();
    stop_async() -> ();
    stop() -> ();
    is_playing() -> u8;
    load_audio(*const c_char) -> ();
    get_supported_extensions() -> SpStringArray;
    get_duration() -> f64;
    get_position() -> f64;
    consume_natural_end_event() -> u8;
    consume_transport_error_event() -> u8;
    consume_decoder_fallback_event() -> SpStringArray;
    consume_decoder_notice_event() -> SpStringArray;
    seek_to(f64) -> ();
    is_seek_in_progress() -> u8;
    set_looping(u8) -> ();
    set_repeat_mode(i32) -> ();
    set_core_output_sample_rate(*const c_char, i32) -> ();
    set_core_option(*const c_char, *const c_char, *const c_char) -> ();
    get_core_capabilities(*const c_char) -> i32;
    get_core_repeat_mode_capabilities(*const c_char) -> i32;
    get_core_timeline_mode(*const c_char) -> i32;
    get_core_option_apply_policy(*const c_char, *const c_char) -> i32;
    get_core_fixed_sample_rate_hz(*const c_char) -> i32;
    set_audio_pipeline_config(i32, i32, i32, i32, u8) -> ();
    set_end_fade_apply_to_all_tracks(u8) -> ();
    set_end_fade_duration_ms(i32) -> ();
    set_end_fade_curve(i32) -> ();
    get_track_title() -> SpString;
    get_track_artist() -> SpString;
    get_track_composer() -> SpString;
    get_track_genre() -> SpString;
    get_track_album() -> SpString;
    get_track_year() -> SpString;
    get_track_date() -> SpString;
    get_track_copyright() -> SpString;
    get_track_comment() -> SpString;
    get_track_sample_rate() -> i32;
    has_native_sample_rate() -> u8;
    get_track_channel_count() -> i32;
    get_track_bit_depth() -> i32;
    get_track_bit_depth_label() -> SpString;
    get_repeat_mode_capabilities() -> i32;
    get_playback_capabilities() -> i32;
    get_timeline_mode() -> i32;
    get_current_decoder_name() -> SpString;
    get_decoder_render_sample_rate_hz() -> i32;
    get_output_stream_sample_rate_hz() -> i32;
    get_current_format_label() -> SpString;
    get_open_mpt_module_type_long() -> SpString;
    get_open_mpt_tracker() -> SpString;
    get_open_mpt_song_message() -> SpString;
    get_open_mpt_order_count() -> i32;
    get_open_mpt_pattern_count() -> i32;
    get_open_mpt_instrument_count() -> i32;
    get_open_mpt_sample_count() -> i32;
    get_open_mpt_instrument_names() -> SpString;
    get_open_mpt_sample_names() -> SpString;
    get_xmp_instrument_names() -> SpString;
    get_xmp_sample_names() -> SpString;
    get_xmp_format_name() -> SpString;
    get_xmp_song_message() -> SpString;
    get_xmp_module_md5() -> SpString;
    get_xmp_mixer_name() -> SpString;
    get_ufmod_info(*const c_char) -> i32;
    get_xmp_channel_count() -> i32;
    get_xmp_order_count() -> i32;
    get_xmp_pattern_count() -> i32;
    get_xmp_track_count() -> i32;
    get_xmp_instrument_count() -> i32;
    get_xmp_sample_count() -> i32;
    get_xmp_initial_speed() -> i32;
    get_xmp_initial_bpm() -> i32;
    get_xmp_restart_position() -> i32;
    get_xmp_current_order() -> i32;
    get_xmp_current_pattern() -> i32;
    get_xmp_current_row() -> i32;
    get_xmp_current_tick() -> i32;
    get_xmp_current_speed() -> i32;
    get_xmp_current_bpm() -> i32;
    get_xmp_loop_count() -> i32;
    get_ayfly_format_name() -> SpString;
    get_ayfly_chip_name() -> SpString;
    get_ayfly_player_name() -> SpString;
    get_ayfly_mixer_name() -> SpString;
    get_ayfly_channel_count() -> i32;
    get_ayfly_loop_point_ms() -> i32;
    get_ayfly_subsong_count() -> i32;
    get_ayfly_current_subsong() -> i32;
    get_ayfly_interrupt_hz() -> i32;
    get_open_mpt_channel_vu_levels() -> SpFloatArray;
    get_channel_scope_samples(i32) -> SpFloatArray;
    get_channel_scope_cadence() -> SpIntArray;
    set_output_shadow_muted(u8) -> ();
    push_external_visualization_samples(*const f32, usize, i32, f32) -> ();
    get_channel_scope_text_state(i32) -> SpIntArray;
    get_channel_scope_data_serial() -> i64;
    compute_channel_scope_triggers(*const f32, usize, i32, i32, i32, i32, i32, i32) -> SpIntArray;
    reset_channel_scope_triggers() -> ();
    get_vgm_game_name() -> SpString;
    get_vgm_system_name() -> SpString;
    get_vgm_release_date() -> SpString;
    get_vgm_encoded_by() -> SpString;
    get_vgm_notes() -> SpString;
    get_vgm_file_version() -> SpString;
    get_vgm_device_count() -> i32;
    get_audio_session_id() -> i32;
    get_vgm_used_chip_list() -> SpString;
    get_vgm_has_loop_point() -> u8;
    get_ffmpeg_codec_name() -> SpString;
    get_ffmpeg_container_name() -> SpString;
    get_ffmpeg_sample_format_name() -> SpString;
    get_ffmpeg_channel_layout_name() -> SpString;
    get_ffmpeg_encoder_name() -> SpString;
    get_gme_system_name() -> SpString;
    get_gme_game_name() -> SpString;
    get_gme_copyright() -> SpString;
    get_gme_comment() -> SpString;
    get_gme_dumper() -> SpString;
    get_gme_track_count() -> i32;
    get_gme_voice_count() -> i32;
    get_gme_has_loop_point() -> u8;
    get_gme_loop_start_ms() -> i32;
    get_gme_loop_length_ms() -> i32;
    get_lazy_usf2_game_name() -> SpString;
    get_lazy_usf2_copyright() -> SpString;
    get_lazy_usf2_year() -> SpString;
    get_lazy_usf2_usf_by() -> SpString;
    get_lazy_usf2_length_tag() -> SpString;
    get_lazy_usf2_fade_tag() -> SpString;
    get_lazy_usf2_enable_compare() -> u8;
    get_lazy_usf2_enable_fifo_full() -> u8;
    get_vio2sf_game_name() -> SpString;
    get_vio2sf_copyright() -> SpString;
    get_vio2sf_year() -> SpString;
    get_vio2sf_comment() -> SpString;
    get_vio2sf_length_tag() -> SpString;
    get_vio2sf_fade_tag() -> SpString;
    get_libupse_game_name() -> SpString;
    get_libupse_copyright() -> SpString;
    get_libupse_year() -> SpString;
    get_libupse_comment() -> SpString;
    get_libupse_length_tag() -> SpString;
    get_libupse_fade_tag() -> SpString;
    get_viogsf_game_name() -> SpString;
    get_viogsf_copyright() -> SpString;
    get_viogsf_year() -> SpString;
    get_viogsf_comment() -> SpString;
    get_viogsf_length_tag() -> SpString;
    get_viogsf_fade_tag() -> SpString;
    get_nezplugpp_copyright() -> SpString;
    get_nezplugpp_detail() -> SpString;
    get_nezplugpp_format() -> SpString;
    get_nezplugpp_song_voices() -> SpString;
    get_nezplugpp_subtune_info() -> SpString;
    get_fluidsynth_format() -> SpString;
    get_fluidsynth_soundfont() -> SpString;
    get_fluidsynth_division() -> SpString;
    get_fluidsynth_channels_used() -> SpString;
    get_fluidsynth_loop_info() -> SpString;
    get_fluidsynth_tracks() -> i32;
    get_sid_format_name() -> SpString;
    get_sid_clock_name() -> SpString;
    get_sid_speed_name() -> SpString;
    get_sid_compatibility_name() -> SpString;
    get_sid_backend_name() -> SpString;
    get_sid_chip_count() -> i32;
    get_sid_model_summary() -> SpString;
    get_sid_current_model_summary() -> SpString;
    get_sid_base_address_summary() -> SpString;
    get_sid_comment_summary() -> SpString;
    get_sc68_format_name() -> SpString;
    get_sc68_hardware_name() -> SpString;
    get_sc68_platform_name() -> SpString;
    get_sc68_replay_name() -> SpString;
    get_sc68_replay_rate_hz() -> i32;
    get_sc68_track_count() -> i32;
    get_sc68_album_name() -> SpString;
    get_sc68_year() -> SpString;
    get_sc68_ripper() -> SpString;
    get_sc68_converter() -> SpString;
    get_sc68_timer() -> SpString;
    get_sc68_can_asid() -> u8;
    get_sc68_uses_ym() -> u8;
    get_sc68_uses_ste() -> u8;
    get_sc68_uses_amiga() -> u8;
    get_adplug_description() -> SpString;
    get_adplug_pattern_count() -> i32;
    get_adplug_current_pattern() -> i32;
    get_adplug_order_count() -> i32;
    get_adplug_current_order() -> i32;
    get_adplug_current_row() -> i32;
    get_adplug_current_speed() -> i32;
    get_adplug_instrument_count() -> i32;
    get_adplug_instrument_names() -> SpString;
    get_hively_format_name() -> SpString;
    get_hively_format_version() -> i32;
    get_hively_position_count() -> i32;
    get_hively_restart_position() -> i32;
    get_hively_track_length_rows() -> i32;
    get_hively_track_count() -> i32;
    get_hively_instrument_count() -> i32;
    get_hively_speed_multiplier() -> i32;
    get_hively_current_position() -> i32;
    get_hively_current_row() -> i32;
    get_hively_current_tempo() -> i32;
    get_hively_mix_gain_percent() -> i32;
    get_hively_instrument_names() -> SpString;
    get_klystrack_format_name() -> SpString;
    get_klystrack_track_count() -> i32;
    get_klystrack_instrument_count() -> i32;
    get_klystrack_song_length_rows() -> i32;
    get_klystrack_current_row() -> i32;
    get_klystrack_instrument_names() -> SpString;
    get_dnfamitracker_instrument_names() -> SpString;
    get_dnfamitracker_sample_names() -> SpString;
    get_dnfamitracker_format_name() -> SpString;
    get_dnfamitracker_system_name() -> SpString;
    get_dnfamitracker_expansion_chips() -> SpString;
    get_dnfamitracker_current_song_title() -> SpString;
    get_dnfamitracker_song_channel_count() -> i32;
    get_dnfamitracker_song_count() -> i32;
    get_dnfamitracker_frame_count() -> i32;
    get_dnfamitracker_rows_per_pattern() -> i32;
    get_dnfamitracker_song_speed() -> i32;
    get_dnfamitracker_song_tempo() -> i32;
    get_dnfamitracker_current_frame() -> i32;
    get_dnfamitracker_current_row() -> i32;
    get_furnace_instrument_names() -> SpString;
    get_furnace_sample_names() -> SpString;
    get_furnace_format_name() -> SpString;
    get_furnace_song_version() -> i32;
    get_furnace_system_name() -> SpString;
    get_furnace_system_names() -> SpString;
    get_furnace_system_count() -> i32;
    get_furnace_song_channel_count() -> i32;
    get_furnace_instrument_count() -> i32;
    get_furnace_wavetable_count() -> i32;
    get_furnace_sample_count() -> i32;
    get_furnace_order_count() -> i32;
    get_furnace_rows_per_pattern() -> i32;
    get_furnace_current_order() -> i32;
    get_furnace_current_row() -> i32;
    get_furnace_current_tick() -> i32;
    get_furnace_current_speed() -> i32;
    get_furnace_groove_length() -> i32;
    get_furnace_current_hz() -> f32;
    get_uade_format_name() -> SpString;
    get_uade_module_name() -> SpString;
    get_uade_player_name() -> SpString;
    get_uade_module_file_name() -> SpString;
    get_uade_player_file_name() -> SpString;
    get_uade_module_md5() -> SpString;
    get_uade_detection_extension() -> SpString;
    get_uade_detected_format_name() -> SpString;
    get_uade_detected_format_version() -> SpString;
    get_uade_detection_by_content() -> u8;
    get_uade_detection_is_custom() -> u8;
    get_uade_subsong_min() -> i32;
    get_uade_subsong_max() -> i32;
    get_uade_subsong_default() -> i32;
    get_uade_current_subsong() -> i32;
    get_uade_module_bytes() -> i64;
    get_uade_song_bytes() -> i64;
    get_uade_subsong_bytes() -> i64;
    teardown_output_stream() -> ();
    start_with_pause_resume_fade() -> ();
    stop_with_pause_resume_fade() -> ();
    reconfigure_stream(u8) -> ();
    release_current_decoder() -> ();
    load_audio_with_decoder(*const c_char, *const c_char) -> ();
    get_decoder_claimants_for_file(*const c_char) -> SpStringArray;
    get_decoder_extension_supporters_for_file(*const c_char) -> SpStringArray;
    set_fast_track_switch_startup_hint(u8) -> ();
    get_subtune_count() -> i32;
    get_current_subtune_index() -> i32;
    select_subtune(i32) -> u8;
    get_subtune_title(i32) -> SpString;
    get_subtune_artist(i32) -> SpString;
    get_subtune_duration_seconds(i32) -> f64;
    get_track_bitrate() -> i64;
    is_track_vbr() -> u8;
    get_audio_backend_label() -> SpString;
    get_stream_burst_frames() -> i32;
    set_bit_perfect_mode(u8) -> ();
    set_uac_settle_pilot_tone(u8) -> ();
    is_bit_perfect_active() -> u8;
    get_visualization_waveform_scope(i32, i32, i32) -> SpFloatArray;
    get_visualization_bars() -> SpFloatArray;
    get_visualization_vu_levels() -> SpFloatArray;
    get_visualization_channel_count() -> i32;
    render_offline_audio_frames(*mut f32, usize, i32, i32) -> i32;
    set_offline_loop_point_repeat_passes(i32) -> ();
    get_offline_loop_point_wrap_count() -> i32;
    set_offline_render_mode(u8) -> ();
    attach_audio_engine_to_visualizer(*mut c_void) -> ();
    set_channel_scope_visualizer_active(u8) -> ();
    set_background_playback_mode(u8) -> ();
    set_master_gain(f32) -> ();
    set_plugin_gain(f32) -> ();
    set_song_gain(f32) -> ();
    set_effect_chain(*const c_char) -> ();
    get_effect_chain() -> SpString;
    set_spatializer_config(*const c_char) -> ();
    get_spatializer_config() -> SpString;
    get_effect_descriptors_json() -> SpString;
    set_force_mono(u8) -> ();
    set_output_limiter_enabled(u8) -> ();
    set_lookahead_clipper_mode(i32) -> ();
    set_multi_channel_output_mode(i32) -> ();
    set_dsp_bass_enabled(u8) -> ();
    set_dsp_bass_depth(i32) -> ();
    set_dsp_bass_range(i32) -> ();
    set_dsp_surround_enabled(u8) -> ();
    set_dsp_surround_depth(i32) -> ();
    set_dsp_surround_delay_ms(i32) -> ();
    set_dsp_reverb_enabled(u8) -> ();
    set_dsp_reverb_depth(i32) -> ();
    set_dsp_reverb_preset(i32) -> ();
    set_dsp_bit_crush_enabled(u8) -> ();
    set_dsp_bit_crush_bits(i32) -> ();
    get_master_gain() -> f32;
    get_plugin_gain() -> f32;
    get_song_gain() -> f32;
    get_force_mono() -> u8;
    get_dsp_bass_enabled() -> u8;
    get_dsp_bass_depth() -> i32;
    get_dsp_bass_range() -> i32;
    get_dsp_surround_enabled() -> u8;
    get_dsp_surround_depth() -> i32;
    get_dsp_surround_delay_ms() -> i32;
    get_dsp_reverb_enabled() -> u8;
    get_dsp_reverb_depth() -> i32;
    get_dsp_reverb_preset() -> i32;
    get_dsp_bit_crush_enabled() -> u8;
    get_dsp_bit_crush_bits() -> i32;
    set_master_channel_mute(i32, u8) -> ();
    set_master_channel_solo(i32, u8) -> ();
    get_master_channel_mute(i32) -> u8;
    get_master_channel_solo(i32) -> u8;
    get_decoder_toggle_channel_names() -> SpStringArray;
    get_decoder_toggle_channel_availability() -> SpByteArray;
    set_decoder_toggle_channel_muted(i32, u8) -> ();
    get_decoder_toggle_channel_muted(i32) -> u8;
    clear_decoder_toggle_channel_mutes() -> ();
    get_registered_decoder_names() -> SpStringArray;
    set_decoder_enabled(*const c_char, u8) -> ();
    is_decoder_enabled(*const c_char) -> u8;
    set_decoder_priority(*const c_char, i32) -> ();
    get_decoder_priority(*const c_char) -> i32;
    get_decoder_default_priority(*const c_char) -> i32;
    get_decoder_supported_extensions(*const c_char) -> SpStringArray;
    get_decoder_enabled_extensions(*const c_char) -> SpStringArray;
    set_decoder_enabled_extensions(*const c_char, *const *const c_char, usize) -> ();
    decoder_supports_feature(*const c_char, *const c_char) -> u8;
    get_channel_scope_text_capabilities(*const c_char) -> i32;
    has_decoder_extension_override(*const c_char) -> u8;
    probe_track_metadata(*const c_char, i32) -> SpTrackMetadata;
    probe_track_artwork(*const c_char) -> SpByteArray;
    set_uade_runtime_paths(*const c_char, *const c_char) -> ();
}

impl EngineApi {
    /// Install the Rust IO provider before issuing transport commands.
    pub fn configure_io(&self, cache: PathBuf, config: PathBuf) {
        crate::smb::avio::configure(cache, config);
        unsafe { (self.set_io_provider)(&io::IoProvider::core()) };
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::ffi::CString;

    #[test]
    fn headless_engine_smoke() {
        let Ok(path) = std::env::var("SILICONPLAYER_ENGINE_TEST_LIBRARY") else {
            return;
        };
        let api = unsafe { EngineApi::load(Path::new(&path)) }.unwrap();
        unsafe {
            assert_eq!((api.abi_version)(), ABI_VERSION);
            let extensions = (api.get_supported_extensions)();
            assert!(!extensions.data.is_null());
            assert!(extensions.length > 0);
            (api.free_strings)(extensions);
        }

        let path =
            std::env::temp_dir().join(format!("silicon-headless-{}.wav", std::process::id()));
        let mut wav = Vec::new();
        wav.extend_from_slice(b"RIFF");
        wav.extend_from_slice(&88236u32.to_le_bytes());
        wav.extend_from_slice(b"WAVEfmt ");
        wav.extend_from_slice(&16u32.to_le_bytes());
        wav.extend_from_slice(&1u16.to_le_bytes());
        wav.extend_from_slice(&1u16.to_le_bytes());
        wav.extend_from_slice(&44100u32.to_le_bytes());
        wav.extend_from_slice(&88200u32.to_le_bytes());
        wav.extend_from_slice(&2u16.to_le_bytes());
        wav.extend_from_slice(&16u16.to_le_bytes());
        wav.extend_from_slice(b"data");
        wav.extend_from_slice(&88200u32.to_le_bytes());
        for sample in 0..44100 {
            let value = ((sample as f32 * 0.1).sin() * 12000.0) as i16;
            wav.extend_from_slice(&value.to_le_bytes());
        }
        std::fs::write(&path, wav).unwrap();
        let native_path = CString::new(path.to_str().unwrap()).unwrap();
        unsafe {
            (api.set_offline_render_mode)(1);
            (api.load_audio)(native_path.as_ptr());
            assert!((api.get_duration)() > 0.9);
            let mut output = [0.0f32; 2048];
            assert!(
                (api.render_offline_audio_frames)(output.as_mut_ptr(), output.len(), 1024, 44100)
                    > 0
            );
            assert!(output.iter().any(|sample| sample.abs() > 0.001));
            (api.stop)();
            (api.release_current_decoder)();
            (api.set_offline_render_mode)(0);
        }
        std::fs::remove_file(path).unwrap();
    }
}
