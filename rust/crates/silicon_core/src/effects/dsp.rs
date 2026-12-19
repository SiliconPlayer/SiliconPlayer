//! Legacy DSP settings model and pref-range normalization.

/// Defaults mirror AppDefaults.AudioProcessing.Dsp.
pub const DSP_DEFAULT_BASS_ENABLED: bool = false;
pub const DSP_DEFAULT_BASS_DEPTH: i32 = 2;
pub const DSP_DEFAULT_BASS_RANGE: i32 = 2;
pub const DSP_DEFAULT_SURROUND_ENABLED: bool = false;
pub const DSP_DEFAULT_SURROUND_DEPTH: i32 = 8;
pub const DSP_DEFAULT_SURROUND_DELAY_MS: i32 = 20;
pub const DSP_DEFAULT_REVERB_ENABLED: bool = false;
pub const DSP_DEFAULT_REVERB_DEPTH: i32 = 8;
pub const DSP_DEFAULT_REVERB_PRESET: i32 = 0;
pub const DSP_DEFAULT_BITCRUSH_ENABLED: bool = false;
pub const DSP_DEFAULT_BITCRUSH_BITS: i32 = 16;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct DspSettings {
    pub bass_enabled: bool,
    pub bass_depth: i32,
    pub bass_range: i32,
    pub surround_enabled: bool,
    pub surround_depth: i32,
    pub surround_delay_ms: i32,
    pub reverb_enabled: bool,
    pub reverb_depth: i32,
    pub reverb_preset: i32,
    pub bitcrush_enabled: bool,
    pub bitcrush_bits: i32,
}

impl Default for DspSettings {
    fn default() -> Self {
        DspSettings {
            bass_enabled: DSP_DEFAULT_BASS_ENABLED,
            bass_depth: DSP_DEFAULT_BASS_DEPTH,
            bass_range: DSP_DEFAULT_BASS_RANGE,
            surround_enabled: DSP_DEFAULT_SURROUND_ENABLED,
            surround_depth: DSP_DEFAULT_SURROUND_DEPTH,
            surround_delay_ms: DSP_DEFAULT_SURROUND_DELAY_MS,
            reverb_enabled: DSP_DEFAULT_REVERB_ENABLED,
            reverb_depth: DSP_DEFAULT_REVERB_DEPTH,
            reverb_preset: DSP_DEFAULT_REVERB_PRESET,
            bitcrush_enabled: DSP_DEFAULT_BITCRUSH_ENABLED,
            bitcrush_bits: DSP_DEFAULT_BITCRUSH_BITS,
        }
    }
}

/// Older pref ranges were folded into 0..4.
pub fn normalize_bass_depth(value: i32) -> i32 {
    if (0..=4).contains(&value) {
        value
    } else {
        (8 - value.clamp(4, 8)).clamp(0, 4)
    }
}

pub fn normalize_bass_range(value: i32) -> i32 {
    if (0..=4).contains(&value) {
        value
    } else {
        let clamped = value.clamp(5, 21);
        (4 - ((clamped - 1) / 5)).clamp(0, 4)
    }
}

pub fn normalize_surround_delay_ms(value: i32) -> i32 {
    if (5..=45).contains(&value) && value % 5 == 0 {
        return value;
    }
    let clamped = value.clamp(5, 45);
    let step = ((clamped - 5) + 2) / 5;
    5 + step * 5
}

/// Choose which DSP settings win for a decoder core.
pub fn resolve_effective_dsp(
    has_core: bool,
    global: DspSettings,
    core: DspSettings,
    core_has_overrides: bool,
    ignore_global_for_core: bool,
) -> DspSettings {
    if !has_core {
        global
    } else if ignore_global_for_core || core_has_overrides {
        core
    } else {
        global
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalizes_legacy_ranges() {
        assert_eq!(normalize_bass_depth(2), 2);
        assert_eq!(normalize_bass_depth(8), 0);
        assert_eq!(normalize_bass_range(3), 3);
        assert_eq!(normalize_bass_range(21), 0);
        assert_eq!(normalize_surround_delay_ms(25), 25);
        assert_eq!(normalize_surround_delay_ms(7), 5);
        assert_eq!(normalize_surround_delay_ms(8), 10);
    }

    #[test]
    fn resolves_effective_settings() {
        let global = DspSettings::default();
        let core = DspSettings {
            bass_depth: (global.bass_depth + 1).clamp(0, 4),
            ..global
        };
        assert_eq!(resolve_effective_dsp(false, global, core, true, true), global);
        assert_eq!(resolve_effective_dsp(true, global, core, true, false), core);
        assert_eq!(resolve_effective_dsp(true, global, core, false, true), core);
        assert_eq!(resolve_effective_dsp(true, global, core, false, false), global);
    }
}
