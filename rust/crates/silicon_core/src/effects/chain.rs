//! Effect chain document: node options, nodes, JSON encode/decode and the
//! legacy DSP synthesis path.

use serde_json::{json, Map, Value};

use super::descriptors::{default_params_for, find_descriptor, normalize_params, EffectDescriptor, EffectParamType};
use super::dsp::DspSettings;
use super::{
    EFFECT_CHAIN_NODE_LIMIT, EFFECT_CHAIN_SCHEMA_VERSION, EFFECT_NODE_OPENMPT_BASS,
    EFFECT_NODE_OPENMPT_BITCRUSH, EFFECT_NODE_OPENMPT_REVERB, EFFECT_NODE_OPENMPT_SURROUND,
};

/// Legacy OpenMPT nodes keep their historical relative order.
pub const OPENMPT_LEGACY_ORDER: [&str; 4] = [
    EFFECT_NODE_OPENMPT_BASS,
    EFFECT_NODE_OPENMPT_SURROUND,
    EFFECT_NODE_OPENMPT_REVERB,
    EFFECT_NODE_OPENMPT_BITCRUSH,
];

#[derive(Debug, Clone, PartialEq)]
pub struct NodeOptions {
    pub mono: bool,
    pub gain_db: f32,
}

impl Default for NodeOptions {
    fn default() -> Self {
        NodeOptions {
            mono: false,
            gain_db: 0.0,
        }
    }
}

#[derive(Debug, Clone, PartialEq)]
pub struct EffectNode {
    pub id: String,
    pub enabled: bool,
    pub options: NodeOptions,
    pub params: Map<String, Value>,
}

#[derive(Debug, Clone, PartialEq, Default)]
pub struct EffectChain {
    pub input: NodeOptions,
    pub master: NodeOptions,
    pub nodes: Vec<EffectNode>,
}

impl EffectChain {
    pub fn find_node(&self, id: &str) -> Option<&EffectNode> {
        self.nodes.iter().find(|n| n.id == id)
    }

    pub fn is_node_active(&self, id: &str) -> bool {
        self.nodes.iter().any(|n| n.id == id && n.enabled)
    }

    pub fn with_master_mono(&self, mono: bool) -> EffectChain {
        let mut out = self.clone();
        out.master.mono = mono;
        out
    }

    pub fn with_master_gain_db(&self, gain_db: f32) -> EffectChain {
        let mut out = self.clone();
        out.master.gain_db = gain_db.clamp(-24.0, 24.0);
        out
    }

    pub fn with_input_mono(&self, mono: bool) -> EffectChain {
        let mut out = self.clone();
        out.input.mono = mono;
        out
    }

    pub fn with_input_gain_db(&self, gain_db: f32) -> EffectChain {
        let mut out = self.clone();
        out.input.gain_db = gain_db.clamp(-24.0, 24.0);
        out
    }

    pub fn add_node(&self, id: &str, descriptors: &[EffectDescriptor]) -> EffectChain {
        let Some(descriptor) = find_descriptor(id, descriptors) else {
            return self.clone();
        };
        let mut out = self.clone();
        out.nodes.push(EffectNode {
            id: descriptor.id.clone(),
            enabled: true,
            options: NodeOptions::default(),
            params: default_params_for(&descriptor),
        });
        out
    }

    pub fn remove_node_at(&self, index: usize) -> EffectChain {
        if index >= self.nodes.len() {
            return self.clone();
        }
        let mut out = self.clone();
        out.nodes.remove(index);
        out
    }

    pub fn move_node(&self, from_index: usize, to_index: usize) -> EffectChain {
        if from_index >= self.nodes.len()
            || to_index >= self.nodes.len()
            || from_index == to_index
        {
            return self.clone();
        }
        let mut out = self.clone();
        let item = out.nodes.remove(from_index);
        out.nodes.insert(to_index, item);
        out
    }

    pub fn set_node_enabled_at(&self, index: usize, enabled: bool) -> EffectChain {
        let Some(current) = self.nodes.get(index) else {
            return self.clone();
        };
        if current.enabled == enabled {
            return self.clone();
        }
        let mut out = self.clone();
        out.nodes[index].enabled = enabled;
        out
    }

