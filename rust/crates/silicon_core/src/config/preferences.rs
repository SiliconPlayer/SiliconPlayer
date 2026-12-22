use super::atomic;
use serde_json::{Map, Value};
use std::io;
use std::path::Path;
use std::sync::Mutex;

const LIVE_KEY: &str = "_silicon_live_preferences_v2";
static LOCK: Mutex<()> = Mutex::new(());

pub(crate) fn file_lock(path: &Path) -> io::Result<std::fs::File> {
    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)?;
    }
    let mut name = path.as_os_str().to_os_string();
    name.push(".lock");
    let mut options = std::fs::OpenOptions::new();
    options.create(true).truncate(false).read(true).write(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        options.mode(0o600);
    }
    let file = options.open(name)?;
    file.lock()?;
    Ok(file)
}

fn load(path: &Path) -> io::Result<(Map<String, Value>, bool)> {
    let mut found = false;
    let mut shadow = None;
    for (candidate, primary) in [
        (path.to_path_buf(), true),
        (atomic::backup_path(path), false),
    ] {
        match std::fs::read(candidate) {
            Ok(bytes) => {
                found = true;
                if let Ok(Value::Object(values)) = serde_json::from_slice(&bytes) {
                    if values.get(LIVE_KEY) == Some(&Value::Bool(true)) {
                        return Ok((values, primary));
                    }
                    if shadow.is_none() {
                        shadow = Some((values, primary));
                    }
                }
            }
            Err(err) if err.kind() == io::ErrorKind::NotFound => {}
            Err(err) => return Err(err),
        }
    }
    if let Some(shadow) = shadow {
        return Ok(shadow);
    }
    if found {
        Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "Invalid preferences file",
        ))
    } else {
        Ok((Map::new(), false))
    }
}

fn save(path: &Path, values: &Map<String, Value>) -> io::Result<()> {
    let mut persisted = values.clone();
    persisted.insert(LIVE_KEY.into(), Value::Bool(true));
    let bytes = serde_json::to_vec(&persisted).map_err(io::Error::other)?;
    atomic::write_atomic(path, &bytes)?;
    atomic::restrict_to_owner(path)
}

pub fn open(
    path: &Path,
    legacy: Option<Map<String, Value>>,
) -> io::Result<Option<Map<String, Value>>> {
    let _guard = LOCK.lock().unwrap_or_else(|err| err.into_inner());
    let _file_lock = file_lock(path)?;
    let (mut values, primary) = load(path)?;
    if values.remove(LIVE_KEY) == Some(Value::Bool(true)) {
        if !primary {
            save(path, &values)?;
            save(path, &values)?;
        }
        return Ok(Some(values));
    }
    let Some(mut legacy) = legacy else {
        return Ok(None);
    };
    // Version 1 was a shadow copy; the live legacy store still owns its latest values.
    for (key, value) in values {
        if key.starts_with("quarantine.") {
            legacy.entry(key).or_insert(value);
        }
    }
    save(path, &legacy)?;
    // Keep a live backup from the initial cutover onward.
    save(path, &legacy)?;
    Ok(Some(legacy))
}

pub fn edit(
    path: &Path,
    clear: bool,
    changes: Map<String, Value>,
) -> io::Result<Map<String, Value>> {
    let _guard = LOCK.lock().unwrap_or_else(|err| err.into_inner());
    let _file_lock = file_lock(path)?;
    let (mut values, primary) = load(path)?;
    if values.remove(LIVE_KEY) != Some(Value::Bool(true)) {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "Preferences not initialized",
        ));
    }
    let original = values.clone();
    if clear {
        values.clear();
    }
    for (key, value) in changes {
        if key == LIVE_KEY {
            continue;
        }
        if value.is_null() {
            values.remove(&key);
        } else {
            values.insert(key, value);
        }
    }
    if !primary || values != original {
        save(path, &values)?;
        if !primary {
            save(path, &values)?;
        }
    }
    Ok(values)
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn unchanged_edits_preserve_backup_and_recover_live_store() {
        let dir = std::env::temp_dir().join(format!(
            "silicon-preferences-noop-{}-{}",
            std::process::id(),
            getrandom::u64().unwrap()
        ));
        let path = dir.join("settings.json");
        let legacy = json!({"volume":1});
        let changes = json!({"volume":2}).as_object().unwrap().clone();
        open(&path, legacy.as_object().cloned()).unwrap();
        edit(&path, false, changes.clone()).unwrap();
        let backup = atomic::backup_path(&path);
        let previous = std::fs::read(&backup).unwrap();
        edit(&path, false, changes).unwrap();
        assert_eq!(std::fs::read(&backup).unwrap(), previous);
        std::fs::write(&path, br#"{"volume":999}"#).unwrap();
        assert_eq!(open(&path, None).unwrap().unwrap()["volume"], 1);
        assert!(path.is_file());
        assert_eq!(
            open(&path, json!({"volume":999}).as_object().cloned())
                .unwrap()
                .unwrap()["volume"],
            1
        );
        std::fs::remove_dir_all(dir).unwrap();
    }

    #[test]
    fn cutover_uses_latest_legacy_and_never_reimports() {
        let dir = std::env::temp_dir().join(format!(
            "silicon-preferences-{}-{}",
            std::process::id(),
            getrandom::u64().unwrap()
        ));
        let path = dir.join("settings.json");
        atomic::write_atomic(&path, br#"{"volume":1,"deleted":"stale"}"#).unwrap();
        let legacy = json!({"volume":7,"enabled":true,"large":9223372036854775807_i64});
        assert!(open(&path, None).unwrap().is_none());
        let live = open(&path, legacy.as_object().cloned()).unwrap().unwrap();
        assert_eq!(live["volume"], 7);
        assert!(!live.contains_key("deleted"));
        let edited = edit(
            &path,
            false,
            json!({"volume":9,"enabled":null})
                .as_object()
                .unwrap()
                .clone(),
        )
        .unwrap();
        assert_eq!(edited["large"], 9223372036854775807_i64);
        assert!(!edited.contains_key("enabled"));
        assert_eq!(
            open(&path, legacy.as_object().cloned()).unwrap().unwrap(),
            edited
        );
        assert!(edit(&path, true, Map::new()).unwrap().is_empty());
        assert!(open(&path, legacy.as_object().cloned())
            .unwrap()
            .unwrap()
            .is_empty());
        std::fs::remove_dir_all(dir).unwrap();
    }
}
