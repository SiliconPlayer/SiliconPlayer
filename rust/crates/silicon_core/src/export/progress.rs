pub fn parse_audio_export_time(raw: &str) -> Option<f64> {
    let trimmed = raw.trim();
    let parts: Vec<&str> = trimmed.split(':').collect();
    if parts.is_empty() || parts.len() > 3 || parts.iter().any(|part| part.is_empty()) {
        return None;
    }
    let seconds = parts.last()?.parse::<f64>().ok()?;
    let minutes = match parts.len() {
        2 | 3 => parts[parts.len() - 2].parse::<i64>().ok()?,
        _ => 0,
    };
    let hours = match parts.len() {
        3 => parts[0].parse::<i64>().ok()?,
        _ => 0,
    };
    if seconds < 0.0 || (seconds >= 60.0 && parts.len() > 1) || minutes < 0 || hours < 0 {
        return None;
    }
    if parts.len() > 1 && minutes >= 60 {
        return None;
    }
    let total = hours as f64 * 3_600.0 + minutes as f64 * 60.0 + seconds;
    total.is_finite().then_some(total)
}

pub fn audio_export_estimated_remaining_seconds(
    rendered_frames: i64,
    total_frames: i64,
    elapsed_seconds: f64,
) -> Option<f64> {
    if rendered_frames <= 0 || total_frames <= 0 {
        return None;
    }
    if !elapsed_seconds.is_finite() || elapsed_seconds <= 0.0 {
        return None;
    }
    Some(elapsed_seconds * (total_frames - rendered_frames) as f64 / rendered_frames as f64)
}

pub fn format_audio_export_byte_rate(bytes: i64, elapsed_seconds: f64) -> String {
    if bytes <= 0 || !elapsed_seconds.is_finite() || elapsed_seconds <= 0.0 {
        return "—".to_string();
    }
    let bytes_per_second = bytes as f64 / elapsed_seconds;
    if bytes_per_second >= 1024.0 * 1024.0 {
        format!("{:.1} MB/s", bytes_per_second / (1024.0 * 1024.0))
    } else if bytes_per_second >= 1024.0 {
        format!("{:.1} KB/s", bytes_per_second / 1024.0)
    } else {
        format!("{:.0} B/s", bytes_per_second)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_seconds_and_clock_values() {
        assert!((parse_audio_export_time("62.5").unwrap() - 62.5).abs() < 0.0001);
        assert!((parse_audio_export_time("1:02.5").unwrap() - 62.5).abs() < 0.0001);
        assert!((parse_audio_export_time("1:02:03").unwrap() - 3723.0).abs() < 0.0001);
    }

    #[test]
    fn rejects_malformed_or_negative_values() {
        for value in ["", "abc", "-1", "1:60", "1:2:3:4", "1::2", "1:02:61"] {
            assert!(parse_audio_export_time(value).is_none(), "{value}");
        }
    }

    #[test]
    fn estimates_remaining_wall_time_from_frame_progress() {
        let remaining = audio_export_estimated_remaining_seconds(25, 100, 10.0).unwrap();
        assert!((remaining - 30.0).abs() < 0.0001);
        assert_eq!(format_audio_export_byte_rate(2 * 1024 * 1024, 10.0), "204.8 KB/s");
        assert_eq!(format_audio_export_byte_rate(2 * 1024 * 1024, 1.0), "2.0 MB/s");
        assert!(audio_export_estimated_remaining_seconds(0, 100, 10.0).is_none());
        assert_eq!(format_audio_export_byte_rate(0, 0.0), "—");
    }
}
