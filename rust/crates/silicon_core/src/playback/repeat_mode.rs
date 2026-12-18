//! Repeat-mode selection and capability mapping mirrored from the Kotlin UI
//! contract (`RepeatMode.kt`).

pub const REPEAT_CAP_TRACK: i32 = 1 << 0;
pub const REPEAT_CAP_LOOP_POINT: i32 = 1 << 1;
pub const REPEAT_CAP_ALL: i32 = REPEAT_CAP_TRACK | REPEAT_CAP_LOOP_POINT;

const TRACKER_MODULE_EXTENSIONS: &[&str] = &[
    "mod", "xm", "it", "s3m", "mptm", "mtm", "stm", "ult", "ptm", "okt", "amf", "ams", "dbm",
    "dmf", "dsm", "far", "gdm", "imf", "j2b", "med", "mdl", "mt2", "nst", "psm", "umx", "669",
    "mo3", "wow", "ice",
];

const LOOP_POINT_EXTENSIONS: &[&str] = &["mid", "midi", "rmi", "kar"];

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum RepeatMode {
    None,
    Track,
    Subtune,
    Playlist,
    LoopPoint,
}

impl RepeatMode {
    pub fn storage_value(self) -> &'static str {
        match self {
            RepeatMode::None => "none",
            RepeatMode::Track => "track",
            RepeatMode::Subtune => "subtune",
            RepeatMode::Playlist => "playlist",
            RepeatMode::LoopPoint => "loop_point",
        }
    }

    pub fn label(self) -> &'static str {
        match self {
            RepeatMode::None => "No repeat",
            RepeatMode::Track => "Repeat track",
            RepeatMode::Subtune => "Repeat subtune",
            RepeatMode::Playlist => "Repeat playlist",
            RepeatMode::LoopPoint => "Repeat at loop point",
        }
    }

    /// Engine `setRepeatMode` value (0..3); Playlist is UI-level so native sees
    /// no-repeat.
    pub fn native_value(self) -> i32 {
        match self {
            RepeatMode::None => 0,
            RepeatMode::Track => 1,
            RepeatMode::LoopPoint => 2,
            RepeatMode::Subtune => 3,
            RepeatMode::Playlist => 0,
        }
    }
}

