//! Pure export request/UI model helpers (codec defaults, sizing labels,
//! destination names, video export scheduling).

use serde_json::{json, Value};

fn str_arg<'a>(args: &'a Value, key: &str) -> &'a str {
    args.get(key).and_then(Value::as_str).unwrap_or("")
}

fn int_arg(args: &Value, key: &str) -> i64 {
    args.get(key).and_then(Value::as_i64).unwrap_or(0)
}

fn double_arg(args: &Value, key: &str) -> f64 {
    args.get(key).and_then(Value::as_f64).unwrap_or(0.0)
}

fn format_byte_count(bytes: i64) -> String {
    if bytes < 1024 {
        return format!("{bytes} B");
    }
    let units = ["KB", "MB", "GB", "TB"];
    let mut value = bytes as f64;
    let mut unit_index: i32 = -1;
    while value >= 1024.0 && unit_index < units.len() as i32 - 1 {
        value /= 1024.0;
        unit_index += 1;
    }
    let tenths = round_half_up(value * 10.0);
    format!("{}.{} {}", tenths / 10, tenths % 10, units[unit_index as usize])
}

fn round_half_up(value: f64) -> i64 {
    (value + 0.5).floor() as i64
}

fn implied_codec(container: &str) -> Option<&'static str> {
    match container {
        "M4a" | "Adts" => Some("Aac"),
        "Amr" | "ThreeGpp" => Some("AmrNb"),
        "WebM" | "Ogg" => Some("Opus"),
        "Mp3" => Some("Mp3"),
        "Flac" => Some("Flac"),
        "Wav" => Some("Pcm24"),
        _ => None,
    }
}

fn implied_container(codec: &str) -> Option<&'static str> {
    match codec {
        "Aac" => Some("M4a"),
        "AmrNb" => Some("Amr"),
        "Flac" => Some("Flac"),
        "Mp3" => Some("Mp3"),
        "Opus" => Some("Ogg"),
        "Pcm24" => Some("Wav"),
        _ => None,
    }
}

fn container_extension(container: &str) -> Option<&'static str> {
    match container {
        "M4a" => Some("m4a"),
        "Adts" => Some("aac"),
        "Amr" => Some("amr"),
        "WebM" => Some("webm"),
        "ThreeGpp" => Some("3gp"),
        "Mp3" => Some("mp3"),
        "Ogg" => Some("ogg"),
        "Flac" => Some("flac"),
        "Wav" => Some("wav"),
        _ => None,
    }
}

fn supported_containers(codec: &str, encoder: &str) -> Vec<&'static str> {
    if encoder == "MediaCodec" {
        return match codec {
            "Aac" => vec!["M4a", "ThreeGpp", "Adts"],
            "AmrNb" => vec!["Amr", "ThreeGpp", "M4a"],
            "Opus" => vec!["Ogg", "WebM", "M4a"],
            "Flac" => vec!["Flac", "M4a"],
            _ => Vec::new(),
        };
    }
    match codec {
        "Aac" => vec!["M4a", "Adts", "ThreeGpp"],
        "AmrNb" => vec!["Amr", "ThreeGpp", "M4a"],
        "Flac" => vec!["Flac", "Ogg", "M4a"],
        "Mp3" => vec!["Mp3", "M4a"],
        "Opus" => vec!["Ogg", "WebM", "M4a"],
        "Pcm24" => vec!["Wav"],
        _ => Vec::new(),
    }
}

fn audio_bitrates(codec: &str) -> Vec<i64> {
    match codec {
        "Aac" | "Opus" => vec![64_000, 96_000, 128_000, 192_000, 256_000, 320_000, 384_000, 510_000],
        "AmrNb" => vec![4_750, 5_150, 5_900, 6_700, 7_400, 7_950, 10_200, 12_200],
        "Mp3" => vec![64_000, 96_000, 128_000, 192_000, 256_000, 320_000],
        _ => Vec::new(),
    }
}

fn default_audio_bitrate(codec: &str) -> Option<i64> {
    match codec {
        "AmrNb" => Some(12_200),
        "Flac" | "Pcm24" => None,
        _ => Some(256_000),
    }
}

