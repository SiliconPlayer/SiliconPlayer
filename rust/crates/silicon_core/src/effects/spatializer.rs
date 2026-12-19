//! Spatializer configuration document and presets.

use serde_json::{Map, Value};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SpatializerPreset {
    Neutral,
    Music,
    Wide,
    Atmosphere,
    Cinema,
    Custom,
}

impl SpatializerPreset {
    pub fn id(self) -> &'static str {
        match self {
            SpatializerPreset::Neutral => "neutral",
            SpatializerPreset::Music => "music",
            SpatializerPreset::Wide => "wide",
            SpatializerPreset::Atmosphere => "atmosphere",
            SpatializerPreset::Cinema => "cinema",
            SpatializerPreset::Custom => "custom",
        }
    }

    pub fn from_id(id: Option<&str>) -> Self {
        match id {
            Some("soft_v") => SpatializerPreset::Music,
            Some("soft_v_wide") | Some("soft_v_wide_spatial") => SpatializerPreset::Atmosphere,
            Some("neutral") => SpatializerPreset::Neutral,
            Some("music") => SpatializerPreset::Music,
            Some("wide") => SpatializerPreset::Wide,
            Some("atmosphere") => SpatializerPreset::Atmosphere,
            Some("cinema") => SpatializerPreset::Cinema,
            Some("custom") => SpatializerPreset::Custom,
            _ => SpatializerPreset::Custom,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SpatializerBackend {
    Off,
    LibSpatialAudio,
    SteamAudio,
}

impl SpatializerBackend {
    pub fn id(self) -> &'static str {
        match self {
            SpatializerBackend::Off => "off",
            SpatializerBackend::LibSpatialAudio => "libspatialaudio",
            SpatializerBackend::SteamAudio => "steam_audio",
        }
    }

    pub fn from_id(id: Option<&str>) -> Self {
        match id.map(|s| s.trim().to_ascii_lowercase()).as_deref() {
            Some("off") => SpatializerBackend::Off,
            Some("libspatialaudio") => SpatializerBackend::LibSpatialAudio,
            Some("steam_audio") => SpatializerBackend::SteamAudio,
            _ => SpatializerBackend::Off,
        }
    }
}

#[derive(Debug, Clone, PartialEq)]
pub struct SpatializerConfig {
    pub backend: SpatializerBackend,
    pub enabled: bool,
    pub spatialize_stereo: bool,
    pub center_gain_db: f32,
    pub surround_gain_db: f32,
    pub height_gain_db: f32,
    pub lfe_gain_db: f32,
    pub lfe_low_pass_enabled: bool,
    pub wet_mix: f32,
    pub bass_gain_db: f32,
    pub treble_gain_db: f32,
    pub surround_treble_gain_db: f32,
    pub wide_surround: bool,
    pub front_ambience: bool,
    pub virtualizer_width: f32,
    pub front_diffuse: bool,
    pub compressor_mode: i32,
    pub preset: SpatializerPreset,
    pub output_gain_db: f32,
    pub ambisonic_order: i32,
    pub render_method: i32,
    pub yaw_degrees: f32,
    pub custom_sofa_path: String,
}

impl Default for SpatializerConfig {
    fn default() -> Self {
        SpatializerConfig {
            backend: SpatializerBackend::SteamAudio,
            enabled: true,
            spatialize_stereo: false,
            center_gain_db: -1.5,
            surround_gain_db: 1.5,
            height_gain_db: 0.0,
            lfe_gain_db: -3.0,
            lfe_low_pass_enabled: true,
            wet_mix: 1.0,
            bass_gain_db: 0.0,
            treble_gain_db: 0.5,
            surround_treble_gain_db: -3.0,
            wide_surround: true,
            front_ambience: true,
            virtualizer_width: 1.5,
            front_diffuse: true,
            compressor_mode: 2,
            preset: SpatializerPreset::Atmosphere,
            output_gain_db: 8.5,
            ambisonic_order: 3,
            render_method: 0,
            yaw_degrees: 0.0,
            custom_sofa_path: String::new(),
        }
    }
}

impl SpatializerConfig {
    pub fn to_json(&self) -> String {
        let mut obj = Map::new();
        obj.insert("backend".to_string(), Value::String(self.backend.id().to_string()));
        obj.insert("enabled".to_string(), Value::Bool(self.enabled));
        obj.insert(
            "spatializeStereo".to_string(),
            Value::Bool(self.spatialize_stereo),
        );
        obj.insert("centerGainDb".to_string(), Value::from(self.center_gain_db as f64));
        obj.insert(
            "surroundGainDb".to_string(),
            Value::from(self.surround_gain_db as f64),
        );
        obj.insert("heightGainDb".to_string(), Value::from(self.height_gain_db as f64));
        obj.insert("lfeGainDb".to_string(), Value::from(self.lfe_gain_db as f64));
        obj.insert(
            "lfeLowPassEnabled".to_string(),
            Value::Bool(self.lfe_low_pass_enabled),
        );
        obj.insert("wetMix".to_string(), Value::from(self.wet_mix as f64));
        obj.insert("bassGainDb".to_string(), Value::from(self.bass_gain_db as f64));
        obj.insert(
            "trebleGainDb".to_string(),
            Value::from(self.treble_gain_db as f64),
        );
        obj.insert(
            "surroundTrebleGainDb".to_string(),
            Value::from(self.surround_treble_gain_db as f64),
        );
        obj.insert("wideSurround".to_string(), Value::Bool(self.wide_surround));
        obj.insert(
            "frontAmbience".to_string(),
            Value::Bool(self.front_ambience),
        );
        obj.insert(
            "virtualizerWidth".to_string(),
            Value::from(self.virtualizer_width as f64),
        );
        obj.insert("frontDiffuse".to_string(), Value::Bool(self.front_diffuse));
        obj.insert(
            "compressorMode".to_string(),
            Value::from(self.compressor_mode),
        );
        obj.insert("preset".to_string(), Value::String(self.preset.id().to_string()));
        obj.insert(
            "outputGainDb".to_string(),
            Value::from(self.output_gain_db as f64),
        );
        obj.insert(
            "ambisonicOrder".to_string(),
            Value::from(self.ambisonic_order),
        );
        obj.insert("renderMethod".to_string(), Value::from(self.render_method));
        obj.insert("yawDegrees".to_string(), Value::from(self.yaw_degrees as f64));
        obj.insert(
            "customSofaPath".to_string(),
            Value::String(self.custom_sofa_path.clone()),
        );
        Value::Object(obj).to_string()
    }

    pub fn with_preset(&self, preset: SpatializerPreset) -> SpatializerConfig {
        let defaults = SpatializerConfig::default();
        let mut out = self.clone();
        out.preset = preset;
        match preset {
            SpatializerPreset::Custom => {}
            SpatializerPreset::Neutral => {
                out.bass_gain_db = 0.0;
                out.treble_gain_db = 0.0;
                out.surround_treble_gain_db = 0.0;
                out.center_gain_db = 0.0;
                out.surround_gain_db = 0.0;
                out.height_gain_db = 0.0;
                out.wide_surround = false;
                out.front_ambience = false;
                out.virtualizer_width = 1.0;
                out.front_diffuse = false;
                out.compressor_mode = 0;
            }
            SpatializerPreset::Music => {
                out.bass_gain_db = 1.0;
                out.treble_gain_db = 1.0;
                out.surround_treble_gain_db = -1.5;
                out.center_gain_db = -0.5;
                out.surround_gain_db = 0.5;
                out.height_gain_db = defaults.height_gain_db;
                out.wide_surround = false;
                out.front_ambience = false;
                out.virtualizer_width = 1.2;
                out.front_diffuse = true;
                out.compressor_mode = 1;
            }
            SpatializerPreset::Wide => {
                out.bass_gain_db = 0.0;
                out.treble_gain_db = 0.0;
                out.surround_treble_gain_db = -3.0;
                out.center_gain_db = -1.5;
                out.surround_gain_db = 1.5;
                out.height_gain_db = defaults.height_gain_db;
                out.wide_surround = true;
                out.front_ambience = true;
                out.virtualizer_width = 1.35;
                out.front_diffuse = false;
                out.compressor_mode = 1;
            }
            SpatializerPreset::Atmosphere => {
                out.bass_gain_db = 0.0;
                out.treble_gain_db = 0.5;
                out.surround_treble_gain_db = -3.0;
                out.center_gain_db = -1.5;
                out.surround_gain_db = 1.5;
                out.height_gain_db = defaults.height_gain_db;
                out.wide_surround = true;
                out.front_ambience = true;
                out.virtualizer_width = 1.5;
                out.front_diffuse = true;
                out.compressor_mode = 2;
            }
            SpatializerPreset::Cinema => {
                out.bass_gain_db = 1.5;
                out.treble_gain_db = 1.0;
                out.surround_treble_gain_db = -2.5;
                out.center_gain_db = -1.0;
                out.surround_gain_db = 2.5;
                out.height_gain_db = 1.0;
                out.wide_surround = true;
                out.front_ambience = true;
                out.virtualizer_width = 1.75;
                out.front_diffuse = true;
                out.compressor_mode = 2;
            }
        }
        out
    }

    pub fn from_json(json_text: Option<&str>) -> SpatializerConfig {
        let Some(text) = json_text else {
            return SpatializerConfig::default();
        };
        if text.trim().is_empty() {
            return SpatializerConfig::default();
        }
        let Ok(root) = serde_json::from_str::<Value>(text) else {
            return SpatializerConfig::default();
        };
        let Some(obj) = root.as_object() else {
            return SpatializerConfig::default();
        };
        let defaults = SpatializerConfig::default();
        let f64_of = |key: &str, default: f32| -> f32 {
            obj.get(key)
                .and_then(Value::as_f64)
                .map(|v| v as f32)
                .unwrap_or(default)
        };
        let bool_of = |key: &str, default: bool| -> bool {
            match obj.get(key) {
                Some(Value::Bool(b)) => *b,
                _ => default,
            }
        };
        let i64_of = |key: &str, default: i32| -> i32 {
            match obj.get(key) {
                Some(Value::Number(n)) => n.as_i64().map(|v| v as i32).unwrap_or(default),
                _ => default,
            }
        };
        SpatializerConfig {
            backend: SpatializerBackend::from_id(opt_str(obj, "backend").as_deref()),
            enabled: bool_of("enabled", defaults.enabled),
            spatialize_stereo: bool_of("spatializeStereo", defaults.spatialize_stereo),
            center_gain_db: f64_of("centerGainDb", defaults.center_gain_db),
            surround_gain_db: f64_of("surroundGainDb", defaults.surround_gain_db),
            height_gain_db: f64_of("heightGainDb", defaults.height_gain_db),
            lfe_gain_db: f64_of("lfeGainDb", defaults.lfe_gain_db),
            lfe_low_pass_enabled: bool_of("lfeLowPassEnabled", defaults.lfe_low_pass_enabled),
            wet_mix: f64_of("wetMix", defaults.wet_mix).clamp(0.0, 1.0),
            bass_gain_db: f64_of("bassGainDb", defaults.bass_gain_db).clamp(-12.0, 12.0),
            treble_gain_db: f64_of("trebleGainDb", defaults.treble_gain_db).clamp(-12.0, 12.0),
            surround_treble_gain_db: f64_of("surroundTrebleGainDb", defaults.surround_treble_gain_db)
                .clamp(-12.0, 12.0),
            wide_surround: bool_of("wideSurround", defaults.wide_surround),
            front_ambience: bool_of("frontAmbience", defaults.front_ambience),
            virtualizer_width: f64_of("virtualizerWidth", defaults.virtualizer_width)
                .clamp(0.0, 2.0),
            front_diffuse: bool_of("frontDiffuse", defaults.front_diffuse),
            compressor_mode: i64_of("compressorMode", defaults.compressor_mode).clamp(0, 2),
            preset: SpatializerPreset::from_id(opt_str(obj, "preset").as_deref()),
            output_gain_db: f64_of("outputGainDb", defaults.output_gain_db).clamp(-24.0, 18.0),
            ambisonic_order: i64_of("ambisonicOrder", defaults.ambisonic_order).clamp(1, 3),
            render_method: i64_of("renderMethod", defaults.render_method).clamp(0, 2),
            yaw_degrees: f64_of("yawDegrees", defaults.yaw_degrees),
            custom_sofa_path: obj
                .get("customSofaPath")
                .and_then(Value::as_str)
                .unwrap_or(&defaults.custom_sofa_path)
                .to_string(),
        }
    }
}

fn opt_str(obj: &Map<String, Value>, key: &str) -> Option<String> {
    match obj.get(key) {
        Some(Value::String(s)) => Some(s.clone()),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn json_roundtrip_clamps_and_aliases() {
        let config = SpatializerConfig::default();
        let parsed = SpatializerConfig::from_json(Some(&config.to_json()));
        assert_eq!(parsed, config);

        let messy = r#"{"backend":"LibSpatialAudio","preset":"soft_v_wide","wetMix":3.0,
            "bassGainDb":-40,"compressorMode":9,"ambisonicOrder":0,"renderMethod":7,
            "outputGainDb":99,"spatializeStereo":true}"#;
        let parsed = SpatializerConfig::from_json(Some(messy));
        assert_eq!(parsed.backend, SpatializerBackend::LibSpatialAudio);
        assert_eq!(parsed.preset, SpatializerPreset::Atmosphere);
        assert_eq!(parsed.wet_mix, 1.0);
        assert_eq!(parsed.bass_gain_db, -12.0);
        assert_eq!(parsed.compressor_mode, 2);
        assert_eq!(parsed.ambisonic_order, 1);
        assert_eq!(parsed.render_method, 2);
        assert_eq!(parsed.output_gain_db, 18.0);
        assert!(parsed.spatialize_stereo);

        assert_eq!(
            SpatializerConfig::from_json(Some("not-json")),
            SpatializerConfig::default()
        );
        assert_eq!(
            SpatializerConfig::from_json(None),
            SpatializerConfig::default()
        );
    }

    #[test]
    fn presets_apply_expected_gains() {
        let base = SpatializerConfig::default();
        let neutral = base.with_preset(SpatializerPreset::Neutral);
        assert_eq!(neutral.preset, SpatializerPreset::Neutral);
        assert_eq!(neutral.center_gain_db, 0.0);
        assert!(!neutral.wide_surround);
        let cinema = base.with_preset(SpatializerPreset::Cinema);
        assert_eq!(cinema.center_gain_db, -1.0);
        assert_eq!(cinema.virtualizer_width, 1.75);
        let custom = base.with_preset(SpatializerPreset::Custom);
        assert_eq!(custom.bass_gain_db, base.bass_gain_db);
        assert_eq!(custom.preset, SpatializerPreset::Custom);
    }
}
