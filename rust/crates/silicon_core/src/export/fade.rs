#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum EndFadeCurve {
    Linear,
    EaseIn,
    EaseOut,
}

impl EndFadeCurve {
    pub fn from_storage(value: &str) -> Option<Self> {
        match value {
            "linear" => Some(Self::Linear),
            "ease_in" => Some(Self::EaseIn),
            "ease_out" => Some(Self::EaseOut),
            _ => None,
        }
    }
}

/// Remaining gain for `progress` through an end fade, 1 at the start and 0 at the end.
pub fn end_fade_gain(progress: f64, curve: EndFadeCurve) -> f32 {
    let clamped = progress.clamp(0.0, 1.0);
    let remaining = 1.0 - clamped;
    match curve {
        EndFadeCurve::Linear => remaining as f32,
        EndFadeCurve::EaseIn => (1.0 - clamped * clamped) as f32,
        EndFadeCurve::EaseOut => (remaining * remaining) as f32,
    }
}

/// Gain for the video frame at `frame_index` of a `total_frames` long export.
pub fn video_export_fade_gain(
    frame_index: i64,
    total_frames: i64,
    fade_frames: i64,
    curve: EndFadeCurve,
) -> f32 {
    if fade_frames <= 0 || total_frames <= 0 {
        return 1.0;
    }
    let span = fade_frames.min(total_frames);
    let start = total_frames - span;
    if frame_index < start {
        return 1.0;
    }
    let denominator = if span - 1 > 1 { span - 1 } else { 1 } as f64;
    end_fade_gain((frame_index - start) as f64 / denominator, curve)
}

pub fn audio_export_fade_frames(fade_duration_ms: i32, sample_rate_hz: i32) -> Result<i64, String> {
    if fade_duration_ms <= 0 {
        return Ok(0);
    }
    if sample_rate_hz <= 0 {
        return Err("Sample rate must be positive.".to_string());
    }
    Ok((fade_duration_ms as i64 * sample_rate_hz as i64 + 999) / 1_000)
}

pub fn apply_audio_export_fade(
    samples: &mut [f32],
    frame_offset: i64,
    frame_count: i32,
    total_frames: i64,
    fade_duration_ms: i32,
    curve: EndFadeCurve,
    sample_rate_hz: i32,
) -> Result<(), String> {
    if frame_offset < 0 || total_frames < 0 {
        return Err("Frame offsets must not be negative.".to_string());
    }
    if frame_count < 0 || (frame_count as usize) > samples.len() / 2 {
        return Err("Stereo output must contain frameCount frames.".to_string());
    }
    if frame_offset > total_frames - frame_count as i64 {
        return Err("Frames exceed the export duration.".to_string());
    }
    if fade_duration_ms <= 0 || total_frames == 0 {
        return Ok(());
    }
    if sample_rate_hz <= 0 {
        return Err("Sample rate must be positive.".to_string());
    }
    let fade_frames = audio_export_fade_frames(fade_duration_ms, sample_rate_hz)?
        .min(total_frames);
    if fade_frames <= 0 {
        return Ok(());
    }
    let fade_start = total_frames - fade_frames;
    let denominator = if fade_frames - 1 > 1 {
        (fade_frames - 1) as f64
    } else {
        1.0
    };
    for frame in 0..frame_count {
        let position = frame_offset + frame as i64;
        if position < fade_start {
            continue;
        }
        let progress = ((position - fade_start) as f64 / denominator).clamp(0.0, 1.0);
        let gain = end_fade_gain(progress, curve);
        let index = frame as usize * 2;
        samples[index] *= gain;
        samples[index + 1] *= gain;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn linear_fade_ends_at_zero_and_affects_both_channels() {
        let mut samples = vec![1.0f32; 20];
        apply_audio_export_fade(&mut samples, 0, 10, 10, 500, EndFadeCurve::Linear, 10).unwrap();
        let gains = [1.0f32, 1.0, 1.0, 1.0, 1.0, 1.0, 0.75, 0.5, 0.25, 0.0];
        for (frame, gain) in gains.iter().enumerate() {
            assert!((samples[frame * 2] - gain).abs() < 0.0001);
            assert!((samples[frame * 2 + 1] - gain).abs() < 0.0001);
        }
    }

    #[test]
    fn chunked_fade_matches_single_pass() {
        let mut expected = vec![1.0f32; 20];
        let mut actual = vec![1.0f32; 20];
        apply_fade_chunk(&mut expected, 0, 10, EndFadeCurve::EaseOut);
        apply_fade_chunk(&mut actual, 0, 3, EndFadeCurve::EaseOut);
        apply_fade_chunk(&mut actual, 3, 4, EndFadeCurve::EaseOut);
        apply_fade_chunk(&mut actual, 7, 3, EndFadeCurve::EaseOut);
        for (left, right) in expected.iter().zip(actual.iter()) {
            assert!((left - right).abs() < 0.0001);
        }
    }

    fn apply_fade_chunk(
        samples: &mut [f32],
        offset: i64,
        count: i32,
        curve: EndFadeCurve,
    ) {
        let start = offset as usize * 2;
        let end = (offset as usize + count as usize) * 2;
        apply_audio_export_fade(
            &mut samples[start..end],
            offset,
            count,
            10,
            500,
            curve,
            10,
        )
        .unwrap();
    }

    #[test]
    fn ease_in_uses_selected_curve() {
        let mut samples = vec![1.0f32; 8];
        apply_audio_export_fade(&mut samples, 6, 4, 10, 500, EndFadeCurve::EaseIn, 10).unwrap();
        let expected = [0.9375f32, 0.9375, 0.75, 0.75, 0.4375, 0.4375, 0.0, 0.0];
        for (left, right) in samples.iter().zip(expected.iter()) {
            assert!((left - right).abs() < 0.0001);
        }
    }

    #[test]
    fn fade_longer_than_track_covers_whole_export() {
        let mut samples = vec![1.0f32; 8];
        apply_audio_export_fade(&mut samples, 0, 4, 4, 10_000, EndFadeCurve::Linear, 48_000)
            .unwrap();
        let expected = [1.0f32, 1.0, 0.6667, 0.6667, 0.3333, 0.3333, 0.0, 0.0];
        for (left, right) in samples.iter().zip(expected.iter()) {
            assert!((left - right).abs() < 0.0001);
        }
    }

    #[test]
    fn fade_frame_count_rounds_up_without_clamping_extension() {
        assert_eq!(audio_export_fade_frames(0, 48_000).unwrap(), 0);
        assert_eq!(audio_export_fade_frames(1, 48_000).unwrap(), 48);
        assert_eq!(audio_export_fade_frames(1_000, 48_000).unwrap(), 48_000);
    }

    #[test]
    fn zero_duration_leaves_samples_untouched() {
        let mut samples: Vec<f32> = (0..8).map(|index| index as f32).collect();
        let expected = samples.clone();
        apply_audio_export_fade(&mut samples, 0, 4, 4, 0, EndFadeCurve::Linear, 48_000).unwrap();
        assert_eq!(samples, expected);
    }
}