fn format_audio_bitrate(bitrate_bps: i64) -> String {
    let kbps = bitrate_bps as f64 / 1000.0;
    let value = format!("{:.2}", kbps);
    let value = value.trim_end_matches('0').trim_end_matches('.');
    format!("{value} kbps")
}

fn sanitize_file_stem(title: &str, fallback: &str) -> String {
    let mut out = String::new();
    for ch in title.trim().chars() {
        if matches!(ch, '\\' | '/' | ':' | '*' | '?' | '"' | '<' | '>' | '|') {
            out.push('_');
        } else {
            out.push(ch);
        }
    }
    if out.trim().is_empty() {
        fallback.to_string()
    } else {
        out
    }
}

fn audio_size_estimate(
    duration: f64,
    container: &str,
    codec: &str,
    sample_rate_hz: i32,
    bitrate_bps: Option<i64>,
) -> String {
    if container == "Flac" || codec == "Flac" {
        return "Lossless · size varies".to_string();
    }
    if duration <= 0.0 || !duration.is_finite() {
        return "Size depends on duration".to_string();
    }
    let bytes = if container == "Wav" || codec == "Pcm24" {
        duration * sample_rate_hz as f64 * 6.0
    } else {
        let Some(bitrate) = bitrate_bps else {
            return "Size depends on quality".to_string();
        };
        duration * bitrate as f64 / 8.0
    };
    let channels = if codec == "AmrNb" { "mono" } else { "stereo" };
    format!("≈ {} · {}", format_byte_count(round_half_up(bytes)), channels)
}

fn video_size_estimate(
    duration: f64,
    video_bitrate_bps: Option<i64>,
    audio_codec: &str,
    audio_bitrate_bps: Option<i64>,
) -> String {
    let Some(video_bitrate) = video_bitrate_bps else {
        return "Size depends on quality".to_string();
    };
    if duration <= 0.0 || !duration.is_finite() {
        return "Size depends on duration".to_string();
    }
    let audio_bps = if audio_codec == "Flac" {
        0
    } else {
        audio_bitrate_bps.unwrap_or(192_000)
    };
    let bytes = duration * (video_bitrate + audio_bps) as f64 / 8.0;
    let suffix = if audio_codec == "Flac" {
        " · lossless audio"
    } else {
        ""
    };
    format!("≈ {}{}", format_byte_count(round_half_up(bytes)), suffix)
}

fn parse_video_bitrate_bps(text: &str) -> Option<i64> {
    let trimmed = text.trim();
    let digits_end = trimmed
        .find(|ch: char| !(ch.is_ascii_digit() || ch == '.'))
        .unwrap_or(trimmed.len());
    let number = &trimmed[..digits_end];
    let suffix = &trimmed[digits_end..];
    if number.is_empty() || number.starts_with('.') || number.ends_with('.') {
        return None;
    }
    if number.matches('.').count() > 1 || !number.chars().any(|ch| ch.is_ascii_digit()) {
        return None;
    }
    let scale = match suffix.to_ascii_lowercase().as_str() {
        "" => 1.0,
        "k" => 1_000.0,
        "m" => 1_000_000.0,
        _ => return None,
    };
    let value: f64 = number.parse().ok()?;
    let bps = value * scale;
    if !bps.is_finite() || bps < 1.0 {
        return None;
    }
    Some(round_half_up(bps))
}

fn video_export_fade_frames(fade_duration_ms: i64, fps: i64) -> Result<i64, String> {
    if fade_duration_ms <= 0 {
        return Ok(0);
    }
    if fps <= 0 {
        return Err("Frame rate must be positive.".to_string());
    }
    Ok((fade_duration_ms * fps + 999) / 1_000)
}

