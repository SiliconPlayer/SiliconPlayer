//! Effect descriptors: the engine's schema table with offline fallbacks.

use serde_json::{json, Map, Value};

use super::{
    EFFECT_NODE_CHIPGOODIZER, EFFECT_NODE_GAIN, EFFECT_NODE_OPENMPT_BASS,
    EFFECT_NODE_OPENMPT_BITCRUSH, EFFECT_NODE_OPENMPT_REVERB, EFFECT_NODE_OPENMPT_SURROUND,
};

// Defaults mirror AppDefaults.AudioProcessing.Dsp.
const DSP_BASS_DEPTH: i32 = 2;
const DSP_BASS_RANGE: i32 = 2;
const DSP_SURROUND_DEPTH: i32 = 8;
const DSP_SURROUND_DELAY_MS: i32 = 20;
const DSP_REVERB_DEPTH: i32 = 8;
const DSP_REVERB_PRESET: i32 = 0;
const DSP_BITCRUSH_BITS: i32 = 16;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum EffectParamType {
    Bool,
    Int,
    Float,
    Enum,
}

impl EffectParamType {
    pub fn from_json_key(raw: &str) -> Self {
        match raw.trim().to_ascii_lowercase().as_str() {
            "bool" => EffectParamType::Bool,
            "int" => EffectParamType::Int,
            "enum" => EffectParamType::Enum,
            _ => EffectParamType::Float,
        }
    }

    pub fn json_key(self) -> &'static str {
        match self {
            EffectParamType::Bool => "bool",
            EffectParamType::Int => "int",
            EffectParamType::Float => "float",
            EffectParamType::Enum => "enum",
        }
    }
}

#[derive(Debug, Clone, PartialEq)]
pub struct EffectParamDescriptor {
    pub id: String,
    pub label: String,
    pub kind: EffectParamType,
    pub min_value: f32,
    pub max_value: f32,
    pub default_value: f32,
    pub step: f32,
    pub enum_count: usize,
    pub option_values: Vec<Vec<(String, f32)>>,
}

impl EffectParamDescriptor {
    pub fn is_integer(&self) -> bool {
        matches!(
            self.kind,
            EffectParamType::Int | EffectParamType::Enum | EffectParamType::Bool
        )
    }
}

#[derive(Debug, Clone, PartialEq)]
pub struct EffectDescriptor {
    pub id: String,
    pub display_name: String,
    pub schema_version: i32,
    pub supports_dry_wet: bool,
    pub params: Vec<EffectParamDescriptor>,
}

fn float_param(
    id: &str,
    label: &str,
    min: f32,
    max: f32,
    default: f32,
    step: f32,
) -> EffectParamDescriptor {
    EffectParamDescriptor {
        id: id.to_string(),
        label: label.to_string(),
        kind: EffectParamType::Float,
        min_value: min,
        max_value: max,
        default_value: default,
        step,
        enum_count: 0,
        option_values: Vec::new(),
    }
}

fn int_param(
    id: &str,
    label: &str,
    min: f32,
    max: f32,
    default: f32,
    step: f32,
) -> EffectParamDescriptor {
    EffectParamDescriptor {
        id: id.to_string(),
        label: label.to_string(),
        kind: EffectParamType::Int,
        min_value: min,
        max_value: max,
        default_value: default,
        step,
        enum_count: 0,
        option_values: Vec::new(),
    }
}

