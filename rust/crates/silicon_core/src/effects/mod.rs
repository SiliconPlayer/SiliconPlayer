//! Effect-chain, DSP preset and spatializer models.

pub mod chain;
pub mod descriptors;
pub mod dsp;
pub mod spatializer;

pub use chain::{
    synthesize_chain_from_legacy, EffectChain, EffectNode, NodeOptions, OPENMPT_LEGACY_ORDER,
};
pub use descriptors::{
    default_params_for, find_descriptor, normalize_params, parse_descriptors_json,
    chipgoodizer_preset_values, default_descriptors, EffectDescriptor, EffectParamDescriptor,
    EffectParamType,
};
pub use dsp::{
    normalize_bass_depth, normalize_bass_range, normalize_surround_delay_ms,
    resolve_effective_dsp, DspSettings,
};
pub use spatializer::SpatializerConfig;

pub const EFFECT_NODE_CHIPGOODIZER: &str = "chipgoodizer";
pub const EFFECT_NODE_OPENMPT_BASS: &str = "openmpt.bass";
pub const EFFECT_NODE_OPENMPT_SURROUND: &str = "openmpt.surround";
pub const EFFECT_NODE_OPENMPT_REVERB: &str = "openmpt.reverb";
pub const EFFECT_NODE_OPENMPT_BITCRUSH: &str = "openmpt.bitcrush";
pub const EFFECT_NODE_GAIN: &str = "gain";

/// Chain document version; anything else is rejected on read.
pub const EFFECT_CHAIN_SCHEMA_VERSION: i64 = 1;
/// Hard cap on nodes read from a stored chain.
pub const EFFECT_CHAIN_NODE_LIMIT: usize = 64;
