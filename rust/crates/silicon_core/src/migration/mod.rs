pub mod playlists;
pub mod preferences_xml;

use crate::config::{self, atomic, SettingsStore};
use crate::library::LibraryDatabase;
use serde_json::{json, Map, Value};
use std::fs;
use std::io;
use std::path::Path;

pub const MIGRATION_VERSION: u32 = 1;
pub const MIGRATION_MARKER_FILE: &str = "migration.json";
pub const LIBRARY_PREFS_FILE: &str = "library_prefs.json";

const QUARANTINE_PREFIX: &str = "quarantine.";

#[derive(Debug, Clone, Default, serde::Serialize)]
pub struct MigrationOutcome {
    pub version: u32,
    pub already_completed: bool,
    pub imported_prefs: usize,
    pub quarantined: usize,
    pub imported_domains: usize,
    pub library_db_ok: bool,
    pub library_tracks: i64,
    pub errors: Vec<String>,
}

/// Imports legacy Android SharedPreferences XML files, if present, plus an
/// explicit library DB path.
pub fn run_from_xml(
    config_dir: &Path,
    prefs_xml: Option<&Path>,
    library_prefs_xml: Option<&Path>,
    library_db: Option<&Path>,
) -> io::Result<MigrationOutcome> {
    let settings = match prefs_xml {
        Some(path) if path.is_file() => preferences_xml::parse_android_prefs(path)?,
        _ => Map::new(),
    };
    let library_prefs = match library_prefs_xml {
        Some(path) if path.is_file() => Some(preferences_xml::parse_android_prefs(path)?),
        _ => None,
    };
    run_with_db(config_dir, &settings, library_prefs.as_ref(), library_db)
}

/// Runs the one-shot legacy import into the Rust-owned config/DB layout.
///
/// `settings_snapshot` is a legacy settings map keyed by `AppPreferenceKeys`;
/// `library_prefs_snapshot` is the `library_prefs` map (scan roots, extensions).
/// Legacy files are read-only inputs; unknowns are kept in the quarantine
/// namespace. Returns early when the completion marker is present.
pub fn run(
    config_dir: &Path,
    settings_snapshot: &Map<String, Value>,
    library_prefs_snapshot: Option<&Map<String, Value>>,
) -> io::Result<MigrationOutcome> {
    run_with_db(config_dir, settings_snapshot, library_prefs_snapshot, None)
}