    pub fn set_node_mono_at(&self, index: usize, mono: bool) -> EffectChain {
        let Some(current) = self.nodes.get(index) else {
            return self.clone();
        };
        if current.options.mono == mono {
            return self.clone();
        }
        let mut out = self.clone();
        out.nodes[index].options.mono = mono;
        out
    }

    /// Set one knob. Picking an option of an option-bearing param also writes
    /// every knob value that option stands for; hand-tuning a sibling knob
    /// flips the option selector to its "Custom" slot.
    pub fn set_node_param_at(
        &self,
        index: usize,
        param_id: &str,
        value: f32,
        descriptors: &[EffectDescriptor],
    ) -> EffectChain {
        let Some(current) = self.nodes.get(index) else {
            return self.clone();
        };
        let Some(descriptor) = find_descriptor(&current.id, descriptors) else {
            return self.clone();
        };
        let mut merged = current.params.clone();
        merged.insert(param_id.to_string(), Value::from(value as f64));
        let changed_param = descriptor.params.iter().find(|p| p.id == param_id);
        let option_param = descriptor
            .params
            .iter()
            .find(|p| !p.option_values.is_empty());
        if let Some(param) = changed_param.filter(|p| !p.option_values.is_empty()) {
            let index = value.round() as i64;
            if index >= 0 {
                if let Some(entries) = param.option_values.get(index as usize) {
                    for (id, option_value) in entries {
                        merged.insert(id.clone(), Value::from(*option_value as f64));
                    }
                }
            }
        } else if let Some(option) = option_param {
            merged.insert(
                option.id.clone(),
                Value::from(option.option_values.len() as f64),
            );
        }
        let normalized = normalize_params(&descriptor, &merged);
        if current.params == normalized {
            return self.clone();
        }
        let mut out = self.clone();
        out.nodes[index].params = normalized;
        out
    }

    /// Insert/update/remove a legacy OpenMPT node while keeping the historical
    /// OpenMPT relative order.
    pub fn with_legacy_node_state(
        &self,
        id: &str,
        enabled: bool,
        params: &Map<String, Value>,
    ) -> EffectChain {
        let Some(spec) = find_descriptor(id, &[]) else {
            return self.clone();
        };
        let normalized = normalize_params(&spec, params);
        if let Some(existing) = self.nodes.iter().position(|n| n.id == id) {
            let mut out = self.clone();
            if !enabled {
                out.nodes.remove(existing);
            } else {
                out.nodes[existing].enabled = true;
                out.nodes[existing].params = normalized;
            }
            return out;
        }
        if !enabled {
            return self.clone();
        }
        let target_rank = OPENMPT_LEGACY_ORDER.iter().position(|&n| n == id);
        let mut out = self.clone();
        let insert_at = match target_rank {
            Some(rank) => out
                .nodes
                .iter()
                .position(|existing| {
                    OPENMPT_LEGACY_ORDER
                        .iter()
                        .position(|&n| n == existing.id)
                        .map(|r| r > rank)
                        .unwrap_or(false)
                })
                .unwrap_or(out.nodes.len()),
            None => out.nodes.len(),
        };
        out.nodes.insert(
            insert_at,
            EffectNode {
                id: id.to_string(),
                enabled: true,
                options: NodeOptions::default(),
                params: normalized,
            },
        );
        out
    }

    pub fn without_openmpt_nodes(&self) -> EffectChain {
        let mut out = self.clone();
        out.nodes
            .retain(|n| !OPENMPT_LEGACY_ORDER.contains(&n.id.as_str()));
        out
    }

