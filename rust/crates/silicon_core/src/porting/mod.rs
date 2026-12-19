//! Settings export/import (`.spxs`): wire format, catalog-driven export and
//! import engine, per-core dynamic keys and the audio reset key families.

pub mod document;
pub mod engine;
pub mod keys;

pub use document::{
    iterate_entries, read_meta, write_file, PortingFileMeta, PrefType, RawValue,
    SETTINGS_PORTING_CONFIG_VERSION, SETTINGS_PORTING_FORMAT_ID,
};
pub use engine::{
    apply_import, build_export, prepare_import, PortingEnv, PortingSelection, SkippedItem,
};
pub use keys::{
    audio_reset_keys, channel_scope_visible_token, dynamic_key, DynamicDefault, DynamicKind,
    CHANNEL_SCOPE_TEXT_VISIBLE_PREFIX, DSP_CORE_BOOL_SUFFIXES, DSP_CORE_INT_SUFFIXES,
    DSP_CORE_PREFIX, EFFECT_CHAIN_CORE_PREFIX, PLUGIN_VOLUME_PREFIX, PLUGIN_VOLUME_SUFFIX,
    VGM_CHIP_CORE_PREFIX,
};