pub fn run_with_db(
    config_dir: &Path,
    settings_snapshot: &Map<String, Value>,
    library_prefs_snapshot: Option<&Map<String, Value>>,
    library_db: Option<&Path>,
) -> io::Result<MigrationOutcome> {
    let _settings_lock = config::preferences::file_lock(&config_dir.join(config::SETTINGS_FILE_NAME))?;
    let _library_lock = config::preferences::file_lock(&config_dir.join(LIBRARY_PREFS_FILE))?;
    if let Some(marker) = read_marker(config_dir)? {
        if marker
            .get("version")
            .and_then(Value::as_u64)
            .map(|v| v >= MIGRATION_VERSION as u64)
            .unwrap_or(false)
            && marker
                .get("completed")
                .and_then(Value::as_bool)
                .unwrap_or(false)
        {
            return Ok(MigrationOutcome {
                version: marker
                    .get("version")
                    .and_then(Value::as_u64)
                    .unwrap_or(MIGRATION_VERSION as u64) as u32,
                already_completed: true,
                imported_prefs: marker
                    .get("importedPrefs")
                    .and_then(Value::as_u64)
                    .unwrap_or(0) as usize,
                quarantined: marker
                    .get("quarantined")
                    .and_then(Value::as_u64)
                    .unwrap_or(0) as usize,
                imported_domains: marker
                    .get("importedDomains")
                    .and_then(Value::as_u64)
                    .unwrap_or(0) as usize,
                library_db_ok: marker
                    .get("libraryDbOk")
                    .and_then(Value::as_bool)
                    .unwrap_or(false),
                library_tracks: marker
                    .get("libraryTracks")
                    .and_then(Value::as_i64)
                    .unwrap_or(0),
                errors: Vec::new(),
            });
        }
    }

    let mut outcome = MigrationOutcome {
        version: MIGRATION_VERSION,
        ..Default::default()
    };
    let mut settings = SettingsStore::load(config_dir)?;
    fs::create_dir_all(config_dir)?;

    for (key, value) in settings_snapshot {
        if route_domain_key(config_dir, key, value, &mut outcome)? {
            // The legacy domain blob now lives in its Rust-owned JSON file;
            // keep a copy in quarantine so nothing is lost if it was also
            // present in the Rust store already.
            if settings.contains(key) {
                settings.put_json(&format!("{QUARANTINE_PREFIX}{key}"), value.clone());
                outcome.quarantined += 1;
            }
            continue;
        }
        if settings.contains(key) {
            if settings.json_value(key).as_ref() != Some(value) {
                settings.put_json(&format!("{QUARANTINE_PREFIX}{key}"), value.clone());
                outcome.quarantined += 1;
            }
            continue;
        }
        settings.put_json(key, value.clone());
        outcome.imported_prefs += 1;
    }
    settings.save(config_dir)?;

    if let Some(library_prefs) = library_prefs_snapshot {
        let mut merged = read_json_object(&config_dir.join(LIBRARY_PREFS_FILE))?;
        for (key, value) in library_prefs {
            if !merged.contains_key(key) {
                merged.insert(key.clone(), value.clone());
                outcome.imported_prefs += 1;
            } else if merged.get(key) != Some(value) {
                merged.insert(format!("{QUARANTINE_PREFIX}{key}"), value.clone());
                outcome.quarantined += 1;
            }
        }
        let text = serde_json::to_string_pretty(&Value::Object(merged))
            .map_err(|err| io::Error::new(io::ErrorKind::InvalidData, err))?;
        config::write_domain_text(config_dir, LIBRARY_PREFS_FILE, &text)?;
    }

    let db_path = library_db
        .map(Path::to_path_buf)
        .unwrap_or_else(|| config_dir.join("library.db"));
    if db_path.is_file() {
        match LibraryDatabase::open(&db_path) {
            Ok(db) => match db.track_count() {
                Ok(count) => {
                    outcome.library_db_ok = true;
                    outcome.library_tracks = count;
                }
                Err(err) => outcome.errors.push(format!("library.db count failed: {err}")),
            },
            Err(err) => outcome
                .errors
                .push(format!("library.db open failed (left untouched): {err}")),
        }
    }

    if outcome.errors.is_empty() {
        let marker = json!({
            "version": MIGRATION_VERSION,
            "completed": true,
            "importedPrefs": outcome.imported_prefs,
            "quarantined": outcome.quarantined,
            "importedDomains": outcome.imported_domains,
            "libraryDbOk": outcome.library_db_ok,
            "libraryTracks": outcome.library_tracks,
            "completedAtMs": now_epoch_ms(),
        });
        let text = serde_json::to_string_pretty(&marker)
            .map_err(|err| io::Error::new(io::ErrorKind::InvalidData, err))?;
        config::write_domain_text(config_dir, MIGRATION_MARKER_FILE, &text)?;
    }
    Ok(outcome)
}

fn route_domain_key(
    config_dir: &Path,
    key: &str,
    value: &Value,
    outcome: &mut MigrationOutcome,
) -> io::Result<bool> {
    let raw_text = match value {
        Value::String(s) => s.clone(),
        // Already structured (a JSON snapshot): re-serialize.
        other => other.to_string(),
    };
    if key == "playlist_library_json" {
        if playlists::import_flat_library(config_dir, &raw_text)? {
            outcome.imported_domains += 1;
        }
        return Ok(true);
    }
    let Some(file_name) = legacy_domain_file_name(key) else {
        return Ok(false);
    };
    let path = config_dir.join(file_name);
    if path.is_file() || atomic::backup_path(&path).is_file() {
        return Ok(true);
    }
    if serde_json::from_str::<Value>(&raw_text).is_err() {
        return Ok(false);
    }
    config::write_domain_text(config_dir, file_name, &raw_text)?;
    outcome.imported_domains += 1;
    Ok(true)
}

fn legacy_domain_file_name(key: &str) -> Option<&'static str> {
    match key {
        "recent_played_files" => Some("recent-files.json"),
        "recent_folders" => Some("recent-folders.json"),
        "pinned_home_entries" => Some("pinned.json"),
        "network_saved_nodes" => Some("network.json"),
        "network_credentials_json" => Some("credentials.json"),
        _ => None,
    }
}

