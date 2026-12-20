//! Platform-neutral core logic for SiliconPlayer.

pub mod archive;
pub mod cache;
pub mod config;
pub mod core_prefs;
pub mod effects;
pub mod engine;
pub mod export;
pub mod library;
pub mod http_browser;
pub mod migration;
pub mod playback;
pub mod playlists;
pub mod porting;
pub mod recents;
pub mod network;
pub mod session;
pub mod source;
pub mod smb;

pub const CORE_NAME: &str = "silicon_core";

pub fn version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}

/// Simple runtime health check exposed through JNI to verify the library load path.
pub fn health_check() -> String {
    format!("ok:{CORE_NAME} {}", version())
}

#[cfg(test)]
mod tests {
    use super::*;
    use config::atomic::read_with_backup;
    use config::{SettingsStore, SettingValue};
    use library::{LibraryDatabase, LibrarySourceEntity, LibraryTrackEntity};
    use std::collections::BTreeSet;
    use std::fs;

    #[test]
    fn health_check_reports_name_and_version() {
        assert_eq!(health_check(), format!("ok:silicon_core {}", version()));
    }

    fn temp_dir(name: &str) -> std::path::PathBuf {
        let dir = std::env::temp_dir().join(format!(
            "silicon_core_{name}_{}_{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn settings_roundtrip_and_typed_getters() {
        let dir = temp_dir("settings");
        let mut store = SettingsStore::new();
        store.put_bool("auto_play", true);
        store.put_int("limit", 42);
        store.put_float("gain", -1.5);
        store.put_string("theme", Some("dark"));
        let mut set = BTreeSet::new();
        set.insert("a".to_string());
        set.insert("b".to_string());
        store.put_string_set("extensions", Some(set));
        store.save(&dir).unwrap();

        let loaded = SettingsStore::load(&dir).unwrap();
        assert!(loaded.get_bool("auto_play", false));
        assert_eq!(loaded.get_int("limit", 0), 42);
        assert!((loaded.get_float("gain", 0.0) + 1.5).abs() < 1e-9);
        assert_eq!(loaded.get_string("theme", None).as_deref(), Some("dark"));
        assert_eq!(
            loaded.get_string_set("extensions", None).unwrap().len(),
            2
        );
        assert_eq!(loaded.value("limit"), Some(SettingValue::Int(42)));
        assert!(dir.join("settings.json").is_file());
        assert!(dir.join("settings.json.bak").is_file() == false);
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn backup_recovers_corrupt_primary() {
        let dir = temp_dir("backup");
        let mut store = SettingsStore::new();
        store.put_string("theme", Some("dark"));
        store.save(&dir).unwrap();
        store.put_string("theme", Some("light"));
        store.save(&dir).unwrap();
        // Simulates a torn write leaving invalid primary JSON.
        fs::write(dir.join("settings.json"), b"{not-json").unwrap();
        let loaded = SettingsStore::load(&dir).unwrap();
        assert_eq!(loaded.get_string("theme", None).as_deref(), Some("dark"));
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn domain_key_file_names_match_legacy_layout() {
        let dir = temp_dir("domain");
        let names = [
            ("recent_folders", "recent-folders.json"),
            ("recent_played_files", "recent-files.json"),
            ("pinned_home_entries", "pinned.json"),
        ];
        for (key, expected) in names {
            let path = config::domain_file_for_key(&dir, key);
            assert_eq!(path.file_name().unwrap().to_str().unwrap(), expected);
        }
        config::write_domain_key_text(&dir, "recent_folders", "[]").unwrap();
        assert_eq!(
            config::read_domain_key_text(&dir, "recent_folders").unwrap().as_deref(),
            Some("[]")
        );
        config::delete_domain_file(&dir, "recent-folders.json").unwrap();
        assert!(config::read_domain_key_text(&dir, "recent_folders").unwrap().is_none());
        let _ = read_with_backup(&dir.join("recent-folders.json")).unwrap();
        let _ = fs::remove_dir_all(&dir);
    }

    fn track(path: &str, source: &str, dedup: &str, album: &str, artist: &str) -> LibraryTrackEntity {
        LibraryTrackEntity {
            path: path.to_string(),
            source_id: source.to_string(),
            dedup_key: dedup.to_string(),
            title: format!("Title {path}"),
            artist: artist.to_string(),
            album_artist: artist.to_string(),
            album: album.to_string(),
            track_no: 1,
            disc_no: 1,
            duration_ms: 1_000,
            year: 2020,
            format: "mp3".to_string(),
            size_bytes: 10,
            mtime_ms: 20,
            added_at_ms: 30,
        }
    }

    #[test]
    fn library_db_schema_roundtrip_and_dedupe() {
        let mut db = LibraryDatabase::open_in_memory().unwrap();
        db.upsert_source(&LibrarySourceEntity {
            id: "scanner".to_string(),
            enabled: true,
            last_sync_ms: 1,
        })
        .unwrap();
        db.upsert_source(&LibrarySourceEntity {
            id: "mediastore".to_string(),
            enabled: true,
            last_sync_ms: 2,
        })
        .unwrap();
        db.upsert_tracks(&[
            track("/s/a.mp3", "scanner", "k1", "Album", "Artist"),
            track("/m/a.mp3", "mediastore", "k1", "Album", "Artist"),
            track("/m/b.mp3", "mediastore", "k2", "Album2", "Artist2"),
        ])
        .unwrap();
        assert_eq!(db.track_count().unwrap(), 3);
        assert_eq!(db.track_count_for_source("scanner").unwrap(), 1);
        assert!(db.source("scanner").unwrap().unwrap().enabled);
        db.set_source_enabled("mediastore", false).unwrap();
        assert!(!db.source("mediastore").unwrap().unwrap().enabled);
        assert_eq!(db.enabled_track_count(false).unwrap(), 1);
        let albums = db.album_rows(false).unwrap();
        assert_eq!(albums.len(), 1);
        assert_eq!(albums[0].name, "Album");
        assert_eq!(albums[0].track_count, 1);
        let artists = db.artist_rows(false).unwrap();
        assert_eq!(artists.len(), 1);
        assert_eq!(artists[0].name, "Artist");
        assert_eq!(db.all_tracks(false).unwrap().len(), 1);
    }

    #[test]
    fn library_db_opens_existing_room_schema_in_place() {
        let dir = temp_dir("library");
        let path = dir.join("library.db");
        {
            let conn = rusqlite::Connection::open(&path).unwrap();
            conn.execute_batch(
                r#"CREATE TABLE library_tracks (
                     path TEXT NOT NULL, sourceId TEXT NOT NULL, dedupKey TEXT NOT NULL,
                     title TEXT NOT NULL, artist TEXT NOT NULL, albumArtist TEXT NOT NULL,
                     album TEXT NOT NULL, trackNo INTEGER NOT NULL, discNo INTEGER NOT NULL,
                     durationMs INTEGER NOT NULL, year INTEGER NOT NULL, format TEXT NOT NULL,
                     sizeBytes INTEGER NOT NULL, mtimeMs INTEGER NOT NULL, addedAtMs INTEGER NOT NULL,
                     PRIMARY KEY(path)
                   );
                   CREATE TABLE library_sources (id TEXT NOT NULL, enabled INTEGER NOT NULL,
                     lastSyncMs INTEGER NOT NULL, PRIMARY KEY(id));
                   INSERT INTO library_sources VALUES ('scanner', 1, 100);
                   INSERT INTO library_tracks VALUES ('/a.mp3', 'scanner', 'k1', 'Title', 'Artist',
                     'Artist', 'Album', 1, 1, 1000, 2020, 'mp3', 10, 20, 30);"#,
            )
            .unwrap();
        }
        let db = LibraryDatabase::open(&path).unwrap();
        assert_eq!(db.track_count().unwrap(), 1);
        let tracks = db.tracks_for_source("scanner").unwrap();
        assert_eq!(tracks[0].title, "Title");
        assert_eq!(tracks[0].album, "Album");
        let _ = fs::remove_dir_all(&dir);
    }
}