    pub fn to_json(&self) -> String {
        let mut root = Map::new();
        root.insert(
            "version".to_string(),
            Value::from(EFFECT_CHAIN_SCHEMA_VERSION),
        );
        root.insert("input".to_string(), serialize_options(&self.input));
        root.insert("master".to_string(), serialize_options(&self.master));
        let known = super::descriptors::default_descriptors();
        let mut nodes = Vec::new();
        for node in &self.nodes {
            let Some(schema) = known.iter().find(|d| d.id == node.id) else {
                continue;
            };
            let normalized = normalize_params(schema, &node.params);
            let mut params = Map::new();
            for spec in &schema.params {
                let value = normalized
                    .get(&spec.id)
                    .and_then(Value::as_f64)
                    .unwrap_or(spec.default_value as f64) as f32;
                if spec.is_integer() {
                    params.insert(spec.id.clone(), Value::from(value.round() as i64));
                } else {
                    params.insert(spec.id.clone(), Value::from(value as f64));
                }
            }
            let mut obj = Map::new();
            obj.insert("id".to_string(), Value::String(node.id.clone()));
            obj.insert("enabled".to_string(), Value::Bool(node.enabled));
            obj.insert(
                "options".to_string(),
                json!({"mono": node.options.mono}),
            );
            obj.insert("params".to_string(), Value::Object(params));
            nodes.push(Value::Object(obj));
        }
        root.insert("nodes".to_string(), Value::Array(nodes));
        Value::Object(root).to_string()
    }

    pub fn from_json(json_text: Option<&str>) -> EffectChain {
        let Some(text) = json_text else {
            return EffectChain::default();
        };
        if text.trim().is_empty() {
            return EffectChain::default();
        }
        let Ok(root) = serde_json::from_str::<Value>(text) else {
            return EffectChain::default();
        };
        let Some(root_obj) = root.as_object() else {
            return EffectChain::default();
        };
        if let Some(raw_version) = root_obj.get("version") {
            let version = match raw_version {
                Value::Number(n) => {
                    let Some(d) = n.as_f64() else {
                        return EffectChain::default();
                    };
                    if !d.is_finite() || d != d.trunc() {
                        return EffectChain::default();
                    }
                    d as i64
                }
                _ => return EffectChain::default(),
            };
            if version != EFFECT_CHAIN_SCHEMA_VERSION {
                return EffectChain::default();
            }
        }
        let input = parse_options(root_obj.get("input"));
        let master = parse_options(root_obj.get("master"));
        let defaults = super::descriptors::default_descriptors();
        let mut nodes = Vec::new();
        if let Some(array) = root_obj.get("nodes").and_then(Value::as_array) {
            for node_val in array.iter().take(EFFECT_CHAIN_NODE_LIMIT) {
                let Some(node_obj) = node_val.as_object() else {
                    continue;
                };
                let id = node_obj
                    .get("id")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .to_string();
                if id.is_empty() {
                    continue;
                }
                let Some(schema) = defaults.iter().find(|d| d.id == id) else {
                    continue;
                };
                let enabled = match node_obj.get("enabled") {
                    Some(Value::Bool(b)) => *b,
                    _ => true,
                };
                let options = parse_options(node_obj.get("options"));
                let mut raw_params = Map::new();
                if let Some(params_obj) = node_obj.get("params").and_then(Value::as_object) {
                    for spec in &schema.params {
                        let Some(raw_val) = params_obj.get(&spec.id) else {
                            continue;
                        };
                        match raw_val {
                            Value::Number(n) => {
                                if let Some(f) = n.as_f64().map(|v| v as f32).filter(|v| v.is_finite()) {
                                    raw_params.insert(spec.id.clone(), Value::from(f as f64));
                                }
                            }
                            Value::Bool(b) => {
                                raw_params.insert(
                                    spec.id.clone(),
                                    Value::from(if *b { 1.0 } else { 0.0 }),
                                );
                            }
                            _ => {}
                        }
                    }
                }
                nodes.push(EffectNode {
                    id: schema.id.clone(),
                    enabled,
                    options,
                    params: normalize_params(schema, &raw_params),
                });
            }
        }
        EffectChain {
            input,
            master,
            nodes,
        }
    }
}

fn serialize_options(options: &NodeOptions) -> Value {
    let mut obj = Map::new();
    obj.insert("mono".to_string(), Value::Bool(options.mono));
    if options.gain_db.is_finite() && options.gain_db.abs() >= 1e-4 {
        obj.insert(
            "gainDb".to_string(),
            Value::from(options.gain_db.clamp(-24.0, 24.0) as f64),
        );
    }
    Value::Object(obj)
}