/// Fallback preset values mirroring the engine's own preset table.
pub fn chipgoodizer_preset_values() -> Vec<Vec<(String, f32)>> {
    let row = |pairs: &[(&str, f32)]| -> Vec<(String, f32)> {
        pairs.iter().map(|(k, v)| (k.to_string(), *v)).collect()
    };
    vec![
        // Commercial
        row(&[
            ("amount", 0.85),
            ("rubber", 0.85),
            ("punch", 0.85),
            ("air", 0.70),
            ("deharsh", 0.50),
            ("warmth", 1.0),
            ("width", 0.60),
            ("ambience", 0.10),
            ("drive", 0.0),
            ("ceiling", -1.2),
            ("xoverLow", 220.0),
            ("xoverHigh", 3800.0),
            ("phaseRotation", 1.0),
        ]),
        // Safe
        row(&[
            ("amount", 0.85),
            ("rubber", 0.85),
            ("punch", 0.85),
            ("air", 0.70),
            ("deharsh", 0.50),
            ("warmth", 1.0),
            ("width", 0.60),
            ("ambience", 0.10),
            ("drive", 0.0),
            ("ceiling", -6.2),
            ("xoverLow", 220.0),
            ("xoverHigh", 3800.0),
            ("phaseRotation", 1.0),
        ]),
        // Warm Chiptune
        row(&[
            ("amount", 0.85),
            ("rubber", 0.90),
            ("punch", 0.70),
            ("air", 0.50),
            ("deharsh", 0.60),
            ("warmth", 1.0),
            ("width", 0.50),
            ("ambience", 0.12),
            ("drive", 0.0),
            ("ceiling", -1.5),
            ("xoverLow", 220.0),
            ("xoverHigh", 3800.0),
            ("phaseRotation", 1.0),
        ]),
        // Punchy Club
        row(&[
            ("amount", 0.95),
            ("rubber", 0.90),
            ("punch", 1.0),
            ("air", 0.85),
            ("deharsh", 0.40),
            ("warmth", 0.88),
            ("width", 0.75),
            ("ambience", 0.15),
            ("drive", 0.5),
            ("ceiling", -1.0),
            ("xoverLow", 220.0),
            ("xoverHigh", 3800.0),
            ("phaseRotation", 1.0),
        ]),
    ]
}

pub fn default_descriptors() -> Vec<EffectDescriptor> {
    let presets = chipgoodizer_preset_values();
    let chipgoodizer = EffectDescriptor {
        id: EFFECT_NODE_CHIPGOODIZER.to_string(),
        display_name: "Chipgoodizer".to_string(),
        schema_version: 1,
        supports_dry_wet: false,
        params: vec![
            EffectParamDescriptor {
                id: "preset".to_string(),
                label: "Preset".to_string(),
                kind: EffectParamType::Enum,
                min_value: 0.0,
                // One extra option past the presets: "Custom".
                max_value: presets.len() as f32,
                default_value: 3.0,
                step: 1.0,
                enum_count: presets.len() + 1,
                option_values: presets,
            },
            float_param("amount", "Blend", 0.0, 1.0, 0.95, 0.1),
            float_param("rubber", "Rubber", 0.0, 1.0, 0.90, 0.1),
            float_param("punch", "Punch", 0.0, 1.0, 1.0, 0.1),
            float_param("air", "Air", 0.0, 1.0, 0.85, 0.1),
            float_param("deharsh", "De-Harsh", 0.0, 1.0, 0.40, 0.1),
            float_param("warmth", "Warmth", 0.0, 1.0, 0.88, 0.1),
            float_param("width", "Width", 0.0, 1.0, 0.75, 0.1),
            float_param("ambience", "Ambience", 0.0, 0.30, 0.15, 0.1),
            float_param("drive", "Drive (dB)", -12.0, 12.0, 0.5, 0.1),
            float_param("ceiling", "Ceiling (dB)", -12.0, 0.0, -1.0, 0.1),
            float_param("xoverLow", "Low X-Over (Hz)", 120.0, 400.0, 220.0, 0.0),
            float_param("xoverHigh", "High X-Over (Hz)", 2500.0, 6000.0, 3800.0, 0.0),
            EffectParamDescriptor {
                id: "phaseRotation".to_string(),
                label: "Kick Phase Rotation".to_string(),
                kind: EffectParamType::Bool,
                min_value: 0.0,
                max_value: 1.0,
                default_value: 1.0,
                step: 0.0,
                enum_count: 0,
                option_values: Vec::new(),
            },
        ],
    };
    vec![
        chipgoodizer,
        EffectDescriptor {
            id: EFFECT_NODE_OPENMPT_BASS.to_string(),
            display_name: "OpenMPT Bass Expansion".to_string(),
            schema_version: 1,
            supports_dry_wet: false,
            params: vec![
                int_param("depth", "Depth", 0.0, 4.0, DSP_BASS_DEPTH as f32, 1.0),
                int_param("range", "Range", 0.0, 4.0, DSP_BASS_RANGE as f32, 1.0),
            ],
        },
        EffectDescriptor {
            id: EFFECT_NODE_OPENMPT_SURROUND.to_string(),
            display_name: "OpenMPT Surround".to_string(),
            schema_version: 1,
            supports_dry_wet: false,
            params: vec![
                int_param("depth", "Depth", 1.0, 16.0, DSP_SURROUND_DEPTH as f32, 1.0),
                int_param(
                    "delayMs",
                    "Delay (ms)",
                    5.0,
                    45.0,
                    DSP_SURROUND_DELAY_MS as f32,
                    5.0,
                ),
            ],
        },
        EffectDescriptor {
            id: EFFECT_NODE_OPENMPT_REVERB.to_string(),
            display_name: "OpenMPT Reverb".to_string(),
            schema_version: 1,
            supports_dry_wet: false,
            params: vec![
                int_param("depth", "Depth", 1.0, 16.0, DSP_REVERB_DEPTH as f32, 1.0),
                EffectParamDescriptor {
                    id: "preset".to_string(),
                    label: "Preset".to_string(),
                    kind: EffectParamType::Enum,
                    min_value: 0.0,
                    max_value: 28.0,
                    default_value: DSP_REVERB_PRESET as f32,
                    step: 1.0,
                    enum_count: 29,
                    option_values: Vec::new(),
                },
            ],
        },
        EffectDescriptor {
            id: EFFECT_NODE_OPENMPT_BITCRUSH.to_string(),
            display_name: "OpenMPT Bit Crush".to_string(),
            schema_version: 1,
            supports_dry_wet: false,
            params: vec![int_param(
                "bits",
                "Bit Depth",
                1.0,
                24.0,
                DSP_BITCRUSH_BITS as f32,
                1.0,
            )],
        },
        EffectDescriptor {
            id: EFFECT_NODE_GAIN.to_string(),
            display_name: "Gain".to_string(),
            schema_version: 1,
            supports_dry_wet: false,
            params: vec![float_param("gainDb", "Gain (dB)", -24.0, 24.0, 0.0, 0.0)],
        },
    ]
}

