//! Export argument builders, fade math, timing and progress formatting.

pub mod fade;
pub mod ffmpeg;
pub mod models;
pub mod progress;

pub use fade::{
    apply_audio_export_fade, audio_export_fade_frames, end_fade_gain, video_export_fade_gain,
    EndFadeCurve,
};
pub use ffmpeg::{
    available_video_audio_codecs, available_video_codecs, build_ffmpeg_video_arguments,
    easy_ffmpeg_output_arguments, ffmpeg_metadata_arguments, parse_ffmpeg_argument_list,
    parse_ffmpeg_encoder_names, resolve_video_audio_encoder, resolve_video_encoder,
    video_encoder_preset_arguments, AudioExportMetadata, BuildVideoArguments,
};
pub use progress::{
    audio_export_estimated_remaining_seconds, format_audio_export_byte_rate,
    parse_audio_export_time,
};