fn video_export_schedule(args: &Value) -> Result<Value, String> {
    let fps = int_arg(args, "fps");
    if fps <= 0 {
        return Err("Frame rate must be positive.".to_string());
    }
    let track_seconds = double_arg(args, "trackSeconds");
    let track = if track_seconds.is_finite() && track_seconds > 0.0 {
        track_seconds
    } else {
        0.0
    };
    let loop_type = str_arg(args, "loopType");
    let loop_duration = args.get("loopDurationSeconds").and_then(Value::as_f64);
    let pass_seconds = if loop_type == "Duration" {
        loop_duration.unwrap_or(track)
    } else {
        track
    };
    let pass_frames = (pass_seconds * fps as f64).ceil() as i64;
    let repeat_count = int_arg(args, "repeatCount").max(1);
    let planned = if loop_type == "Duration" {
        pass_frames
    } else {
        pass_frames
            .checked_mul(repeat_count)
            .ok_or_else(|| "Video export is too long.".to_string())?
    };
    let duration_cap = args.get("durationCapSeconds").and_then(Value::as_f64);
    let capped = match duration_cap {
        Some(cap) => ((cap * fps as f64).ceil() as i64).min(planned),
        None => planned,
    };
    let fade_frames = video_export_fade_frames(int_arg(args, "endFadeDurationMs"), fps)?;
    let extension = if str_arg(args, "endFadePlacement") == "NextLoop" {
        fade_frames
    } else {
        0
    };
    let total_frames = capped
        .checked_add(extension)
        .ok_or_else(|| "Video export is too long.".to_string())?;
    Ok(json!({
        "passFrames": pass_frames,
        "totalFrames": total_frames,
        "fadeFrames": fade_frames,
        "continuousPlayback": false,
    }))
}

fn container_of_file_name(file_name: &str) -> Option<&'static str> {
    let extension = file_name
        .rsplit_once('.')
        .map(|(_, ext)| ext.to_ascii_lowercase())
        .unwrap_or_default();
    let container = match extension.as_str() {
        "mp4" => "Mp4",
        "webm" => "WebM",
        "mkv" => "Mkv",
        _ => return None,
    };
    Some(container)
}

fn audio_destination_with_extension(location: &str, container: &str) -> Option<String> {
    let extension = container_extension(container)?;
    let (directory, file_name) = match location.rfind('/') {
        Some(index) => (&location[..=index], &location[index + 1..]),
        None => ("", location),
    };
    let stem = file_name
        .rsplit_once('.')
        .filter(|(stem, _)| !stem.is_empty())
        .map(|(stem, _)| stem)
        .unwrap_or(file_name);
    let renamed = format!("{directory}{stem}.{extension}");
    if renamed != location {
        Some(renamed)
    } else {
        None
    }
}

fn rename_destination_file_name(file_name: &str) -> Option<String> {
    let trimmed = file_name.trim();
    if trimmed.is_empty() {
        return None;
    }
    let dot = trimmed.rfind('.');
    let (base, extension) = match dot {
        Some(index) if index > 0 => (&trimmed[..index], &trimmed[index + 1..]),
        _ => (trimmed, ""),
    };
    if base.is_empty() {
        return None;
    }
    let bumped = match base.rsplit_once(" (") {
        Some((prefix, rest)) if rest.ends_with(')') => {
            let digits = &rest[..rest.len() - 1];
            if digits.chars().all(|ch| ch.is_ascii_digit()) && !digits.is_empty() {
                let next = digits.parse::<u64>().ok()?.checked_add(1)?;
                format!("{prefix} ({next})")
            } else {
                format!("{base} (2)")
            }
        }
        _ => format!("{base} (2)"),
    };
    let extension = extension.trim();
    if extension.is_empty() {
        Some(bumped)
    } else {
        Some(format!("{bumped}.{extension}"))
    }
}

fn is_destination_name_valid(name: &str, current_name: &str) -> bool {
    let trimmed = name.trim();
    !trimmed.is_empty()
        && trimmed != current_name
        && !trimmed
            .chars()
            .any(|ch| matches!(ch, '\\' | '/' | ':' | '*' | '?' | '"' | '<' | '>' | '|'))
}