fn read_marker(config_dir: &Path) -> io::Result<Option<Map<String, Value>>> {
    let path = config_dir.join(MIGRATION_MARKER_FILE);
    let Some(bytes) = atomic::read_with_backup(&path)? else {
        return Ok(None);
    };
    let Ok(Value::Object(map)) = serde_json::from_slice::<Value>(&bytes) else {
        return Ok(None);
    };
    Ok(Some(map))
}

fn read_json_object(path: &Path) -> io::Result<Map<String, Value>> {
    match atomic::read_with_backup(path)? {
        Some(bytes) => match serde_json::from_slice::<Value>(&bytes) {
            Ok(Value::Object(map)) => Ok(map),
            _ => Ok(Map::new()),
        },
        None => Ok(Map::new()),
    }
}

pub fn status_json(config_dir: &Path) -> io::Result<String> {
    let marker = read_marker(config_dir)?;
    let outcome = match marker {
        Some(map) => MigrationOutcome {
            version: map
                .get("version")
                .and_then(Value::as_u64)
                .unwrap_or(0) as u32,
            already_completed: map
                .get("completed")
                .and_then(Value::as_bool)
                .unwrap_or(false),
            imported_prefs: map.get("importedPrefs").and_then(Value::as_u64).unwrap_or(0) as usize,
            quarantined: map.get("quarantined").and_then(Value::as_u64).unwrap_or(0) as usize,
            imported_domains: map.get("importedDomains").and_then(Value::as_u64).unwrap_or(0) as usize,
            library_db_ok: map.get("libraryDbOk").and_then(Value::as_bool).unwrap_or(false),
            library_tracks: map.get("libraryTracks").and_then(Value::as_i64).unwrap_or(0),
            errors: Vec::new(),
        },
        None => MigrationOutcome::default(),
    };
    serde_json::to_string(&outcome)
        .map_err(|err| io::Error::new(io::ErrorKind::InvalidData, err))
}

pub fn outcome_to_json(outcome: &MigrationOutcome) -> String {
    serde_json::to_string(outcome).unwrap_or_else(|_| "{}".to_string())
}