pub fn from_storage(value: Option<&str>) -> RepeatMode {
    let Some(value) = value else {
        return RepeatMode::None;
    };
    for mode in [
        RepeatMode::None,
        RepeatMode::Track,
        RepeatMode::Subtune,
        RepeatMode::Playlist,
        RepeatMode::LoopPoint,
    ] {
        if mode.storage_value() == value {
            return mode;
        }
    }
    RepeatMode::None
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct RepeatCapabilities {
    pub supports_loop_point_repeat: bool,
}

/// Capabilities inferred from a file extension (without a leading dot).
pub fn capabilities_for_extension(extension: &str) -> RepeatCapabilities {
    let extension = extension.trim().trim_start_matches('.').to_ascii_lowercase();
    let supports = TRACKER_MODULE_EXTENSIONS.contains(&extension.as_str())
        || LOOP_POINT_EXTENSIONS.contains(&extension.as_str());
    RepeatCapabilities {
        supports_loop_point_repeat: supports,
    }
}

pub fn flags_for_extension(extension: &str) -> i32 {
    let capabilities = capabilities_for_extension(extension);
    let mut flags = REPEAT_CAP_TRACK;
    if capabilities.supports_loop_point_repeat {
        flags |= REPEAT_CAP_LOOP_POINT;
    }
    flags
}

pub fn available_modes(
    flags: i32,
    include_subtune_repeat: bool,
    include_track_repeat: bool,
) -> Vec<RepeatMode> {
    let supports_loop_point_repeat = (flags & REPEAT_CAP_LOOP_POINT) != 0;
    let mut modes = vec![RepeatMode::None];
    if include_track_repeat {
        modes.push(RepeatMode::Track);
    }
    if include_subtune_repeat {
        modes.push(RepeatMode::Subtune);
    }
    modes.push(RepeatMode::Playlist);
    if supports_loop_point_repeat {
        modes.push(RepeatMode::LoopPoint);
    }
    modes
}

pub fn resolve_for_flags(
    preferred_mode: RepeatMode,
    flags: i32,
    include_subtune_repeat: bool,
    include_track_repeat: bool,
) -> RepeatMode {
    let supports_loop_point_repeat = (flags & REPEAT_CAP_LOOP_POINT) != 0;
    let fallback = || {
        if include_track_repeat {
            RepeatMode::Track
        } else {
            RepeatMode::Playlist
        }
    };
    match preferred_mode {
        RepeatMode::None => RepeatMode::None,
        RepeatMode::Track => {
            if include_track_repeat {
                RepeatMode::Track
            } else {
                RepeatMode::Playlist
            }
        }
        RepeatMode::Subtune => {
            if include_subtune_repeat {
                RepeatMode::Subtune
            } else {
                fallback()
            }
        }
        RepeatMode::Playlist => RepeatMode::Playlist,
        RepeatMode::LoopPoint => {
            if supports_loop_point_repeat {
                RepeatMode::LoopPoint
            } else {
                fallback()
            }
        }
    }
}

pub fn cycle(
    active_mode: RepeatMode,
    flags: i32,
    include_subtune_repeat: bool,
    include_track_repeat: bool,
) -> Option<RepeatMode> {
    let modes = available_modes(flags, include_subtune_repeat, include_track_repeat);
    if modes.is_empty() {
        return None;
    }
    let current_index = modes
        .iter()
        .position(|mode| *mode == active_mode)
        .unwrap_or(0);
    Some(modes[(current_index + 1) % modes.len()])
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn native_values_match_engine_repeat_contract() {
        assert_eq!(RepeatMode::None.native_value(), 0);
        assert_eq!(RepeatMode::Track.native_value(), 1);
        assert_eq!(RepeatMode::LoopPoint.native_value(), 2);
        assert_eq!(RepeatMode::Subtune.native_value(), 3);
        assert_eq!(RepeatMode::Playlist.native_value(), 0);
    }

    #[test]
    fn storage_roundtrip_and_unknown_falls_back_to_none() {
        for mode in [
            RepeatMode::None,
            RepeatMode::Track,
            RepeatMode::Subtune,
            RepeatMode::Playlist,
            RepeatMode::LoopPoint,
        ] {
            assert_eq!(from_storage(Some(mode.storage_value())), mode);
        }
        assert_eq!(from_storage(Some("bogus")), RepeatMode::None);
        assert_eq!(from_storage(None), RepeatMode::None);
    }

    #[test]
    fn unsupported_modes_degrade() {
        assert_eq!(
            resolve_for_flags(RepeatMode::Playlist, REPEAT_CAP_ALL, false, true),
            RepeatMode::Playlist
        );
        assert_eq!(
            resolve_for_flags(RepeatMode::Subtune, REPEAT_CAP_ALL, false, true),
            RepeatMode::Track
        );
        assert_eq!(
            resolve_for_flags(RepeatMode::LoopPoint, REPEAT_CAP_TRACK, false, true),
            RepeatMode::Track
        );
        assert_eq!(
            resolve_for_flags(RepeatMode::LoopPoint, 0, false, false),
            RepeatMode::Playlist
        );
        assert_eq!(
            resolve_for_flags(RepeatMode::LoopPoint, REPEAT_CAP_ALL, false, true),
            RepeatMode::LoopPoint
        );
    }

    #[test]
    fn cycle_order_matches_ui_contract() {
        assert_eq!(
            cycle(RepeatMode::None, REPEAT_CAP_TRACK, false, true),
            Some(RepeatMode::Track)
        );
        assert_eq!(
            cycle(RepeatMode::Track, REPEAT_CAP_TRACK, false, true),
            Some(RepeatMode::Playlist)
        );
        assert_eq!(
            cycle(RepeatMode::Track, REPEAT_CAP_ALL, true, true),
            Some(RepeatMode::Subtune)
        );
        assert_eq!(
            cycle(RepeatMode::Playlist, REPEAT_CAP_ALL, false, true),
            Some(RepeatMode::LoopPoint)
        );
        assert_eq!(
            cycle(RepeatMode::LoopPoint, REPEAT_CAP_ALL, false, true),
            Some(RepeatMode::None)
        );
    }

    #[test]
    fn extension_capabilities_match_tracker_and_midi_lists() {
        assert_eq!(flags_for_extension("xm"), REPEAT_CAP_ALL);
        assert_eq!(flags_for_extension("IT"), REPEAT_CAP_ALL);
        assert_eq!(flags_for_extension("midi"), REPEAT_CAP_ALL);
        assert_eq!(flags_for_extension("mp3"), REPEAT_CAP_TRACK);
        assert_eq!(flags_for_extension(""), REPEAT_CAP_TRACK);
        // Unknown extensions stay track-only rather than robustly guessing.
        assert_eq!(flags_for_extension("ogg"), REPEAT_CAP_TRACK);
    }
}