fn parse_options(value: Option<&Value>) -> NodeOptions {
    let Some(obj) = value.and_then(Value::as_object) else {
        return NodeOptions::default();
    };
    let mono = match obj.get("mono") {
        Some(Value::Bool(b)) => *b,
        _ => false,
    };
    let gain_db = match obj.get("gainDb") {
        Some(Value::Number(n)) => n
            .as_f64()
            .map(|v| v as f32)
            .filter(|v| v.is_finite())
            .map(|v| v.clamp(-24.0, 24.0))
            .unwrap_or(0.0),
        _ => 0.0,
    };
    NodeOptions { mono, gain_db }
}

/// Synthesize an effect chain from the legacy DSP toggles/knobs.
pub fn synthesize_chain_from_legacy(settings: &DspSettings, force_mono: bool) -> EffectChain {
    let mut chain = EffectChain {
        master: NodeOptions {
            mono: force_mono,
            gain_db: 0.0,
        },
        ..EffectChain::default()
    };
    if settings.bass_enabled {
        let mut params = Map::new();
        params.insert("depth".to_string(), json!(settings.bass_depth.clamp(0, 4)));
        params.insert("range".to_string(), json!(settings.bass_range.clamp(0, 4)));
        chain = chain.with_legacy_node_state(EFFECT_NODE_OPENMPT_BASS, true, &params);
    }
    if settings.surround_enabled {
        let mut params = Map::new();
        params.insert(
            "depth".to_string(),
            json!(settings.surround_depth.clamp(1, 16)),
        );
        params.insert(
            "delayMs".to_string(),
            json!(super::dsp::normalize_surround_delay_ms(settings.surround_delay_ms)),
        );
        chain = chain.with_legacy_node_state(EFFECT_NODE_OPENMPT_SURROUND, true, &params);
    }
    if settings.reverb_enabled {
        let mut params = Map::new();
        params.insert(
            "depth".to_string(),
            json!(settings.reverb_depth.clamp(1, 16)),
        );
        params.insert(
            "preset".to_string(),
            json!(settings.reverb_preset.clamp(0, 28)),
        );
        chain = chain.with_legacy_node_state(EFFECT_NODE_OPENMPT_REVERB, true, &params);
    }
    if settings.bitcrush_enabled {
        let mut params = Map::new();
        params.insert(
            "bits".to_string(),
            json!(settings.bitcrush_bits.clamp(1, 24)),
        );
        chain = chain.with_legacy_node_state(EFFECT_NODE_OPENMPT_BITCRUSH, true, &params);
    }
    chain
}

