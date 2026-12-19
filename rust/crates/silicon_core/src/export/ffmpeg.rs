#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct AudioExportMetadata {
    pub title: Option<String>,
    pub artist: Option<String>,
    pub album: Option<String>,
    pub composer: Option<String>,
    pub genre: Option<String>,
    pub date: Option<String>,
    pub copyright: Option<String>,
    pub comment: Option<String>,
}

impl AudioExportMetadata {
    pub fn add_argument(&self, name: &str, value: Option<&str>, out: &mut Vec<String>) {
        if let Some(value) = value {
            if !value.trim().is_empty() {
                out.push("-metadata".to_string());
                out.push(format!("{name}={value}"));
            }
        }
    }
}

pub fn ffmpeg_metadata_arguments(metadata: &AudioExportMetadata) -> Vec<String> {
    let mut out = Vec::new();
    metadata.add_argument("title", metadata.title.as_deref(), &mut out);
    metadata.add_argument("artist", metadata.artist.as_deref(), &mut out);
    metadata.add_argument("album", metadata.album.as_deref(), &mut out);
    metadata.add_argument("composer", metadata.composer.as_deref(), &mut out);
    metadata.add_argument("genre", metadata.genre.as_deref(), &mut out);
    metadata.add_argument("date", metadata.date.as_deref(), &mut out);
    metadata.add_argument("copyright", metadata.copyright.as_deref(), &mut out);
    metadata.add_argument("comment", metadata.comment.as_deref(), &mut out);
    out
}

pub fn parse_ffmpeg_argument_list(raw: &str) -> Result<Vec<String>, String> {
    let mut arguments = Vec::new();
    let mut current = String::new();
    let mut quote: Option<char> = None;
    let mut escaped = false;
    let mut started = false;
    for ch in raw.chars() {
        if escaped {
            current.push(ch);
            escaped = false;
            continue;
        }
        if ch == '\\' && quote != Some('\'') {
            escaped = true;
            continue;
        }
        if let Some(active) = quote {
            if ch == active {
                quote = None;
            } else {
                current.push(ch);
            }
            continue;
        }
        if ch == '\'' || ch == '"' {
            quote = Some(ch);
            started = true;
            continue;
        }
        if ch.is_whitespace() {
            if started || !current.is_empty() {
                arguments.push(std::mem::take(&mut current));
                started = false;
            }
            continue;
        }
        current.push(ch);
    }
    if escaped || quote.is_some() {
        return Err("--ffmpegArgs contains an unterminated quote or escape.".to_string());
    }
    if started || !current.is_empty() {
        arguments.push(current);
    }
    Ok(arguments)
}

pub fn easy_ffmpeg_output_arguments(codec: &str, bitrate_bps: Option<i32>) -> Vec<String> {
    let encoder = match codec {
        "Aac" => "aac",
        "AmrNb" => "amr_nb",
        "Flac" => "flac",
        "Mp3" => "libmp3lame",
        "Opus" => "libopus",
        "Pcm24" => "pcm_s24le",
        _ => return Vec::new(),
    };
    let mut out = vec!["-c:a".to_string(), encoder.to_string()];
    if codec == "AmrNb" {
        out.push("-ac".to_string());
        out.push("1".to_string());
        out.push("-ar".to_string());
        out.push("8000".to_string());
    }
    if let Some(bitrate) = bitrate_bps {
        if codec != "Flac" && codec != "Pcm24" {
            out.push("-b:a".to_string());
            out.push(bitrate.to_string());
        }
    }
    out
}

fn encoder_name_line(line: &str) -> Option<&str> {
    let mut chars = line.char_indices();
    let (_, first) = chars.next()?;
    if first != ' ' {
        return None;
    }
    let (_, kind) = chars.next()?;
    if kind != 'V' && kind != 'A' {
        return None;
    }
    let mut index = 2;
    for _ in 0..5 {
        let (_, ch) = chars.next()?;
        if !(ch.is_ascii_uppercase() || ch == '.' || ch == '_' || ch == '-') {
            return None;
        }
        index += 1;
    }
    let rest = &line[index..];
    if !rest.starts_with(' ') {
        return None;
    }
    let trimmed = rest.trim_start_matches(' ');
    if trimmed.is_empty() || trimmed.starts_with(' ') {
        return None;
    }
    let name = trimmed.split(' ').next()?;
    if name.is_empty() || name == "=" || name.starts_with('-') {
        return None;
    }
    Some(name)
}

pub fn parse_ffmpeg_encoder_names(output: &str) -> Vec<String> {
    let mut names = Vec::new();
    for line in output.lines() {
        if let Some(name) = encoder_name_line(line) {
            if !names.iter().any(|existing| existing == name) {
                names.push(name.to_string());
            }
        }
    }
    names
}

