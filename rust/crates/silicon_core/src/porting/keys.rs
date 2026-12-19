//! Key-shape tables shared by settings porting and the audio reset helpers.
//!
//! These describe *names only* (prefixes/suffixes), so they stay portable: the
//! platform still owns which values exist, while the shape rules live here.

pub const DSP_CORE_PREFIX: &str = "audio_dsp_core_";
pub const EFFECT_CHAIN_CORE_PREFIX: &str = "audio_effect_chain_core_";
pub const PLUGIN_VOLUME_PREFIX: &str = "decoder_";
pub const PLUGIN_VOLUME_SUFFIX: &str = "_plugin_volume_db";
pub const VGM_CHIP_CORE_PREFIX: &str = "vgmplay_chip_core_";
pub const CHANNEL_SCOPE_TEXT_VISIBLE_PREFIX: &str = "visualization_channel_scope_text_visible_";

pub const DSP_CORE_BOOL_SUFFIXES: [&str; 5] = [
    "bass_enabled",
    "surround_enabled",
    "reverb_enabled",
    "bitcrush_enabled",
    "ignore_global",
];

pub const DSP_CORE_INT_SUFFIXES: [&str; 7] = [
    "bass_depth",
    "bass_range",
    "surround_depth",
    "surround_delay_ms",
    "reverb_depth",
    "reverb_preset",
    "bitcrush_bits",
];

/// Channel-scope text visibility element ids (`ChannelScopeVisibleElementId`).
pub const CHANNEL_SCOPE_ELEMENT_TOKENS: [&str; 6] = [
    "volume",
    "effect_primary",
    "effect_secondary",
    "chip",
    "instrument",
    "sample",
];