/// `set_node_param_at` uses `EffectParamType` only through descriptors; keep
/// the import used for clarity of the param-type filter above.
#[allow(dead_code)]
fn _param_type_is_float(kind: EffectParamType) -> bool {
    kind == EffectParamType::Float
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::Value;

    fn params(pairs: &[(&str, f64)]) -> Map<String, Value> {
        pairs
            .iter()
            .map(|(k, v)| (k.to_string(), Value::from(*v)))
            .collect()
    }

    #[test]
    fn json_handles_defaults_drops_and_invalid_schemas() {
        assert_eq!(EffectChain::from_json(None), EffectChain::default());
        assert_eq!(EffectChain::from_json(Some("")), EffectChain::default());
        assert_eq!(EffectChain::from_json(Some("not-json")), EffectChain::default());
        assert_eq!(
            EffectChain::from_json(Some(r#"{"version":2,"nodes":[{"id":"gain"}]}"#)),
            EffectChain::default()
        );
        assert_eq!(
            EffectChain::from_json(Some(r#"{"version":0,"nodes":[{"id":"gain"}]}"#)),
            EffectChain::default()
        );

        let messy = r#"
            {
              "extraTop": [1, 2, {"nested": true}],
              "master": { "mono": true, "futureFlag": 99 },
              "nodes": [
                { "id": "unknown.future_fx", "enabled": true, "params": { "foo": 1 } },
                { "id": "openmpt.surround", "options": { "mono": true, "unknownOpt": "x" }, "params": { "delayMs": 18, "bogus": 42 } },
                { "id": "gain", "enabled": false, "params": {} }
              ]
            }
        "#;
        let parsed = EffectChain::from_json(Some(messy));
        assert!(!parsed.input.mono);
        assert!(parsed.master.mono);
        assert_eq!(parsed.nodes.len(), 2);
        assert_eq!(parsed.nodes[0].id, EFFECT_NODE_OPENMPT_SURROUND);
        assert!(parsed.nodes[0].enabled);
        assert!(parsed.nodes[0].options.mono);
        assert_eq!(parsed.nodes[0].params["depth"].as_f64().unwrap(), 8.0);
        assert_eq!(parsed.nodes[0].params["delayMs"].as_f64().unwrap(), 20.0);
        assert!(!parsed.nodes[0].params.contains_key("bogus"));
        assert_eq!(parsed.nodes[1].id, "gain");
        assert!(!parsed.nodes[1].enabled);
        assert_eq!(parsed.nodes[1].params["gainDb"].as_f64().unwrap(), 0.0);

        let round_tripped = EffectChain::from_json(Some(&parsed.to_json()));
        assert_eq!(parsed, round_tripped);
    }

    #[test]
    fn option_selection_writes_sibling_knobs_and_custom_marks_selector() {
        let descriptors = super::super::descriptors::default_descriptors();
        let chain = EffectChain::default().add_node(super::super::EFFECT_NODE_CHIPGOODIZER, &descriptors);
        assert_eq!(chain.nodes.len(), 1);
        let chain = chain.set_node_param_at(0, "preset", 1.0, &descriptors);
        // Safe preset sets ceiling -6.2.
        assert!((chain.nodes[0].params["ceiling"].as_f64().unwrap() + 6.2).abs() < 1e-3);
        let chain = chain.set_node_param_at(0, "ceiling", -3.0, &descriptors);
        assert_eq!(
            chain.nodes[0].params["preset"].as_f64().unwrap(),
            4.0,
            "hand-tuned knob marks the option selector custom"
        );
    }

    #[test]
    fn legacy_synthesis_keeps_node_order_and_flags() {
        let settings = DspSettings {
            bass_enabled: true,
            bass_depth: 4,
            bass_range: 1,
            surround_enabled: false,
            surround_depth: 8,
            surround_delay_ms: 20,
            reverb_enabled: true,
            reverb_depth: 12,
            reverb_preset: 5,
            bitcrush_enabled: false,
            bitcrush_bits: 16,
        };
        let chain = synthesize_chain_from_legacy(&settings, true);
        assert!(chain.master.mono);
        let ids: Vec<&str> = chain.nodes.iter().map(|n| n.id.as_str()).collect();
        assert_eq!(ids, vec![EFFECT_NODE_OPENMPT_BASS, EFFECT_NODE_OPENMPT_REVERB]);
        assert_eq!(chain.nodes[0].params["depth"].as_f64().unwrap(), 4.0);
        assert_eq!(chain.nodes[1].params["preset"].as_f64().unwrap(), 5.0);
        assert!(chain.is_node_active(EFFECT_NODE_OPENMPT_BASS));
        assert!(!chain.is_node_active(EFFECT_NODE_OPENMPT_SURROUND));
    }

    #[test]
    fn node_edits_and_legacy_state_transitions() {
        let mut chain = EffectChain::default();
        chain = chain.with_legacy_node_state(
            EFFECT_NODE_OPENMPT_REVERB,
            true,
            &params(&[("depth", 10.0), ("preset", 3.0)]),
        );
        chain = chain.with_legacy_node_state(
            EFFECT_NODE_OPENMPT_BASS,
            true,
            &params(&[("depth", 1.0), ("range", 2.0)]),
        );
        let ids: Vec<&str> = chain.nodes.iter().map(|n| n.id.as_str()).collect();
        assert_eq!(ids, vec![EFFECT_NODE_OPENMPT_BASS, EFFECT_NODE_OPENMPT_REVERB]);
        let chain = chain.set_node_enabled_at(0, false);
        assert!(!chain.nodes[0].enabled);
        let chain = chain.move_node(0, 1);
        assert_eq!(chain.nodes[0].id, EFFECT_NODE_OPENMPT_REVERB);
        let chain = chain.remove_node_at(1);
        assert_eq!(chain.nodes.len(), 1);
        let chain = chain.without_openmpt_nodes();
        assert!(chain.nodes.is_empty());
    }
}
