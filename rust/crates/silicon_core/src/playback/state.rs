use super::RepeatMode;
use std::sync::Mutex;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum PreviousAction {
    Restart = 0,
    Previous = 1,
    None = 2,
}

pub fn previous_action(
    restart_after_threshold: bool,
    has_track: bool,
    position: f64,
    has_previous: bool,
) -> PreviousAction {
    if restart_after_threshold && has_track && position > 3.0 {
        PreviousAction::Restart
    } else if has_previous {
        PreviousAction::Previous
    } else if has_track {
        PreviousAction::Restart
    } else {
        PreviousAction::None
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum EndAction {
    Advance = 0,
    AdvanceWrap = 1,
    Restart = 2,
    EngineLoop = 3,
}

pub fn end_action(mode: RepeatMode) -> EndAction {
    match mode {
        RepeatMode::None => EndAction::Advance,
        RepeatMode::Playlist => EndAction::AdvanceWrap,
        RepeatMode::Track | RepeatMode::Subtune => EndAction::Restart,
        RepeatMode::LoopPoint => EndAction::EngineLoop,
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum EndEvent {
    None = 0,
    Natural = 1,
    PlaylistDuration = 2,
    Suppressed = 3,
}

pub fn observe_android_end(
    natural_end: bool,
    playing: bool,
    seek_suppressed: bool,
    source_present: bool,
    override_consumed: bool,
    position: f64,
    duration_override: f64,
) -> EndEvent {
    if source_present
        && playing
        && !seek_suppressed
        && !override_consumed
        && duration_override.is_finite()
        && duration_override > 0.0
        && position + 0.02 >= duration_override
    {
        EndEvent::PlaylistDuration
    } else if natural_end && seek_suppressed {
        EndEvent::Suppressed
    } else if natural_end {
        EndEvent::Natural
    } else {
        EndEvent::None
    }
}

pub fn rearm_duration_override(position: f64, duration_override: f64) -> bool {
    duration_override.is_finite()
        && duration_override > 0.0
        && position <= (duration_override - 0.25).max(0.0)
}

pub fn observe_desktop_end(
    natural_end: bool,
    playing: bool,
    previous_position: f64,
    position: f64,
    duration_override: f64,
) -> EndEvent {
    if natural_end {
        EndEvent::Natural
    } else if playing
        && duration_override.is_finite()
        && duration_override > 0.0
        && previous_position < duration_override
        && position >= duration_override
    {
        EndEvent::PlaylistDuration
    } else {
        EndEvent::None
    }
}

pub fn subtune_transport_flags(
    has_track: bool,
    index: i32,
    count: i32,
    previous_subtune: bool,
    next_subtune: bool,
    previous_track: bool,
    next_track: bool,
) -> i32 {
    let multi = count > 1;
    i32::from(multi)
        | (i32::from(multi && index > 0 && previous_subtune) << 1)
        | (i32::from(multi && index < count.saturating_sub(1) && next_subtune) << 2)
        | (i32::from(has_track && (multi || previous_track)) << 3)
        | (i32::from(has_track && (multi || next_track)) << 4)
}

pub fn resume_position(position: f64, duration: f64) -> Option<f64> {
    if !position.is_finite()
        || !duration.is_finite()
        || duration <= 0.0
        || position > duration + crate::session::SESSION_RESUME_POSITION_EPSILON_SECONDS
    {
        return None;
    }
    Some(position.clamp(0.0, duration))
}

pub fn restored_playlist_matches(stored: Option<&str>, entry: &str, source: &str) -> bool {
    let matches = |candidate: Option<&str>| {
        candidate == Some(source) || crate::recents::same_path(candidate, Some(source))
    };
    matches(stored) || matches(Some(entry))
}

pub fn normalized_decoder_order(mut decoders: Vec<(String, i32)>) -> Vec<String> {
    decoders.sort_by(|left, right| left.1.cmp(&right.1).then_with(|| left.0.cmp(&right.0)));
    decoders.into_iter().map(|(name, _)| name).collect()
}

pub fn snapshot_position(deferred_position: f64, duration: f64) -> f64 {
    if deferred_position.is_nan() {
        deferred_position
    } else if duration > 0.0 {
        deferred_position.clamp(0.0, duration)
    } else {
        deferred_position.max(0.0)
    }
}

pub fn decoder_fallback_message(unavailable: &str, fallback: &str) -> String {
    format!("{unavailable} is unavailable, used {fallback} instead")
}

static NEXT_DECODER: Mutex<Option<String>> = Mutex::new(None);

pub fn set_next_decoder(decoder: Option<String>) {
    *NEXT_DECODER
        .lock()
        .unwrap_or_else(|error| error.into_inner()) = decoder;
}

pub fn take_next_decoder() -> Option<String> {
    NEXT_DECODER
        .lock()
        .unwrap_or_else(|error| error.into_inner())
        .take()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn previous_and_end_decisions() {
        assert_eq!(
            previous_action(true, true, 3.0, true),
            PreviousAction::Previous
        );
        assert_eq!(
            previous_action(true, true, 3.01, true),
            PreviousAction::Restart
        );
        assert_eq!(
            previous_action(false, true, 30.0, false),
            PreviousAction::Restart
        );
        assert_eq!(
            previous_action(true, false, 30.0, false),
            PreviousAction::None
        );
        assert_eq!(end_action(RepeatMode::Playlist), EndAction::AdvanceWrap);
        assert_eq!(end_action(RepeatMode::None), EndAction::Advance);
        assert_eq!(end_action(RepeatMode::Subtune), EndAction::Restart);
        assert_eq!(end_action(RepeatMode::LoopPoint), EndAction::EngineLoop);
    }

    #[test]
    fn end_events_preserve_seek_suppression_and_override_edges() {
        assert_eq!(
            observe_android_end(true, true, true, true, false, 10.0, 10.0),
            EndEvent::Suppressed
        );
        assert_eq!(
            observe_android_end(true, true, false, true, false, 10.0, 10.0),
            EndEvent::PlaylistDuration
        );
        assert_eq!(
            observe_android_end(false, true, false, true, true, 10.0, 10.0),
            EndEvent::None
        );
        assert!(!rearm_duration_override(9.9, 10.0));
        assert!(rearm_duration_override(9.75, 10.0));
        assert_eq!(
            observe_desktop_end(false, true, 9.9, 10.0, 10.0),
            EndEvent::PlaylistDuration
        );
        assert_eq!(
            observe_desktop_end(false, true, 10.0, 10.1, 10.0),
            EndEvent::None
        );
    }

    #[test]
    fn restore_and_decoder_order() {
        assert_eq!(resume_position(10.04, 10.0), Some(10.0));
        assert_eq!(resume_position(-1.0, 10.0), Some(0.0));
        assert_eq!(resume_position(10.06, 10.0), None);
        assert!(restored_playlist_matches(
            None,
            "/music/./track.flac",
            "/music/track.flac"
        ));
        assert!(!restored_playlist_matches(
            None,
            "/music/other.flac",
            "/music/track.flac"
        ));
        assert_eq!(
            normalized_decoder_order(vec![("Z".into(), 1), ("B".into(), 0), ("A".into(), 1)]),
            vec!["B", "A", "Z"]
        );
    }

    #[test]
    fn decoder_override_is_consumed_once() {
        set_next_decoder(Some("FFmpeg".into()));
        assert_eq!(take_next_decoder().as_deref(), Some("FFmpeg"));
        assert_eq!(take_next_decoder(), None);
    }
}