/// Dispatches one pure export-model helper call; returns the JSON result.
pub fn call(op: &str, args: &Value) -> Value {
    match op {
        "impliedCodec" => json!(implied_codec(str_arg(args, "container"))),
        "impliedContainer" => json!(implied_container(str_arg(args, "codec"))),
        "supportedContainers" => json!(supported_containers(
            str_arg(args, "codec"),
            str_arg(args, "encoder")
        )),
        "mediaCodecContainer" => json!(supported_containers(str_arg(args, "codec"), "MediaCodec").first()),
        "audioBitrates" => json!(audio_bitrates(str_arg(args, "codec"))),
        "defaultAudioBitrate" => {
            json!(default_audio_bitrate(str_arg(args, "codec")))
        }
        "formatAudioBitrate" => json!(format_audio_bitrate(int_arg(args, "bitrateBps"))),
        "audioSizeEstimate" => json!(audio_size_estimate(
            double_arg(args, "durationSeconds"),
            str_arg(args, "container"),
            str_arg(args, "codec"),
            int_arg(args, "sampleRateHz") as i32,
            args.get("bitrateBps").and_then(Value::as_i64),
        )),
        "audioSubtuneLabel" => {
            let index = int_arg(args, "subtuneIndex");
            let count = int_arg(args, "subtuneCount");
            if count <= 1 {
                if index > 0 {
                    json!(format!("Subtune {}", index + 1))
                } else {
                    Value::Null
                }
            } else {
                json!(format!("Subtune {} of {count}", index + 1))
            }
        }
        "suggestedAudioFileName" => json!(format!(
            "{}.{}",
            sanitize_file_stem(str_arg(args, "title"), "audio-export"),
            container_extension(str_arg(args, "container")).unwrap_or("")
        )),
        "audioDestinationWithExtension" => json!(audio_destination_with_extension(
            str_arg(args, "location"),
            str_arg(args, "container")
        )),
        "renamedDestinationFileName" => {
            json!(rename_destination_file_name(str_arg(args, "fileName")))
        }
        "isDestinationNameValid" => json!(is_destination_name_valid(
            str_arg(args, "name"),
            str_arg(args, "currentName")
        )),
        "videoContainerSupports" => {
            let container = str_arg(args, "container");
            let codec = str_arg(args, "codec");
            let supports = match container {
                "Mp4" => matches!(codec, "H264" | "Hevc" | "Av1"),
                "WebM" => matches!(codec, "Vp9" | "Vp8"),
                "Mkv" => matches!(codec, "H264" | "Hevc" | "Av1" | "Vp9" | "Vp8"),
                _ => false,
            };
            json!(supports)
        }
        "videoContainerAudioCodecs" => {
            let codecs: Vec<&str> = match str_arg(args, "container") {
                "Mp4" => vec!["Aac"],
                "WebM" => vec!["Opus"],
                "Mkv" => vec!["Aac", "Opus", "Flac"],
                _ => Vec::new(),
            };
            json!(codecs)
        }
        "videoTrackSeconds" => {
            let duration = double_arg(args, "durationSeconds");
            json!(if duration.is_finite() && duration > 0.0 {
                duration
            } else {
                0.0
            })
        }
        "videoSchedule" => match video_export_schedule(args) {
            Ok(schedule) => json!({"ok": true, "schedule": schedule}),
            Err(error) => json!({"ok": false, "error": error}),
        },
        "videoFrameCount" => {
            let fps = int_arg(args, "fps");
            if fps <= 0 {
                json!({"ok": false, "error": "Frame rate must be positive."})
            } else {
                json!({"ok": true, "frames": (double_arg(args, "durationSeconds") * fps as f64).ceil() as i64})
            }
        }
        "videoFadeFrames" => match video_export_fade_frames(int_arg(args, "fadeDurationMs"), int_arg(args, "fps")) {
            Ok(frames) => json!({"ok": true, "frames": frames}),
            Err(error) => json!({"ok": false, "error": error}),
        },
        "videoSizeEstimate" => json!(video_size_estimate(
            double_arg(args, "durationSeconds"),
            args.get("videoBitrateBps").and_then(Value::as_i64),
            str_arg(args, "audioCodec"),
            args.get("audioBitrateBps").and_then(Value::as_i64),
        )),
        "parseVideoBitrateBps" => json!(parse_video_bitrate_bps(str_arg(args, "text"))),
        "formatVideoBitrate" => {
            let bps = int_arg(args, "bps");
            let mbps = bps as f64 / 1_000_000.0;
            if mbps >= 1.0 {
                json!(format!("{:.0} Mbps", mbps))
            } else {
                json!(format!("{:.0} kbps", bps as f64 / 1000.0))
            }
        }
        "suggestedVideoFileName" => json!(format!(
            "{}.{}",
            sanitize_file_stem(str_arg(args, "title"), "video-export"),
            container_extension(str_arg(args, "container")).unwrap_or("mp4")
        )),
        "defaultVideoFileName" => {
            let base = sanitize_file_stem(str_arg(args, "title"), "video-export");
            let stamp = str_arg(args, "stamp");
            let visualizer = str_arg(args, "visualizer").trim();
            let stem = if visualizer.is_empty() {
                format!("{base}-{stamp}")
            } else {
                format!("{base}-{visualizer}-{stamp}")
            };
            json!(format!(
                "{stem}.{}",
                container_extension(str_arg(args, "container")).unwrap_or("mp4")
            ))
        }
        "videoContainerOf" => json!(container_of_file_name(str_arg(args, "fileName"))),
        "videoLoopPointProbeFrames" => {
            let sample_rate = int_arg(args, "sampleRateHz");
            let fps = int_arg(args, "fps");
            if sample_rate <= 0 || fps <= 0 {
                json!({"ok": false, "error": "Sample rate and frame rate must be positive."})
            } else {
                let probed = int_arg(args, "probedFrames");
                let wraps = int_arg(args, "wrapCount");
                let required = int_arg(args, "requiredWraps");
                let track = int_arg(args, "trackFrames");
                if wraps < required || probed < track {
                    json!({"ok": true, "probedFrames": Value::Null})
                } else {
                    json!({"ok": true, "probedFrames": (probed * fps + sample_rate - 1) / sample_rate})
                }
            }
        }
        "withProbedLoopPoint" => {
            let probed = int_arg(args, "probedFrames");
            let extension = if str_arg(args, "endFadePlacement") == "NextLoop" {
                int_arg(args, "fadeFrames")
            } else {
                0
            };
            let total = probed + extension;
            json!({
                "passFrames": total,
                "totalFrames": total,
                "fadeFrames": int_arg(args, "fadeFrames"),
                "continuousPlayback": true,
            })
        }
        "isVideoExportTriggerApplicable" => {
            json!(matches!(str_arg(args, "visualizer"), "ChannelScope" | "Oscilloscope"))
        }
        _ => Value::Null,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn codec_defaults_round_trip() {
        for codec in ["Aac", "AmrNb", "Flac", "Mp3", "Opus", "Pcm24"] {
            let container = implied_container(codec).unwrap();
            assert_eq!(implied_codec(container), Some(codec));
            assert!(supported_containers(codec, "SystemFfmpeg").contains(&container));
        }
    }

    #[test]
    fn audio_size_and_destination_labels() {
        assert_eq!(
            call(
                "audioSizeEstimate",
                &json!({"durationSeconds": 100.0, "container": "M4a", "codec": "Aac",
                        "sampleRateHz": 48000, "bitrateBps": 128000})
            ),
            json!("≈ 1.5 MB · stereo")
        );
        assert_eq!(
            call(
                "audioDestinationWithExtension",
                &json!({"location": "/music/Rez #7.wav", "container": "M4a"})
            ),
            json!("/music/Rez #7.m4a")
        );
        assert_eq!(
            call("renamedDestinationFileName", &json!({"fileName": "Song (2).mp4"})),
            json!("Song (3).mp4")
        );
        assert_eq!(
            call("audioSubtuneLabel", &json!({"subtuneIndex": 1, "subtuneCount": 4})),
            json!("Subtune 2 of 4")
        );
    }

    #[test]
    fn video_schedule_follows_timing() {
        let repeat = call(
            "videoSchedule",
            &json!({"trackSeconds": 42.0, "fps": 30, "loopType": "Repeat",
                    "repeatCount": 2, "endFadeDurationMs": 3000,
                    "endFadePlacement": "NextLoop"}),
        );
        assert_eq!(repeat["schedule"]["passFrames"], json!(1260));
        assert_eq!(repeat["schedule"]["fadeFrames"], json!(90));
        assert_eq!(repeat["schedule"]["totalFrames"], json!(2610));
        assert_eq!(
            call("parseVideoBitrateBps", &json!({"text": "1.5M"})),
            json!(1_500_000)
        );
        assert_eq!(
            call("formatVideoBitrate", &json!({"bps": 192000})),
            json!("192 kbps")
        );
        assert_eq!(
            call("videoContainerOf", &json!({"fileName": "Example.MKV"})),
            json!("Mkv")
        );
    }
}