fn video_codec_candidates(codec: &str) -> Option<(&'static str, &'static [&'static str])> {
    match codec {
        "H264" => Some(("H.264", &["libx264"])),
        "Hevc" => Some(("HEVC · H.265", &["libx265"])),
        "Av1" => Some(("AV1", &["libsvtav1", "libaom-av1"])),
        "Vp9" => Some(("VP9", &["libvpx-vp9"])),
        "Vp8" => Some(("VP8", &["libvpx"])),
        _ => None,
    }
}

fn video_audio_codec_candidates(codec: &str) -> Option<(&'static str, &'static [&'static str])> {
    match codec {
        "Aac" => Some(("AAC", &["aac"])),
        "Opus" => Some(("Opus", &["libopus", "opus"])),
        "Flac" => Some(("FLAC", &["flac"])),
        _ => None,
    }
}

const VIDEO_CODEC_ORDER: [&str; 5] = ["H264", "Hevc", "Av1", "Vp9", "Vp8"];
const VIDEO_AUDIO_CODEC_ORDER: [&str; 3] = ["Aac", "Opus", "Flac"];

pub fn available_video_codecs(encoders: &[String]) -> Vec<String> {
    VIDEO_CODEC_ORDER
        .iter()
        .filter(|codec| {
            video_codec_candidates(codec)
                .map(|(_, candidates)| candidates.iter().any(|c| encoders.iter().any(|e| e == c)))
                .unwrap_or(false)
        })
        .map(|codec| codec.to_string())
        .collect()
}

pub fn available_video_audio_codecs(encoders: &[String]) -> Vec<String> {
    VIDEO_AUDIO_CODEC_ORDER
        .iter()
        .filter(|codec| {
            video_audio_codec_candidates(codec)
                .map(|(_, candidates)| candidates.iter().any(|c| encoders.iter().any(|e| e == c)))
                .unwrap_or(false)
        })
        .map(|codec| codec.to_string())
        .collect()
}

pub fn resolve_video_encoder(codec: &str, encoders: &[String]) -> Result<String, String> {
    let Some((label, candidates)) = video_codec_candidates(codec) else {
        return Err(format!("FFmpeg has no {codec} encoder."));
    };
    candidates
        .iter()
        .find(|candidate| encoders.iter().any(|encoder| encoder == *candidate))
        .map(|encoder| encoder.to_string())
        .ok_or_else(|| {
            format!(
                "FFmpeg has no {label} encoder (need {}).",
                candidates.join(" or ")
            )
        })
}

pub fn resolve_video_audio_encoder(codec: &str, encoders: &[String]) -> Result<String, String> {
    let Some((label, candidates)) = video_audio_codec_candidates(codec) else {
        return Err(format!("FFmpeg has no {codec} audio encoder."));
    };
    candidates
        .iter()
        .find(|candidate| encoders.iter().any(|encoder| encoder == *candidate))
        .map(|encoder| encoder.to_string())
        .ok_or_else(|| format!("FFmpeg has no {label} audio encoder."))
}

pub fn video_encoder_preset_arguments(encoder: &str) -> Vec<String> {
    match encoder {
        "libx264" | "libx265" => vec!["-preset".to_string(), "veryfast".to_string()],
        "libvpx" | "libvpx-vp9" => vec![
            "-deadline".to_string(),
            "good".to_string(),
            "-cpu-used".to_string(),
            "5".to_string(),
        ],
        "libsvtav1" => vec!["-preset".to_string(), "10".to_string()],
        _ => Vec::new(),
    }
}

pub struct BuildVideoArguments<'a> {
    pub executable: &'a str,
    pub audio_file: &'a str,
    pub output: &'a str,
    pub width: i32,
    pub height: i32,
    pub fps: i32,
    pub audio_sample_rate_hz: i32,
    pub video_bitrate: &'a str,
    pub video_encoder: &'a str,
    pub audio_encoder: &'a str,
    pub audio_codec: &'a str,
    pub audio_bitrate_bps: Option<i32>,
    pub metadata: Option<&'a AudioExportMetadata>,
    pub container: &'a str,
}

pub fn build_ffmpeg_video_arguments(params: &BuildVideoArguments<'_>) -> Vec<String> {
    let muxer = match params.container {
        "WebM" => "webm",
        "Mkv" => "matroska",
        _ => "mp4",
    };
    let mut command = vec![
        params.executable.to_string(),
        "-hide_banner".to_string(),
        "-loglevel".to_string(),
        "warning".to_string(),
        "-y".to_string(),
        "-f".to_string(),
        "rawvideo".to_string(),
        "-pixel_format".to_string(),
        "rgba".to_string(),
        "-video_size".to_string(),
        format!("{}x{}", params.width, params.height),
        "-framerate".to_string(),
        params.fps.to_string(),
        "-i".to_string(),
        "pipe:0".to_string(),
        "-f".to_string(),
        "f32le".to_string(),
        "-ar".to_string(),
        params.audio_sample_rate_hz.to_string(),
        "-ac".to_string(),
        "2".to_string(),
        "-i".to_string(),
        params.audio_file.to_string(),
        "-map".to_string(),
        "0:v:0".to_string(),
        "-map".to_string(),
        "1:a:0".to_string(),
        "-c:v".to_string(),
        params.video_encoder.to_string(),
    ];
    command.extend(video_encoder_preset_arguments(params.video_encoder));
    command.extend([
        "-b:v".to_string(),
        params.video_bitrate.to_string(),
        "-pix_fmt".to_string(),
        "yuv420p".to_string(),
    ]);
    if params.video_encoder == "libx265" && params.container == "Mp4" {
        command.extend(["-tag:v".to_string(), "hvc1".to_string()]);
    }
    command.extend(["-c:a".to_string(), params.audio_encoder.to_string()]);
    if params.audio_codec != "Flac" {
        let bitrate = params.audio_bitrate_bps.unwrap_or(192_000);
        command.extend([
            "-b:a".to_string(),
            format!("{}k", bitrate / 1000),
        ]);
    }
    if let Some(metadata) = params.metadata {
        command.extend(ffmpeg_metadata_arguments(metadata));
    }
    command.push("-shortest".to_string());
    if params.container == "Mp4" {
        command.extend(["-movflags".to_string(), "+faststart".to_string()]);
    }
    command.extend([
        "-f".to_string(),
        muxer.to_string(),
        params.output.to_string(),
    ]);
    command
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_argument_lists_with_quotes_and_escapes() {
        assert_eq!(
            parse_ffmpeg_argument_list("-c:a flac -metadata \"title=Hello World\" -metadata 'artist=A B' \"\"").unwrap(),
            vec!["-c:a", "flac", "-metadata", "title=Hello World", "-metadata", "artist=A B", ""]
        );
        assert_eq!(
            parse_ffmpeg_argument_list("a\\ b $HOME ;not-a-shell-command").unwrap(),
            vec!["a b", "$HOME", ";not-a-shell-command"]
        );
        assert!(parse_ffmpeg_argument_list("-c:a \"flac").is_err());
    }

    #[test]
    fn maps_metadata_to_arguments() {
        let metadata = AudioExportMetadata {
            title: Some("Song".to_string()),
            artist: Some("Artist".to_string()),
            album: None,
            composer: None,
            genre: None,
            date: None,
            copyright: None,
            comment: None,
        };
        assert_eq!(
            ffmpeg_metadata_arguments(&metadata),
            vec!["-metadata", "title=Song", "-metadata", "artist=Artist"]
        );
        assert!(ffmpeg_metadata_arguments(&AudioExportMetadata {
            title: Some(" ".to_string()),
            ..Default::default()
        })
        .is_empty());
    }

    #[test]
    fn amr_easy_mode_forces_supported_mono_sample_rate() {
        let args = easy_ffmpeg_output_arguments("AmrNb", Some(12_200));
        assert_eq!(args, vec!["-c:a", "amr_nb", "-ac", "1", "-ar", "8000", "-b:a", "12200"]);
    }

    #[test]
    fn parses_encoder_listings_and_resolves_codecs() {
        let listing = "Encoders:\n V....D libvpx-vp9           libvpx VP9 (codec vp9)\n V....D libvpx               libvpx VP8 (codec vp8)\n";
        let encoders = parse_ffmpeg_encoder_names(listing);
        assert_eq!(available_video_codecs(&encoders), vec!["Vp9", "Vp8"]);
        assert_eq!(resolve_video_encoder("Vp9", &encoders).unwrap(), "libvpx-vp9");
        assert!(resolve_video_encoder("H264", &encoders).is_err());
    }

    #[test]
    fn builds_video_arguments_per_container() {
        let webm = build_ffmpeg_video_arguments(&BuildVideoArguments {
            executable: "ffmpeg",
            audio_file: "/tmp/audio.f32le",
            output: "/tmp/out.webm",
            width: 640,
            height: 360,
            fps: 30,
            audio_sample_rate_hz: 48_000,
            video_bitrate: "2M",
            video_encoder: "libvpx-vp9",
            audio_encoder: "aac",
            audio_codec: "Aac",
            audio_bitrate_bps: Some(192_000),
            metadata: None,
            container: "WebM",
        });
        assert_eq!(webm[webm.len() - 3..], ["-f", "webm", "/tmp/out.webm"]);
        assert!(!webm.iter().any(|arg| arg == "-movflags"));

        let mp4 = build_ffmpeg_video_arguments(&BuildVideoArguments {
            executable: "ffmpeg",
            audio_file: "/tmp/audio.f32le",
            output: "/tmp/out.mp4",
            width: 640,
            height: 360,
            fps: 30,
            audio_sample_rate_hz: 48_000,
            video_bitrate: "2M",
            video_encoder: "libx265",
            audio_encoder: "aac",
            audio_codec: "Aac",
            audio_bitrate_bps: Some(192_000),
            metadata: None,
            container: "Mp4",
        });
        assert!(mp4.iter().any(|arg| arg == "+faststart"));
        let tag_index = mp4.iter().position(|arg| arg == "-tag:v").unwrap();
        assert_eq!(mp4[tag_index + 1], "hvc1");
    }
}