fn now_epoch_ms() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_dir(name: &str) -> std::path::PathBuf {
        let dir = std::env::temp_dir().join(format!(
            "silicon_core_migration_{name}_{}_{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        fs::create_dir_all(&dir).unwrap();
        dir
    }

    const ANDROID_PREFS_XML: &str = r#"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="auto_play_on_track_select" value="true" />
    <int name="recent_folders_limit" value="25" />
    <long name="session_resume_position_seconds" value="12345" />
    <float name="audio_master_volume_db" value="-3.5" />
    <string name="theme_mode">dark</string>
    <string name="audio_backend_preference" value="aaudio" />
    <set name="visualization_enabled_modes">
        <string>bars</string>
        <string>osc</string>
    </set>
    <string name="recent_played_files">[{&quot;path&quot;:&quot;/music/a.mp3&quot;,&quot;title&quot;:&quot;A&quot;}]</string>
    <string name="network_saved_nodes">[{&quot;id&quot;:1,&quot;type&quot;:&quot;folder&quot;,&quot;title&quot;:&quot;Home&quot;}]</string>
    <string name="playlist_library_json">{&quot;favorites&quot;:[{&quot;id&quot;:&quot;f1&quot;,&quot;source&quot;:&quot;/x&quot;,&quot;title&quot;:&quot;X&quot;}],&quot;playlists&quot;:[{&quot;id&quot;:&quot;p1&quot;,&quot;title&quot;:&quot;My List&quot;,&quot;format&quot;:&quot;internal&quot;,&quot;entries&quot;:[]}],&quot;folders&quot;:[{&quot;id&quot;:&quot;fold1&quot;,&quot;title&quot;:&quot;Folder&quot;}]}</string>
    <string name="unknown_future_key">keep me</string>
</map>"#;

    const LIBRARY_PREFS_XML: &str = r#"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="scan_roots_json">[{&quot;path&quot;:&quot;/music&quot;,&quot;enabled&quot;:true}]</string>
    <boolean name="auto_scan_enabled" value="false" />
</map>"#;

    const DESKTOP_PREFS_XML: &str = r#"<?xml version="1.0" encoding="UTF-8"?>
<preferences EXTERNAL_XML_VERSION="1.0">
  <root type="user">
    <map />
    <node name="com">
      <map />
      <node name="flopster101">
        <map />
        <node name="siliconplayer">
          <map />
          <node name="silicon_player_settings">
            <map>
              <entry key="theme_mode" value="light" />
              <entry key="auto_play_on_track_select" value="true" />
            </map>
          </node>
        </node>
      </node>
    </node>
  </root>
</preferences>"#;

    #[test]
    fn parses_android_shared_preferences_xml() {
        let dir = temp_dir("xml");
        let path = dir.join("silicon_player_settings.xml");
        fs::write(&path, ANDROID_PREFS_XML).unwrap();
        let map = preferences_xml::parse_android_prefs(&path).unwrap();
        assert_eq!(map.get("auto_play_on_track_select"), Some(&json!(true)));
        assert_eq!(map.get("recent_folders_limit"), Some(&json!(25)));
        assert_eq!(map.get("session_resume_position_seconds"), Some(&json!(12345)));
        assert_eq!(map.get("audio_master_volume_db"), Some(&json!(-3.5)));
        assert_eq!(map.get("theme_mode"), Some(&json!("dark")));
        assert_eq!(map.get("audio_backend_preference"), Some(&json!("aaudio")));
        assert_eq!(
            map.get("visualization_enabled_modes"),
            Some(&json!(["bars", "osc"]))
        );
        let playlist_blob = map.get("playlist_library_json").unwrap().as_str().unwrap();
        let parsed: Value = serde_json::from_str(playlist_blob).unwrap();
        assert_eq!(parsed["playlists"][0]["title"], "My List");
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn parses_desktop_java_preferences_xml() {
        let dir = temp_dir("desktopxml");
        let path = dir.join("prefs.xml");
        fs::write(&path, DESKTOP_PREFS_XML).unwrap();
        let map = preferences_xml::parse_desktop_prefs(
            &path,
            "com/flopster101/siliconplayer/silicon_player_settings",
        )
        .unwrap()
        .unwrap();
        assert_eq!(map.get("theme_mode"), Some(&json!("light")));
        assert_eq!(map.get("auto_play_on_track_select"), Some(&json!("true")));
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn android_migration_imports_domains_playlists_db_and_quarantines_unknowns() {
        let dir = temp_dir("androidrun");
        let prefs = dir.join("silicon_player_settings.xml");
        fs::write(&prefs, ANDROID_PREFS_XML).unwrap();
        let lib_prefs = dir.join("library_prefs.xml");
        fs::write(&lib_prefs, LIBRARY_PREFS_XML).unwrap();

        // Legacy Room-style library.db lives elsewhere (databases/).
        let db_dir = temp_dir("androidrun_db");
        let db_path = db_dir.join("library.db");
        {
            let conn = rusqlite::Connection::open(&db_path).unwrap();
            conn.execute_batch(
                "CREATE TABLE library_tracks (path TEXT NOT NULL PRIMARY KEY, sourceId TEXT NOT NULL,
                   dedupKey TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL,
                   albumArtist TEXT NOT NULL, album TEXT NOT NULL, trackNo INTEGER NOT NULL,
                   discNo INTEGER NOT NULL, durationMs INTEGER NOT NULL, year INTEGER NOT NULL,
                   format TEXT NOT NULL, sizeBytes INTEGER NOT NULL, mtimeMs INTEGER NOT NULL,
                   addedAtMs INTEGER NOT NULL);
                 CREATE TABLE library_sources (id TEXT PRIMARY KEY, enabled INTEGER NOT NULL,
                   lastSyncMs INTEGER NOT NULL);
                 INSERT INTO library_sources VALUES ('scanner', 1, 0);
                 INSERT INTO library_tracks VALUES ('/music/a.mp3','scanner','d1','A','Art','Art','Alb',
                   1,1,1000,2020,'mp3',5,5,5);",
            )
            .unwrap();
        }

        let outcome = run_from_xml(&dir, Some(&prefs), Some(&lib_prefs), Some(&db_path)).unwrap();
        assert!(!outcome.already_completed);
        assert!(outcome.library_db_ok);
        assert_eq!(outcome.library_tracks, 1);
        assert_eq!(outcome.imported_domains, 3); // recents, network, playlists
        assert_eq!(outcome.quarantined, 0);
        assert!(outcome.errors.is_empty());

        let settings = SettingsStore::load(&dir).unwrap();
        assert!(settings.get_bool("auto_play_on_track_select", false));
        assert_eq!(settings.get_int("recent_folders_limit", 0), 25);
        assert_eq!(settings.get_string("theme_mode", None).as_deref(), Some("dark"));
        assert_eq!(
            settings
                .get_string_set("visualization_enabled_modes", None)
                .unwrap()
                .len(),
            2
        );
        assert_eq!(
            settings.get_string("unknown_future_key", None).as_deref(),
            Some("keep me")
        );

        // Domain blobs are routed to their files, not kept as settings.
        assert!(settings.value("playlist_library_json").is_none());
        assert!(settings.value("recent_played_files").is_none());

        // Domain files written.
        let recents = config::read_domain_text(&dir, "recent-files.json")
            .unwrap()
            .unwrap();
        let parsed: Value = serde_json::from_str(&recents).unwrap();
        assert_eq!(parsed[0]["path"], "/music/a.mp3");
        let network = config::read_domain_text(&dir, "network.json")
            .unwrap()
            .unwrap();
        let parsed: Value = serde_json::from_str(&network).unwrap();
        assert_eq!(parsed[0]["title"], "Home");

        // Playlist index + files.
        let index = config::read_domain_text(&dir.join("playlists"), "index.json")
            .unwrap()
            .unwrap();
        let parsed: Value = serde_json::from_str(&index).unwrap();
        assert_eq!(parsed["playlists"][0]["id"], "p1");
        let playlist = config::read_domain_text(&dir.join("playlists"), "p1.json")
            .unwrap()
            .unwrap();
        let parsed: Value = serde_json::from_str(&playlist).unwrap();
        assert_eq!(parsed["title"], "My List");
        let favorites = config::read_domain_text(&dir, "favorites.json")
            .unwrap()
            .unwrap();
        assert!(favorites.contains("\"f1\""));

        // Library prefs merged separately.
        let library_prefs = config::read_domain_text(&dir, LIBRARY_PREFS_FILE)
            .unwrap()
            .unwrap();
        let parsed: Value = serde_json::from_str(&library_prefs).unwrap();
        assert!(parsed["auto_scan_enabled"] == json!(false));

        // Legacy sources left untouched.
        assert!(prefs.is_file());
        assert!(lib_prefs.is_file());
        assert!(db_path.is_file());

        // Second run is a no-op.
        let again = run_from_xml(&dir, Some(&prefs), Some(&lib_prefs), Some(&db_path)).unwrap();
        assert!(again.already_completed);
        assert_eq!(again.library_tracks, 1);

        let status = status_json(&dir).unwrap();
        assert!(status.contains("\"already_completed\":true"));
        let _ = fs::remove_dir_all(&dir);
        let _ = fs::remove_dir_all(&db_dir);
    }

    #[test]
    fn migration_is_idempotent_for_snapshot_inputs_without_db() {
        let dir = temp_dir("snapshot");
        let mut settings = Map::new();
        settings.insert("theme_mode".to_string(), json!("dark"));
        settings.insert("recent_played_files".to_string(), json!("[{\"path\":\"/a\"}]"));
        let first = run(&dir, &settings, None).unwrap();
        assert!(!first.already_completed);
        assert_eq!(first.imported_prefs, 1);
        assert_eq!(first.imported_domains, 1);
        let second = run(&dir, &settings, None).unwrap();
        assert!(second.already_completed);
        // Seed content survives.
        let recents = config::read_domain_text(&dir, "recent-files.json")
            .unwrap()
            .unwrap();
        assert!(recents.contains("/a"));
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn migration_keeps_existing_rust_values_and_quarantines_conflicts() {
        let dir = temp_dir("conflict");
        let mut store = SettingsStore::new();
        store.put_string("theme_mode", Some("light"));
        store.save(&dir).unwrap();
        let mut settings = Map::new();
        settings.insert("theme_mode".to_string(), json!("dark"));
        settings.insert("new_key".to_string(), json!("v"));
        let outcome = run(&dir, &settings, None).unwrap();
        assert_eq!(outcome.quarantined, 1);
        assert_eq!(outcome.imported_prefs, 1);
        let loaded = SettingsStore::load(&dir).unwrap();
        assert_eq!(loaded.get_string("theme_mode", None).as_deref(), Some("light"));
        assert_eq!(
            loaded.get_string("quarantine.theme_mode", None).as_deref(),
            Some("dark")
        );
        assert_eq!(loaded.get_string("new_key", None).as_deref(), Some("v"));
        let _ = fs::remove_dir_all(&dir);
    }
}