pub fn find_descriptor(id: &str, descriptors: &[EffectDescriptor]) -> Option<EffectDescriptor> {
    descriptors
        .iter()
        .find(|d| d.id == id)
        .cloned()
        .or_else(|| default_descriptors().into_iter().find(|d| d.id == id))
}

fn parse_option_values(array: Option<&serde_json::Value>) -> Vec<Vec<(String, f32)>> {
    let Some(value) = array else {
        return Vec::new();
    };
    let Some(items) = value.as_array() else {
        return Vec::new();
    };
    let mut out = Vec::with_capacity(items.len());
    for item in items {
        let Some(entries) = item.as_array() else {
            continue;
        };
        let mut values = Vec::with_capacity(entries.len());
        for entry in entries {
            let Some(obj) = entry.as_object() else {
                continue;
            };
            let id = obj
                .get("id")
                .and_then(Value::as_str)
                .unwrap_or("")
                .trim()
                .to_string();
            if id.is_empty() {
                continue;
            }
            if let Some(value) = obj.get("value").and_then(Value::as_f64) {
                let value = value as f32;
                if value.is_finite() {
                    values.push((id, value));
                }
            }
        }
        out.push(values);
    }
    out
}

pub fn parse_descriptors_json(json: Option<&str>) -> Vec<EffectDescriptor> {
    let Some(text) = json else {
        return Vec::new();
    };
    if text.trim().is_empty() {
        return Vec::new();
    }
    let Ok(value) = serde_json::from_str::<Value>(text) else {
        return Vec::new();
    };
    let Some(array) = value.as_array() else {
        return Vec::new();
    };
    let mut out = Vec::with_capacity(array.len());
    for item in array {
        let Some(obj) = item.as_object() else {
            continue;
        };
        let id = opt_string(obj, "id").trim().to_string();
        if id.is_empty() {
            continue;
        }
        let display_name = {
            let raw = opt_string(obj, "displayName").trim().to_string();
            if raw.is_empty() {
                id.clone()
            } else {
                raw
            }
        };
        let schema_version = opt_int(obj, "schemaVersion", 1).max(1) as i32;
        let supports_dry_wet = opt_bool(obj, "supportsDryWet", false);
        let mut params = Vec::new();
        if let Some(entries) = obj.get("params").and_then(Value::as_array) {
            for entry in entries {
                let Some(p_obj) = entry.as_object() else {
                    continue;
                };
                let p_id = opt_string(p_obj, "id").trim().to_string();
                if p_id.is_empty() {
                    continue;
                }
                let p_label = {
                    let raw = opt_string(p_obj, "label").trim().to_string();
                    if raw.is_empty() {
                        p_id.clone()
                    } else {
                        raw
                    }
                };
                let p_type = EffectParamType::from_json_key(&opt_string(p_obj, "type"));
                let min_val = opt_double(p_obj, "min", 0.0) as f32;
                let min_val = if min_val.is_finite() { min_val } else { 0.0 };
                let max_val = opt_double(p_obj, "max", 1.0) as f32;
                let max_val = if max_val.is_finite() { max_val } else { 1.0 };
                let def_val = opt_double(p_obj, "default", min_val as f64) as f32;
                let def_val = if def_val.is_finite() { def_val } else { min_val };
                let step_val = opt_double(p_obj, "step", 0.0) as f32;
                let step_val = if step_val.is_finite() && step_val >= 0.0 {
                    step_val
                } else {
                    0.0
                };
                let enum_count = opt_int(p_obj, "enumCount", 0).max(0) as usize;
                let option_values = parse_option_values(p_obj.get("optionValues"));
                params.push(EffectParamDescriptor {
                    id: p_id,
                    label: p_label,
                    kind: p_type,
                    min_value: min_val,
                    max_value: max_val,
                    default_value: def_val,
                    step: step_val,
                    enum_count,
                    option_values,
                });
            }
        }
        out.push(EffectDescriptor {
            id,
            display_name,
            schema_version,
            supports_dry_wet,
            params,
        });
    }
    out
}