/// Default value carried by a dynamic key descriptor.
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum DynamicDefault {
    Bool(bool),
    Int(i64),
    Float(f64),
    Str(&'static str),
}

impl DynamicDefault {
    /// `.spxs` type tag for this default.
    pub fn type_tag(self) -> &'static str {
        match self {
            DynamicDefault::Bool(_) => "b",
            DynamicDefault::Int(_) => "i",
            DynamicDefault::Float(_) => "f",
            DynamicDefault::Str(_) => "s",
        }
    }

    pub fn as_json(self) -> serde_json::Value {
        match self {
            DynamicDefault::Bool(value) => serde_json::Value::Bool(value),
            DynamicDefault::Int(value) => serde_json::Value::from(value),
            DynamicDefault::Float(value) => serde_json::json!(value),
            DynamicDefault::Str(value) => serde_json::Value::String(value.to_string()),
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum DynamicKind {
    None,
    DspCore,
    EffectChainCore,
    PluginVolume,
    VgmChipCore,
    ChannelScopeVisible,
}

impl DynamicKind {
    pub fn from_tag(tag: &str) -> DynamicKind {
        match tag {
            "dsp_core" => DynamicKind::DspCore,
            "effect_chain_core" => DynamicKind::EffectChainCore,
            "plugin_volume" => DynamicKind::PluginVolume,
            "vgm_chip_core" => DynamicKind::VgmChipCore,
            "channel_scope_visible" => DynamicKind::ChannelScopeVisible,
            _ => DynamicKind::None,
        }
    }
}

/// Dynamic key token of a channel-scope text visibility key.
pub fn channel_scope_visible_token(key: &str) -> Option<&str> {
    let rest = key.strip_prefix(CHANNEL_SCOPE_TEXT_VISIBLE_PREFIX)?;
    let suffix = CHANNEL_SCOPE_ELEMENT_TOKENS
        .iter()
        .find(|token| rest.ends_with(&format!("_{token}")))?;
    let token = rest.strip_suffix(&format!("_{suffix}"))?;
    if token.is_empty() {
        None
    } else {
        Some(token)
    }
}

/// Dynamic key descriptor: `(tag, default, onlyWhenSet)`.
///
/// `tag` matches the `.spxs` value tag (`b`/`i`/`f`/`s`); `default` is the
/// default value the exporting platform would compare against.
pub fn dynamic_key(key: &str) -> Option<(&'static str, DynamicDefault, bool)> {
    use DynamicDefault::{Bool, Float, Int, Str};

    if let Some(rest) = key.strip_prefix(DSP_CORE_PREFIX) {
        if let Some(suffix) = DSP_CORE_BOOL_SUFFIXES
            .iter()
            .find(|suffix| rest.ends_with(&format!("_{suffix}")))
        {
            if !rest.strip_suffix(&format!("_{suffix}")).unwrap_or("").is_empty() {
                return Some(("b", Bool(false), true));
            }
        }
        if let Some(suffix) = DSP_CORE_INT_SUFFIXES
            .iter()
            .find(|suffix| rest.ends_with(&format!("_{suffix}")))
        {
            if !rest.strip_suffix(&format!("_{suffix}")).unwrap_or("").is_empty() {
                return Some(("i", Int(0), true));
            }
        }
        return None;
    }
    if let Some(token) = key.strip_prefix(EFFECT_CHAIN_CORE_PREFIX) {
        return if token.is_empty() {
            None
        } else {
            Some(("s", Str(""), true))
        };
    }
    if key.starts_with(PLUGIN_VOLUME_PREFIX) && key.ends_with(PLUGIN_VOLUME_SUFFIX) {
        let name = key
            .strip_prefix(PLUGIN_VOLUME_PREFIX)
            .and_then(|rest| rest.strip_suffix(PLUGIN_VOLUME_SUFFIX));
        return match name {
            Some(name) if !name.is_empty() => Some(("f", Float(0.0), true)),
            _ => None,
        };
    }
    if let Some(chip) = key.strip_prefix(VGM_CHIP_CORE_PREFIX) {
        return if chip.is_empty() {
            None
        } else {
            Some(("i", Int(-1), true))
        };
    }
    if channel_scope_visible_token(key).is_some() {
        return Some(("b", Bool(false), true));
    }
    None
}

fn is_dsp_core_key(key: &str) -> bool {
    let Some(rest) = key.strip_prefix(DSP_CORE_PREFIX) else {
        return false;
    };
    if rest.is_empty() {
        return false;
    }
    DSP_CORE_BOOL_SUFFIXES
        .iter()
        .chain(DSP_CORE_INT_SUFFIXES.iter())
        .any(|suffix| rest.ends_with(&format!("_{suffix}")))
}

/// Preference keys removed by the "clear all audio parameters" action, given
/// the currently registered core names plus every key present in the store.
pub fn audio_reset_keys(cores: &[String], all_keys: &[String]) -> Vec<String> {
    let mut keys: Vec<String> = Vec::new();
    let mut push = |key: String| {
        if !keys.contains(&key) {
            keys.push(key);
        }
    };

    for core in cores {
        push(format!("{EFFECT_CHAIN_CORE_PREFIX}{core}"));
        for suffix in DSP_CORE_BOOL_SUFFIXES
            .iter()
            .chain(DSP_CORE_INT_SUFFIXES.iter())
        {
            push(format!("{DSP_CORE_PREFIX}{core}_{suffix}"));
        }
    }
    for key in all_keys {
        if key.starts_with(EFFECT_CHAIN_CORE_PREFIX) || is_dsp_core_key(key) {
            push(key.clone());
        }
    }
    keys
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dynamic_keys_cover_every_known_family() {
        assert_eq!(
            dynamic_key("audio_dsp_core_Furnace_bass_enabled"),
            Some(("b", DynamicDefault::Bool(false), true))
        );
        assert_eq!(
            dynamic_key("audio_dsp_core_Furnace_reverb_preset"),
            Some(("i", DynamicDefault::Int(0), true))
        );
        assert_eq!(
            dynamic_key("audio_effect_chain_core_LibOpenMPT"),
            Some(("s", DynamicDefault::Str(""), true))
        );
        assert_eq!(
            dynamic_key("decoder_LibOpenMPT_plugin_volume_db"),
            Some(("f", DynamicDefault::Float(0.0), true))
        );
        assert_eq!(
            dynamic_key("vgmplay_chip_core_YM2612"),
            Some(("i", DynamicDefault::Int(-1), true))
        );
        assert_eq!(
            dynamic_key("visualization_channel_scope_text_visible_openmpt_volume"),
            Some(("b", DynamicDefault::Bool(false), true))
        );
    }

    #[test]
    fn dynamic_keys_reject_unknown_or_empty_tokens() {
        assert_eq!(dynamic_key("theme_mode"), None);
        assert_eq!(dynamic_key("audio_dsp_core_bass_enabled"), None);
        assert_eq!(dynamic_key("audio_effect_chain_core_"), None);
        assert_eq!(dynamic_key("decoder_plugin_volume_db"), None);
        assert_eq!(dynamic_key("vgmplay_chip_core_"), None);
        assert_eq!(dynamic_key("visualization_channel_scope_text_visible_"), None);
    }

    #[test]
    fn channel_scope_token_requires_a_known_element() {
        assert_eq!(
            channel_scope_visible_token("visualization_channel_scope_text_visible_openmpt_chip"),
            Some("openmpt")
        );
        assert_eq!(
            channel_scope_visible_token("visualization_channel_scope_text_visible_openmpt_ghost"),
            None
        );
    }

    #[test]
    fn audio_reset_covers_cores_and_stray_keys() {
        let cores = vec!["Furnace".to_string()];
        let all = vec![
            "audio_effect_chain".to_string(),
            "audio_dsp_core_OldCore_bass_depth".to_string(),
            "theme_mode".to_string(),
        ];
        let keys = audio_reset_keys(&cores, &all);
        assert!(keys.contains(&"audio_effect_chain_core_Furnace".to_string()));
        assert!(keys.contains(&"audio_dsp_core_Furnace_bass_enabled".to_string()));
        assert!(keys.contains(&"audio_dsp_core_OldCore_bass_depth".to_string()));
        assert!(!keys.contains(&"audio_effect_chain".to_string()));
        assert!(!keys.contains(&"theme_mode".to_string()));
        let unique: std::collections::BTreeSet<&String> = keys.iter().collect();
        assert_eq!(unique.len(), keys.len());
    }
}