pub fn descriptor_to_json(d: &EffectDescriptor) -> Value {
    let params: Vec<Value> = d
        .params
        .iter()
        .map(|p| {
            let option_values: Vec<Value> = p
                .option_values
                .iter()
                .map(|entries| {
                    Value::Array(
                        entries
                            .iter()
                            .map(|(id, value)| json!({"id": id, "value": *value as f64}))
                            .collect(),
                    )
                })
                .collect();
            let mut obj = Map::new();
            obj.insert("id".to_string(), Value::String(p.id.clone()));
            obj.insert("label".to_string(), Value::String(p.label.clone()));
            obj.insert(
                "type".to_string(),
                Value::String(p.kind.json_key().to_string()),
            );
            obj.insert("min".to_string(), json!(p.min_value as f64));
            obj.insert("max".to_string(), json!(p.max_value as f64));
            obj.insert("default".to_string(), json!(p.default_value as f64));
            obj.insert("step".to_string(), json!(p.step as f64));
            obj.insert("enumCount".to_string(), json!(p.enum_count));
            if !option_values.is_empty() {
                obj.insert("optionValues".to_string(), Value::Array(option_values));
            }
            Value::Object(obj)
        })
        .collect();
    json!({
        "id": d.id,
        "displayName": d.display_name,
        "schemaVersion": d.schema_version,
        "supportsDryWet": d.supports_dry_wet,
        "params": params,
    })
}

/// Clamp/normalize a raw param map against the descriptor, filling defaults.
pub fn normalize_params(descriptor: &EffectDescriptor, raw: &Map<String, Value>) -> Map<String, Value> {
    let mut result = Map::new();
    for p in &descriptor.params {
        let candidate = raw
            .get(&p.id)
            .and_then(Value::as_f64)
            .map(|v| v as f32)
            .filter(|v| v.is_finite())
            .unwrap_or(p.default_value);
        let value = if p.kind == EffectParamType::Bool {
            if candidate >= 0.5 {
                1.0f32
            } else {
                0.0f32
            }
        } else {
            let mut clamped = candidate.clamp(p.min_value, p.max_value);
            if p.is_integer() {
                if p.step > 1.0 {
                    let steps = ((clamped - p.min_value) / p.step).round();
                    clamped = (p.min_value + steps * p.step).clamp(p.min_value, p.max_value);
                }
                clamped = clamped.round();
            }
            clamped
        };
        result.insert(p.id.clone(), Value::from(value as f64));
    }
    result
}

pub fn default_params_for(descriptor: &EffectDescriptor) -> Map<String, Value> {
    let mut raw = Map::new();
    for p in &descriptor.params {
        raw.insert(p.id.clone(), Value::from(p.default_value as f64));
    }
    normalize_params(descriptor, &raw)
}

fn opt_string(obj: &Map<String, Value>, key: &str) -> String {
    match obj.get(key) {
        Some(Value::String(s)) => s.clone(),
        Some(other) => other.to_string(),
        None => String::new(),
    }
}

fn opt_bool(obj: &Map<String, Value>, key: &str, default: bool) -> bool {
    match obj.get(key) {
        Some(Value::Bool(b)) => *b,
        _ => default,
    }
}

fn opt_int(obj: &Map<String, Value>, key: &str, default: i64) -> i64 {
    match obj.get(key) {
        Some(Value::Number(n)) => n.as_i64().or_else(|| n.as_f64().map(|f| f as i64)).unwrap_or(default),
        _ => default,
    }
}

fn opt_double(obj: &Map<String, Value>, key: &str, default: f64) -> f64 {
    match obj.get(key) {
        Some(Value::Number(n)) => n.as_f64().unwrap_or(default),
        _ => default,
    }
}



#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn defaults_cover_the_known_nodes() {
        let descriptors = default_descriptors();
        let ids: Vec<&str> = descriptors.iter().map(|d| d.id.as_str()).collect();
        assert_eq!(
            ids,
            vec![
                EFFECT_NODE_CHIPGOODIZER,
                EFFECT_NODE_OPENMPT_BASS,
                EFFECT_NODE_OPENMPT_SURROUND,
                EFFECT_NODE_OPENMPT_REVERB,
                EFFECT_NODE_OPENMPT_BITCRUSH,
                EFFECT_NODE_GAIN,
            ]
        );
        let chip = find_descriptor(EFFECT_NODE_CHIPGOODIZER, &descriptors).unwrap();
        let preset = chip.params.iter().find(|p| p.id == "preset").unwrap();
        assert_eq!(preset.enum_count, 5);
        assert_eq!(preset.option_values.len(), 4);
    }

    #[test]
    fn parses_and_normalizes_descriptor_json() {
        let json = r#"[{"id":"gain","displayName":"Gain","schemaVersion":2,"supportsDryWet":true,
            "params":[{"id":"gainDb","label":"Gain (dB)","type":"float","min":-24,"max":24,"default":0,"step":0.5}]}]"#;
        let parsed = parse_descriptors_json(Some(json));
        assert_eq!(parsed.len(), 1);
        assert_eq!(parsed[0].schema_version, 2);
        assert!(parsed[0].supports_dry_wet);
        assert_eq!(parsed[0].params[0].label, "Gain (dB)");
        assert_eq!(parsed[0].params[0].default_value, 0.0);
        assert!(parse_descriptors_json(None).is_empty());
        assert!(parse_descriptors_json(Some("not-json")).is_empty());
    }

    #[test]
    fn normalizes_params_against_schema() {
        let descriptors = default_descriptors();
        let surround = find_descriptor(EFFECT_NODE_OPENMPT_SURROUND, &descriptors).unwrap();
        let mut raw = Map::new();
        raw.insert("depth".to_string(), json!(30));
        raw.insert("delayMs".to_string(), json!(18));
        let normalized = normalize_params(&surround, &raw);
        assert_eq!(normalized.get("depth").unwrap().as_f64().unwrap(), 16.0);
        // delayMs is an integer param with step 5: 18 rounds to 20.
        assert_eq!(normalized.get("delayMs").unwrap().as_f64().unwrap(), 20.0);
    }
}
