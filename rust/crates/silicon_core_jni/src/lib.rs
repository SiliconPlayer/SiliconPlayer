//! Android JNI edge for `silicon_core`.
//!
//! Keep this crate a thin shim: all logic belongs in `silicon_core`.

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jdouble, jfloat, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::{JNIEnv, JavaVM};
use silicon_core::config;
use silicon_core::library::{self, json as library_json, LibraryDatabase, LibrarySourceEntity};
use silicon_core::migration;

use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::Path;
use std::sync::OnceLock;

static CACHED_JVM: OnceLock<JavaVM> = OnceLock::new();

fn jstring_arg(env: &mut JNIEnv<'_>, value: &JString<'_>) -> Option<String> {
    env.get_string(value).ok().map(|s| s.into())
}

/// Called once from Kotlin (`SiliconCoreBridge.init`) to retain the JVM handle
/// for future callbacks from Rust worker threads.
#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_nativeInitJvm<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) {
    if let Ok(vm) = env.get_java_vm() {
        let _ = CACHED_JVM.set(vm);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_coreVersion<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    new_jstring(&mut env, silicon_core::version())
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_healthCheck<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    new_jstring(&mut env, &silicon_core::health_check())
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_preferencesOpen(
    mut env: JNIEnv, _class: JClass, path: JString, legacy: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let path = jstring_arg(&mut env, &path).ok_or_else(|| std::io::Error::other("Missing path"))?;
        let legacy = jstring_arg(&mut env, &legacy)
            .map(|text| serde_json::from_str::<serde_json::Map<String, serde_json::Value>>(&text))
            .transpose().map_err(std::io::Error::other)?;
        config::preferences::open(Path::new(&path), legacy)
    }));
    match result {
        Ok(Ok(Some(values))) => new_jstring(&mut env, &serde_json::Value::Object(values).to_string()),
        Ok(Ok(None)) => std::ptr::null_mut(),
        _ => {
            let _ = env.throw_new("java/io/IOException", "Could not open core preferences");
            std::ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_preferencesEdit(
    mut env: JNIEnv, _class: JClass, path: JString, clear: jboolean, changes: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let path = jstring_arg(&mut env, &path)?;
        let changes = jstring_arg(&mut env, &changes)?;
        let changes = serde_json::from_str(&changes).ok()?;
        config::preferences::edit(Path::new(&path), clear != 0, changes).ok()
    })).ok().flatten();
    match result {
        Some(values) => new_jstring(&mut env, &serde_json::Value::Object(values).to_string()),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_settingsLoad<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    config_dir: JString<'local>,
) -> jstring {
    let Some(dir) = jstring_arg(&mut env, &config_dir) else {
        return new_jstring(&mut env, "{}");
    };
    let result = catch_unwind(AssertUnwindSafe(|| {
        match config::SettingsStore::load(Path::new(&dir)) {
            Ok(store) => {
                let mut map = serde_json::Map::new();
                for key in store.all_keys() {
                    if let Some(value) = store.value(&key) {
                        map.insert(key, setting_to_json(&value));
                    }
                }
                serde_json::Value::Object(map).to_string()
            }
            Err(_) => "{}".to_string(),
        }
    }))
    .unwrap_or_else(|_| "{}".to_string());
    new_jstring(&mut env, &result)
}

fn setting_to_json(value: &config::SettingValue) -> serde_json::Value {
    match value {
        config::SettingValue::String(s) => serde_json::Value::String(s.clone()),
        config::SettingValue::Bool(b) => serde_json::Value::Bool(*b),
        config::SettingValue::Int(i) => serde_json::Value::Number((*i).into()),
        config::SettingValue::Float(f) => serde_json::Number::from_f64(*f)
            .map(serde_json::Value::Number)
            .unwrap_or(serde_json::Value::Null),
        config::SettingValue::StringSet(set) => serde_json::Value::Array(
            set.iter()
                .cloned()
                .map(serde_json::Value::String)
                .collect(),
        ),
        config::SettingValue::Null => serde_json::Value::Null,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_settingsSave<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    config_dir: JString<'local>,
    json_text: JString<'local>,
) -> jboolean {
    let (Some(dir), Some(text)) = (
        jstring_arg(&mut env, &config_dir),
        jstring_arg(&mut env, &json_text),
    ) else {
        return JNI_FALSE;
    };
    let ok = catch_unwind(AssertUnwindSafe(|| {
        let Ok(parsed) = serde_json::from_str::<serde_json::Value>(&text) else {
            return false;
        };
        let Some(object) = parsed.as_object() else {
            return false;
        };
        let mut store = config::SettingsStore::new();
        for (key, value) in object {
            if let Some(converted) = json_to_setting(value) {
                store.put(key, converted);
            }
        }
        store.save(Path::new(&dir)).is_ok()
    }))
    .unwrap_or(false);
    if ok {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

fn json_to_setting(value: &serde_json::Value) -> Option<config::SettingValue> {
    match value {
        serde_json::Value::String(s) => Some(config::SettingValue::String(s.clone())),
        serde_json::Value::Bool(b) => Some(config::SettingValue::Bool(*b)),
        serde_json::Value::Number(n) => {
            if let Some(i) = n.as_i64() {
                Some(config::SettingValue::Int(i))
            } else {
                n.as_f64().map(config::SettingValue::Float)
            }
        }
        serde_json::Value::Array(items) => {
            let mut set = std::collections::BTreeSet::new();
            for item in items {
                let s = item.as_str()?;
                set.insert(s.to_string());
            }
            Some(config::SettingValue::StringSet(set))
        }
        serde_json::Value::Null => Some(config::SettingValue::Null),
        serde_json::Value::Object(_) => None,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_domainReadText<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    config_dir: JString<'local>,
    file_name: JString<'local>,
) -> jstring {
    let (Some(dir), Some(name)) = (
        jstring_arg(&mut env, &config_dir),
        jstring_arg(&mut env, &file_name),
    ) else {
        return std::ptr::null_mut();
    };
    let result = catch_unwind(AssertUnwindSafe(|| {
        config::read_domain_text(Path::new(&dir), &name).ok().flatten()
    }))
    .unwrap_or(None);
    match result {
        Some(text) => new_jstring(&mut env, &text),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_domainWriteText<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    config_dir: JString<'local>,
    file_name: JString<'local>,
    text: JString<'local>,
) -> jboolean {
    let (Some(dir), Some(name), Some(text)) = (
        jstring_arg(&mut env, &config_dir),
        jstring_arg(&mut env, &file_name),
        jstring_arg(&mut env, &text),
    ) else {
        return JNI_FALSE;
    };
    let ok = catch_unwind(AssertUnwindSafe(|| {
        config::write_domain_text(Path::new(&dir), &name, &text).is_ok()
    }))
    .unwrap_or(false);
    if ok {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_domainDeleteFile<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    config_dir: JString<'local>,
    file_name: JString<'local>,
) -> jboolean {
    let (Some(dir), Some(name)) = (
        jstring_arg(&mut env, &config_dir),
        jstring_arg(&mut env, &file_name),
    ) else {
        return JNI_FALSE;
    };
    let ok = catch_unwind(AssertUnwindSafe(|| {
        config::delete_domain_file(Path::new(&dir), &name).is_ok()
    }))
    .unwrap_or(false);
    if ok {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_libraryDedupKey(
    mut env: JNIEnv, _class: JClass, path: JString,
) -> jstring {
    let path = jstring_arg(&mut env, &path).unwrap_or_default();
    new_jstring(&mut env, &library::dedup_key_for_path(&path))
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_libraryCall(
    mut env: JNIEnv, _class: JClass, path: JString, op: JString, args: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let path = jstring_arg(&mut env, &path).ok_or_else(|| std::io::Error::other("Missing database path"))?;
        let op = jstring_arg(&mut env, &op).ok_or_else(|| std::io::Error::other("Missing operation"))?;
        let args = jstring_arg(&mut env, &args).ok_or_else(|| std::io::Error::other("Missing arguments"))?;
        let args = serde_json::from_str(&args).map_err(std::io::Error::other)?;
        let mut db = LibraryDatabase::open(Path::new(&path))?;
        library::call::call(&mut db, &op, args)
    }));
    match result {
        Ok(Ok(value)) => new_jstring(&mut env, &value.to_string()),
        Ok(Err(error)) => {
            let _ = env.throw_new("java/io/IOException", error.to_string());
            std::ptr::null_mut()
        }
        Err(_) => {
            let _ = env.throw_new("java/io/IOException", "Library operation failed");
            std::ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_libraryOpen<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    db_path: JString<'local>,
) -> jboolean {
    let Some(path) = jstring_arg(&mut env, &db_path) else {
        return JNI_FALSE;
    };
    let ok = catch_unwind(AssertUnwindSafe(|| {
        LibraryDatabase::open(Path::new(&path)).is_ok()
    }))
    .unwrap_or(false);
    if ok {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

fn with_db<T>(
    env: &mut JNIEnv<'_>,
    db_path: &JString<'_>,
    default: T,
    f: impl FnOnce(LibraryDatabase) -> T,
) -> T
where
    T: Clone,
{
    let Some(path) = jstring_arg(env, db_path) else {
        return default;
    };
    let fallback = default.clone();
    catch_unwind(AssertUnwindSafe(|| {
        let Ok(db) = LibraryDatabase::open(Path::new(&path)) else {
            return fallback;
        };
        f(db)
    }))
    .unwrap_or(default)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_libraryTrackCount<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    db_path: JString<'local>,
) -> jlong {
    with_db(&mut env, &db_path, 0i64, |db| db.track_count().unwrap_or(0))
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_libraryTrackCountForSource<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    db_path: JString<'local>,
    source_id: JString<'local>,
) -> jlong {
    let Some(source_id) = jstring_arg(&mut env, &source_id) else {
        return 0;
    };
    with_db(&mut env, &db_path, 0i64, |db| {
        db.track_count_for_source(&source_id).unwrap_or(0)
    })
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_libraryEnabledTrackCount<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    db_path: JString<'local>,
    dedupe: jboolean,
) -> jlong {
    let dedupe = dedupe == JNI_TRUE;
    with_db(&mut env, &db_path, 0i64, |db| {
        db.enabled_track_count(dedupe).unwrap_or(0)
    })
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_libraryAllTracksJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    db_path: JString<'local>,
    dedupe: jboolean,
) -> jstring {
    let dedupe = dedupe == JNI_TRUE;
    let text = with_db(&mut env, &db_path, "[]".to_string(), |db| {
        match db.all_tracks(dedupe) {
            Ok(tracks) => library_json::tracks_to_json(&tracks),
            Err(_) => "[]".to_string(),
        }
    });
    new_jstring(&mut env, &text)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_libraryAlbumRowsJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    db_path: JString<'local>,
    dedupe: jboolean,
) -> jstring {
    let dedupe = dedupe == JNI_TRUE;
    let text = with_db(&mut env, &db_path, "[]".to_string(), |db| {
        match db.album_rows(dedupe) {
            Ok(rows) => library_json::album_rows_to_json(&rows),
            Err(_) => "[]".to_string(),
        }
    });
    new_jstring(&mut env, &text)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_libraryArtistRowsJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    db_path: JString<'local>,
    dedupe: jboolean,
) -> jstring {
    let dedupe = dedupe == JNI_TRUE;
    let text = with_db(&mut env, &db_path, "[]".to_string(), |db| {
        match db.artist_rows(dedupe) {
            Ok(rows) => library_json::artist_rows_to_json(&rows),
            Err(_) => "[]".to_string(),
        }
    });
    new_jstring(&mut env, &text)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_libraryAllSourcesJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    db_path: JString<'local>,
) -> jstring {
    let text = with_db(&mut env, &db_path, "[]".to_string(), |db| {
        match db.all_sources() {
            Ok(sources) => library_json::sources_to_json(&sources),
            Err(_) => "[]".to_string(),
        }
    });
    new_jstring(&mut env, &text)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_libraryUpsertSource<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    db_path: JString<'local>,
    id: JString<'local>,
    enabled: jboolean,
    last_sync_ms: jlong,
) -> jboolean {
    let Some(id) = jstring_arg(&mut env, &id) else {
        return JNI_FALSE;
    };
    let source = LibrarySourceEntity {
        id,
        enabled: enabled == JNI_TRUE,
        last_sync_ms,
    };
    let ok = with_db(&mut env, &db_path, false, |db| db.upsert_source(&source).is_ok());
    if ok {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_librarySetSourceEnabled<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    db_path: JString<'local>,
    id: JString<'local>,
    enabled: jboolean,
) -> jboolean {
    let Some(id) = jstring_arg(&mut env, &id) else {
        return JNI_FALSE;
    };
    let enabled = enabled == JNI_TRUE;
    let ok = with_db(&mut env, &db_path, false, |db| {
        db.set_source_enabled(&id, enabled).is_ok()
    });
    if ok {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_librarySetSourceSynced<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    db_path: JString<'local>,
    id: JString<'local>,
    synced_at_ms: jlong,
) -> jboolean {
    let Some(id) = jstring_arg(&mut env, &id) else {
        return JNI_FALSE;
    };
    let ok = with_db(&mut env, &db_path, false, |db| {
        db.set_source_synced(&id, synced_at_ms).is_ok()
    });
    if ok {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_migrationRun<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    config_dir: JString<'local>,
    settings_json: JString<'local>,
    library_prefs_json: JString<'local>,
    library_db_path: JString<'local>,
) -> jstring {
    let Some(dir) = jstring_arg(&mut env, &config_dir) else {
        return new_jstring(&mut env, "{}");
    };
    let settings_raw = jstring_arg(&mut env, &settings_json);
    let library_prefs_raw = jstring_arg(&mut env, &library_prefs_json);
    let library_db_raw = jstring_arg(&mut env, &library_db_path);
    let result = catch_unwind(AssertUnwindSafe(|| {
        let settings = settings_raw
            .as_deref()
            .and_then(|text| serde_json::from_str::<serde_json::Map<String, serde_json::Value>>(text).ok())
            .unwrap_or_default();
        let library_prefs = library_prefs_raw
            .as_deref()
            .and_then(|text| serde_json::from_str::<serde_json::Map<String, serde_json::Value>>(text).ok());
        let db_path = library_db_raw
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(Path::new);
        match migration::run_with_db(Path::new(&dir), &settings, library_prefs.as_ref(), db_path) {
            Ok(outcome) => migration::outcome_to_json(&outcome),
            Err(err) => serde_json::json!({ "errors": [err.to_string()] }).to_string(),
        }
    }))
    .unwrap_or_else(|_| "{}".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_migrationStatus<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    config_dir: JString<'local>,
) -> jstring {
    let Some(dir) = jstring_arg(&mut env, &config_dir) else {
        return new_jstring(&mut env, "{}");
    };
    let result = catch_unwind(AssertUnwindSafe(|| {
        migration::status_json(Path::new(&dir)).unwrap_or_else(|_| "{}".to_string())
    }))
    .unwrap_or_else(|_| "{}".to_string());
    new_jstring(&mut env, &result)
}

#[allow(dead_code)]
fn _touch_library_helpers(_: library::LibraryTrackSourcePair, _: jint) {}

fn new_jstring(env: &mut JNIEnv<'_>, value: &str) -> jstring {
    match env.new_string(value) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut::<jni::sys::_jobject>(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackRepeatFromStorage<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    value: JString<'local>,
) -> jstring {
    let value = jstring_arg(&mut env, &value);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::playback::from_storage(value.as_deref())
            .storage_value()
            .to_string()
    }))
    .unwrap_or_else(|_| "none".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackRepeatNativeValue<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    value: JString<'local>,
) -> jint {
    let value = jstring_arg(&mut env, &value);
    catch_unwind(AssertUnwindSafe(|| {
        silicon_core::playback::from_storage(value.as_deref()).native_value()
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackRepeatFlagsForExtension<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    extension: JString<'local>,
) -> jint {
    let extension = jstring_arg(&mut env, &extension).unwrap_or_default();
    catch_unwind(AssertUnwindSafe(|| {
        silicon_core::playback::flags_for_extension(&extension)
    }))
    .unwrap_or(silicon_core::playback::REPEAT_CAP_TRACK)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackRepeatAvailableModesJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    flags: jint,
    include_subtune: jboolean,
    include_track: jboolean,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let modes = silicon_core::playback::available_modes(
            flags,
            include_subtune != 0,
            include_track != 0,
        );
        let values: Vec<&str> = modes.iter().map(|mode| mode.storage_value()).collect();
        serde_json::to_string(&values).unwrap_or_else(|_| "[]".to_string())
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackRepeatResolveForFlags<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    preferred_storage: JString<'local>,
    flags: jint,
    include_subtune: jboolean,
    include_track: jboolean,
) -> jstring {
    let preferred = jstring_arg(&mut env, &preferred_storage);
    let result = catch_unwind(AssertUnwindSafe(|| {
        let preferred = silicon_core::playback::from_storage(preferred.as_deref());
        silicon_core::playback::resolve_for_flags(
            preferred,
            flags,
            include_subtune != 0,
            include_track != 0,
        )
        .storage_value()
        .to_string()
    }))
    .unwrap_or_else(|_| "none".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackRepeatCycle<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    active_storage: JString<'local>,
    flags: jint,
    include_subtune: jboolean,
    include_track: jboolean,
) -> jstring {
    let active = jstring_arg(&mut env, &active_storage);
    let result = catch_unwind(AssertUnwindSafe(|| {
        let active = silicon_core::playback::from_storage(active.as_deref());
        silicon_core::playback::cycle(
            active,
            flags,
            include_subtune != 0,
            include_track != 0,
        )
        .map(|mode| mode.storage_value().to_string())
        .unwrap_or_default()
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackResolveAdjacentIndex<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    current_index: jint,
    offset: jint,
    size: jint,
    wrap: jboolean,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        silicon_core::playback::resolve_adjacent_index(current_index, offset, size, wrap != 0)
            .unwrap_or(i32::MIN)
    }))
    .unwrap_or(i32::MIN)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSubtuneIndex(
    _env: JNIEnv,
    _class: JClass,
    index: jint,
    count: jint,
) -> jint {
    silicon_core::playback::snapshot::subtune_index(index, count)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackTrackSnapshot(
    mut env: JNIEnv,
    _class: JClass,
    snapshot: JString,
    subtune: JString,
) -> jstring {
    let raw = jstring_arg(&mut env, &snapshot).unwrap_or_default();
    let subtune = jstring_arg(&mut env, &subtune).unwrap_or_default();
    let resolved = catch_unwind(AssertUnwindSafe(|| {
        let snapshot =
            serde_json::from_str::<silicon_core::playback::snapshot::TrackSnapshot>(&raw).ok()?;
        serde_json::to_string(&snapshot.resolve(&subtune)).ok()
    }))
    .ok()
    .flatten();
    match resolved {
        Some(value) => new_jstring(&mut env, &value),
        None => {
            let _ = env.throw_new(
                "java/lang/IllegalArgumentException",
                "Invalid playback snapshot",
            );
            std::ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackNowPlayingText(
    mut env: JNIEnv,
    _class: JClass,
    title: JString,
    album: JString,
    count: jint,
    subtune: JString,
) -> jstring {
    let title = jstring_arg(&mut env, &title).unwrap_or_default();
    let album = jstring_arg(&mut env, &album).unwrap_or_default();
    let subtune = jstring_arg(&mut env, &subtune).unwrap_or_default();
    let (title, album) =
        silicon_core::playback::snapshot::now_playing_text(title, album, count, &subtune);
    let result = serde_json::json!([title, album]).to_string();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackObserveAndroidEnd(
    _env: JNIEnv,
    _class: JClass,
    natural: jboolean,
    playing: jboolean,
    suppressed: jboolean,
    source_present: jboolean,
    override_consumed: jboolean,
    position: jdouble,
    duration: jdouble,
) -> jint {
    silicon_core::playback::state::observe_android_end(
        natural != 0,
        playing != 0,
        suppressed != 0,
        source_present != 0,
        override_consumed != 0,
        position,
        duration,
    ) as jint
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackRearmDurationOverride(
    _env: JNIEnv,
    _class: JClass,
    position: jdouble,
    duration: jdouble,
) -> jboolean {
    silicon_core::playback::state::rearm_duration_override(position, duration) as jboolean
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackObserveDesktopEnd(
    _env: JNIEnv,
    _class: JClass,
    natural: jboolean,
    playing: jboolean,
    previous_position: jdouble,
    position: jdouble,
    duration: jdouble,
) -> jint {
    silicon_core::playback::state::observe_desktop_end(
        natural != 0,
        playing != 0,
        previous_position,
        position,
        duration,
    ) as jint
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackResumePosition(
    _env: JNIEnv,
    _class: JClass,
    position: jdouble,
    duration: jdouble,
) -> jdouble {
    silicon_core::playback::state::resume_position(position, duration).unwrap_or(f64::NAN)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackRestoredPlaylistMatches(
    mut env: JNIEnv,
    _class: JClass,
    stored: JString,
    entry: JString,
    source: JString,
) -> jboolean {
    let stored = jstring_arg(&mut env, &stored);
    let entry = jstring_arg(&mut env, &entry).unwrap_or_default();
    let source = jstring_arg(&mut env, &source).unwrap_or_default();
    catch_unwind(AssertUnwindSafe(|| {
        silicon_core::playback::state::restored_playlist_matches(stored.as_deref(), &entry, &source)
    }))
    .unwrap_or(false) as jboolean
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackDecoderOrder(
    mut env: JNIEnv,
    _class: JClass,
    decoders: JString,
) -> jstring {
    let raw = jstring_arg(&mut env, &decoders).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let decoders = serde_json::from_str::<Vec<(String, i32)>>(&raw).unwrap_or_default();
        serde_json::to_string(&silicon_core::playback::state::normalized_decoder_order(
            decoders,
        ))
        .unwrap_or_else(|_| "[]".to_string())
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSnapshotPosition(
    _env: JNIEnv,
    _class: JClass,
    deferred: jdouble,
    duration: jdouble,
) -> jdouble {
    silicon_core::playback::state::snapshot_position(deferred, duration)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackShuffleIndices(
    mut env: JNIEnv,
    _class: JClass,
    size: jint,
) -> jni::sys::jintArray {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let indices = silicon_core::playback::queue::shuffled_indices(size).ok()?;
        let array = env.new_int_array(indices.len() as jint).ok()?;
        env.set_int_array_region(&array, 0, &indices).ok()?;
        Some(array.into_raw())
    }))
    .ok()
    .flatten();
    result.unwrap_or_else(|| {
        let _ = env.throw_new(
            "java/lang/IllegalStateException",
            "Unable to shuffle playback queue",
        );
        std::ptr::null_mut()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackDecoderFallbackMessage(
    mut env: JNIEnv,
    _class: JClass,
    unavailable: JString,
    fallback: JString,
) -> jstring {
    let unavailable = jstring_arg(&mut env, &unavailable).unwrap_or_default();
    let fallback = jstring_arg(&mut env, &fallback).unwrap_or_default();
    new_jstring(
        &mut env,
        &silicon_core::playback::state::decoder_fallback_message(&unavailable, &fallback),
    )
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackPreviousAction(
    _env: JNIEnv,
    _class: JClass,
    restart: jboolean,
    loaded: jboolean,
    position: jdouble,
    previous: jboolean,
) -> jint {
    silicon_core::playback::state::previous_action(
        restart != 0,
        loaded != 0,
        position,
        previous != 0,
    ) as jint
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackEndAction(
    mut env: JNIEnv,
    _class: JClass,
    mode: JString,
) -> jint {
    let mode = jstring_arg(&mut env, &mode);
    silicon_core::playback::state::end_action(silicon_core::playback::from_storage(mode.as_deref()))
        as jint
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSubtuneTransportFlags(
    _env: JNIEnv,
    _class: JClass,
    loaded: jboolean,
    index: jint,
    count: jint,
    previous_subtune: jboolean,
    next_subtune: jboolean,
    previous_track: jboolean,
    next_track: jboolean,
) -> jint {
    silicon_core::playback::state::subtune_transport_flags(
        loaded != 0,
        index,
        count,
        previous_subtune != 0,
        next_subtune != 0,
        previous_track != 0,
        next_track != 0,
    )
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSetNextDecoder(
    mut env: JNIEnv,
    _class: JClass,
    decoder: JString,
) {
    silicon_core::playback::state::set_next_decoder(jstring_arg(&mut env, &decoder));
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackTakeNextDecoder(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    silicon_core::playback::state::take_next_decoder()
        .map(|decoder| new_jstring(&mut env, &decoder))
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playlistParseLibraryStateJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &raw);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::playlists::parse_library_state_json(raw.as_deref()).to_string()
    }))
    .unwrap_or_else(|_| r#"{"favorites":[],"playlists":[],"folders":[]}"#.to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playlistParseEntriesJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &raw);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::playlists::parse_playlist_entries_json(raw.as_deref()).to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playlistParseStoredJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &raw);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::playlists::parse_stored_playlist_json(raw.as_deref())
            .map(|value| value.to_string())
            .unwrap_or_default()
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playlistParseIndex<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    index_raw: JString<'local>,
    favorites_raw: JString<'local>,
    file_names_json: JString<'local>,
    file_texts_json: JString<'local>,
) -> jstring {
    let index_raw = jstring_arg(&mut env, &index_raw);
    let favorites_raw = jstring_arg(&mut env, &favorites_raw);
    let names_raw = jstring_arg(&mut env, &file_names_json).unwrap_or_else(|| "[]".to_string());
    let texts_raw = jstring_arg(&mut env, &file_texts_json).unwrap_or_else(|| "[]".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let names: Vec<String> = serde_json::from_str(&names_raw).unwrap_or_default();
        let texts: Vec<Option<String>> = serde_json::from_str(&texts_raw).unwrap_or_default();
        let files: Vec<(String, Option<String>)> = names.into_iter().zip(texts).collect();
        silicon_core::playlists::parse_library_index(
            index_raw.as_deref(),
            favorites_raw.as_deref(),
            &files,
        )
        .to_string()
    }))
    .unwrap_or_else(|_| r#"{"favorites":[],"playlists":[],"folders":[]}"#.to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playlistSortEntriesJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    entries_json: JString<'local>,
    sort_mode: JString<'local>,
) -> jstring {
    let entries = jstring_arg(&mut env, &entries_json).unwrap_or_else(|| "[]".to_string());
    let mode = jstring_arg(&mut env, &sort_mode).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let parsed = serde_json::from_str::<serde_json::Value>(&entries).unwrap_or(serde_json::json!([]));
        silicon_core::playlists::sort_entries_by_mode(&parsed, &mode).to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playlistSortPlaylistsJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    playlists_json: JString<'local>,
    sort_mode: JString<'local>,
) -> jstring {
    let playlists = jstring_arg(&mut env, &playlists_json).unwrap_or_else(|| "[]".to_string());
    let mode = jstring_arg(&mut env, &sort_mode).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let parsed = serde_json::from_str::<serde_json::Value>(&playlists).unwrap_or(serde_json::json!([]));
        silicon_core::playlists::sort_playlists_by_mode(&parsed, &mode).to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_recentsDecodeRecentEntriesJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
    max_items: jint,
    per_subtune_rows: jboolean,
) -> jstring {
    let raw = jstring_arg(&mut env, &raw);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::recents::decode_recent_entries(
            raw.as_deref(),
            max_items,
            per_subtune_rows == JNI_TRUE,
        )
        .to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_recentsEncodeRecentEntriesJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    entries_json: JString<'local>,
    max_items: jint,
    per_subtune_rows: jboolean,
) -> jstring {
    let entries = jstring_arg(&mut env, &entries_json).unwrap_or_else(|| "[]".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let parsed =
            serde_json::from_str::<serde_json::Value>(&entries).unwrap_or(serde_json::json!([]));
        silicon_core::recents::encode_recent_entries(
            &parsed,
            max_items,
            per_subtune_rows == JNI_TRUE,
        )
        .to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_recentsDecodePinnedEntriesJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
    max_items: jint,
) -> jstring {
    let raw = jstring_arg(&mut env, &raw);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::recents::decode_pinned_home_entries(raw.as_deref(), max_items).to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_recentsEncodePinnedEntriesJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    entries_json: JString<'local>,
    max_items: jint,
) -> jstring {
    let entries = jstring_arg(&mut env, &entries_json).unwrap_or_else(|| "[]".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let parsed =
            serde_json::from_str::<serde_json::Value>(&entries).unwrap_or(serde_json::json!([]));
        silicon_core::recents::encode_pinned_home_entries(&parsed, max_items).to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_recentsNormalizeSourceIdentity<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> jstring {
    let path = jstring_arg(&mut env, &path);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::recents::normalize_source_identity(path.as_deref()).unwrap_or_default()
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_recentsSamePath<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    a: JString<'local>,
    b: JString<'local>,
) -> jboolean {
    let a = jstring_arg(&mut env, &a);
    let b = jstring_arg(&mut env, &b);
    let same = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::recents::same_path(a.as_deref(), b.as_deref())
    }))
    .unwrap_or(false);
    if same {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_recentsSameRecentTrack<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    a_path: JString<'local>,
    a_subtune: jint,
    b_path: JString<'local>,
    b_subtune: jint,
) -> jboolean {
    let a_path = jstring_arg(&mut env, &a_path);
    let b_path = jstring_arg(&mut env, &b_path);
    let same = catch_unwind(AssertUnwindSafe(|| {
        let a = if a_subtune < 0 { None } else { Some(a_subtune) };
        let b = if b_subtune < 0 { None } else { Some(b_subtune) };
        silicon_core::recents::same_recent_track(a_path.as_deref(), a, b_path.as_deref(), b)
    }))
    .unwrap_or(false);
    if same {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sourceParseHttpJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    input: JString<'local>,
) -> jstring {
    let input = jstring_arg(&mut env, &input);
    let result = catch_unwind(AssertUnwindSafe(|| {
        let Some(spec) = silicon_core::source::parse_http_source_spec(input.as_deref().unwrap_or(""))
        else {
            return String::new();
        };
        serde_json::json!({
            "scheme": spec.scheme,
            "host": spec.host,
            "port": spec.port,
            "path": spec.path,
            "query": spec.query,
            "username": spec.username,
            "password": spec.password,
        })
        .to_string()
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

fn http_spec_from_json(value: &serde_json::Value) -> Option<silicon_core::source::HttpSourceSpec> {
    let object = value.as_object()?;
    let scheme = object.get("scheme")?.as_str()?.to_string();
    let host = object.get("host")?.as_str()?.to_string();
    let port = object.get("port").and_then(serde_json::Value::as_i64).and_then(|p| u16::try_from(p).ok());
    let path = object.get("path").and_then(serde_json::Value::as_str).unwrap_or("/").to_string();
    let query = object.get("query").and_then(serde_json::Value::as_str).map(str::to_string);
    let username = object.get("username").and_then(serde_json::Value::as_str).map(str::to_string);
    let password = object.get("password").and_then(serde_json::Value::as_str).map(str::to_string);
    Some(silicon_core::source::HttpSourceSpec {
        scheme,
        host,
        port,
        path,
        query,
        username,
        password,
    })
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sourceBuildHttpId<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    spec_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &spec_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let parsed = serde_json::from_str::<serde_json::Value>(&raw).ok();
        parsed
            .as_ref()
            .and_then(http_spec_from_json)
            .map(|spec| silicon_core::source::build_http_source_id(&spec))
            .unwrap_or_default()
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sourceBuildHttpRequestUri<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    spec_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &spec_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let parsed = serde_json::from_str::<serde_json::Value>(&raw).ok();
        parsed
            .as_ref()
            .and_then(http_spec_from_json)
            .map(|spec| silicon_core::source::build_http_request_uri(&spec))
            .unwrap_or_default()
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sourceNormalizeHttpPath<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> jstring {
    let path = jstring_arg(&mut env, &path);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::source::normalize_http_path(path.as_deref())
    }))
    .unwrap_or_else(|_| "/".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sourceNormalizeHttpDirectoryPath<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> jstring {
    let path = jstring_arg(&mut env, &path);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::source::normalize_http_directory_path(path.as_deref())
    }))
    .unwrap_or_else(|_| "/".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sourceParseSmbJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    input: JString<'local>,
) -> jstring {
    let input = jstring_arg(&mut env, &input);
    let result = catch_unwind(AssertUnwindSafe(|| {
        let Some(spec) = silicon_core::source::parse_smb_source_spec(input.as_deref().unwrap_or(""))
        else {
            return String::new();
        };
        serde_json::json!({
            "host": spec.host,
            "share": spec.share,
            "path": spec.path.unwrap_or_default(),
            "username": spec.username.unwrap_or_default(),
            "password": spec.password.unwrap_or_default(),
        })
        .to_string()
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

fn smb_spec_from_json(value: &serde_json::Value) -> Option<silicon_core::source::SmbSourceSpec> {
    let object = value.as_object()?;
    let host = object.get("host").and_then(serde_json::Value::as_str)?;
    let share = object.get("share").and_then(serde_json::Value::as_str).unwrap_or("");
    let path = object.get("path").and_then(serde_json::Value::as_str);
    let username = object.get("username").and_then(serde_json::Value::as_str);
    let password = object.get("password").and_then(serde_json::Value::as_str);
    silicon_core::source::build_smb_source_spec(host, share, path, username, password)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sourceBuildSmbId<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    spec_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &spec_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        serde_json::from_str::<serde_json::Value>(&raw)
            .ok()
            .as_ref()
            .and_then(smb_spec_from_json)
            .map(|spec| silicon_core::source::build_smb_source_id(&spec))
            .unwrap_or_default()
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sourceBuildSmbRequestUri<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    spec_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &spec_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        serde_json::from_str::<serde_json::Value>(&raw)
            .ok()
            .as_ref()
            .and_then(smb_spec_from_json)
            .map(|spec| silicon_core::source::build_smb_request_uri(&spec))
            .unwrap_or_default()
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sourceNormalizeSmbPathForShare<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> jstring {
    let path = jstring_arg(&mut env, &path);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::source::normalize_smb_path_for_share(path.as_deref()).unwrap_or_default()
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_networkNodesDecodeJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &raw);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::network::decode_network_nodes(raw.as_deref()).to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_networkNodesEncodeJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    nodes_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &nodes_json).unwrap_or_else(|| "[]".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let parsed =
            serde_json::from_str::<serde_json::Value>(&raw).unwrap_or(serde_json::json!([]));
        silicon_core::network::encode_network_nodes(&parsed).to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_networkNodeResolveSourceId<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    node_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &node_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let node = serde_json::from_str::<serde_json::Value>(&raw).unwrap_or(serde_json::Value::Null);
        match silicon_core::network::resolve_node_source_id(&node) {
            serde_json::Value::String(text) => text,
            _ => String::new(),
        }
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_networkNodeResolveOpenInput<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    node_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &node_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let node = serde_json::from_str::<serde_json::Value>(&raw).unwrap_or(serde_json::Value::Null);
        match silicon_core::network::resolve_node_open_input(&node) {
            serde_json::Value::String(text) => text,
            _ => String::new(),
        }
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_networkNodeResolveHttpRootPath<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    node_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &node_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let node = serde_json::from_str::<serde_json::Value>(&raw).unwrap_or(serde_json::Value::Null);
        match silicon_core::network::resolve_node_http_root_path(&node) {
            serde_json::Value::String(text) => text,
            _ => String::new(),
        }
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_networkNodeResolveDisplaySource<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    node_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &node_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let node = serde_json::from_str::<serde_json::Value>(&raw).unwrap_or(serde_json::Value::Null);
        match silicon_core::network::resolve_node_display_source(&node) {
            serde_json::Value::String(text) => text,
            _ => String::new(),
        }
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_networkNodeResolveDisplayTitle<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    node_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &node_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let node = serde_json::from_str::<serde_json::Value>(&raw).unwrap_or(serde_json::Value::Null);
        match silicon_core::network::resolve_node_display_title(&node) {
            serde_json::Value::String(text) => text,
            _ => String::new(),
        }
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_networkMergeSourceMetadata<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    nodes_json: JString<'local>,
    source_id: JString<'local>,
    title: JString<'local>,
    artist: JString<'local>,
) -> jstring {
    let nodes = jstring_arg(&mut env, &nodes_json).unwrap_or_else(|| "[]".to_string());
    let source = jstring_arg(&mut env, &source_id).unwrap_or_default();
    let title = jstring_arg(&mut env, &title);
    let artist = jstring_arg(&mut env, &artist);
    let result = catch_unwind(AssertUnwindSafe(|| {
        let parsed = serde_json::from_str::<serde_json::Value>(&nodes).unwrap_or(serde_json::json!([]));
        silicon_core::network::merge_network_source_metadata(
            &parsed,
            &source,
            title.as_deref(),
            artist.as_deref(),
        )
        .to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

fn credential_model_from_json(raw: &str) -> silicon_core::network::CredentialStoreModel {
    silicon_core::network::CredentialStoreModel::from_json(Some(raw))
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_credentialsDecodeJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &raw);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::network::CredentialStoreModel::from_json(raw.as_deref()).to_json()
    }))
    .unwrap_or_else(|_| r#"{"version":1,"smb":[],"http":[]}"#.to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_credentialsRememberSmb<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    model_json: JString<'local>,
    spec_json: JString<'local>,
    username: JString<'local>,
    password: JString<'local>,
) -> jstring {
    let model = jstring_arg(&mut env, &model_json).unwrap_or_default();
    let spec = jstring_arg(&mut env, &spec_json).unwrap_or_default();
    let username = jstring_arg(&mut env, &username);
    let password = jstring_arg(&mut env, &password);
    let result = catch_unwind(AssertUnwindSafe(|| {
        let mut store = credential_model_from_json(&model);
        let parsed = serde_json::from_str::<serde_json::Value>(&spec).ok();
        if let Some(spec) = parsed.as_ref().and_then(smb_spec_from_json) {
            store.remember_smb(&spec, username.as_deref(), password.as_deref());
        }
        store.to_json()
    }))
    .unwrap_or_else(|_| model);
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_credentialsRememberHttp<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    model_json: JString<'local>,
    spec_json: JString<'local>,
    username: JString<'local>,
    password: JString<'local>,
) -> jstring {
    let model = jstring_arg(&mut env, &model_json).unwrap_or_default();
    let spec = jstring_arg(&mut env, &spec_json).unwrap_or_default();
    let username = jstring_arg(&mut env, &username);
    let password = jstring_arg(&mut env, &password);
    let result = catch_unwind(AssertUnwindSafe(|| {
        let mut store = credential_model_from_json(&model);
        let parsed = serde_json::from_str::<serde_json::Value>(&spec).ok();
        if let Some(spec) = parsed.as_ref().and_then(http_spec_from_json) {
            store.remember_http(&spec, username.as_deref(), password.as_deref());
        }
        store.to_json()
    }))
    .unwrap_or_else(|_| model);
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_credentialsApplySmb<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    model_json: JString<'local>,
    spec_json: JString<'local>,
) -> jstring {
    let model = jstring_arg(&mut env, &model_json).unwrap_or_default();
    let spec = jstring_arg(&mut env, &spec_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let store = credential_model_from_json(&model);
        let parsed = serde_json::from_str::<serde_json::Value>(&spec).ok();
        let Some(spec) = parsed.as_ref().and_then(smb_spec_from_json) else {
            return "{}".to_string();
        };
        let applied = store.apply_smb(&spec);
        serde_json::json!({
            "host": applied.host,
            "share": applied.share,
            "path": applied.path.unwrap_or_default(),
            "username": applied.username.unwrap_or_default(),
            "password": applied.password.unwrap_or_default(),
        })
        .to_string()
    }))
    .unwrap_or_else(|_| "{}".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_credentialsApplyHttp<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    model_json: JString<'local>,
    spec_json: JString<'local>,
) -> jstring {
    let model = jstring_arg(&mut env, &model_json).unwrap_or_default();
    let spec = jstring_arg(&mut env, &spec_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let store = credential_model_from_json(&model);
        let parsed = serde_json::from_str::<serde_json::Value>(&spec).ok();
        let Some(spec) = parsed.as_ref().and_then(http_spec_from_json) else {
            return "{}".to_string();
        };
        let applied = store.apply_http(&spec);
        serde_json::json!({
            "scheme": applied.scheme,
            "host": applied.host,
            "port": applied.port,
            "path": applied.path,
            "query": applied.query,
            "username": applied.username,
            "password": applied.password,
        })
        .to_string()
    }))
    .unwrap_or_else(|_| "{}".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_credentialsClear<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    model_json: JString<'local>,
) -> jstring {
    let model = jstring_arg(&mut env, &model_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let mut store = credential_model_from_json(&model);
        store.clear();
        store.to_json()
    }))
    .unwrap_or_else(|_| model);
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sessionDecodeSnapshotJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &raw).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| silicon_core::session::decode_snapshot_json(&raw)))
        .unwrap_or_else(|_| "null".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sessionEncodeSnapshotJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    snapshot_json: JString<'local>,
) -> jstring {
    let snapshot = jstring_arg(&mut env, &snapshot_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::session::encode_snapshot_json(&snapshot).unwrap_or_default()
    }))
    .unwrap_or_else(|_| String::new());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_sessionHasValidPosition<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    position_seconds: jdouble,
    duration_seconds: jdouble,
) -> jboolean {
    let valid = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::session::has_valid_position(position_seconds, duration_seconds)
    }))
    .unwrap_or(false);
    if valid {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_portingBuildExport<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    config_version: jint,
    app_version: JString<'local>,
    app_platform: JString<'local>,
    generated_at: jlong,
    catalog_json: JString<'local>,
    values_json: JString<'local>,
    selection_json: JString<'local>,
) -> jstring {
    let app_version = jstring_arg(&mut env, &app_version).unwrap_or_default();
    let app_platform = jstring_arg(&mut env, &app_platform).unwrap_or_default();
    let catalog = jstring_arg(&mut env, &catalog_json).unwrap_or_default();
    let values = jstring_arg(&mut env, &values_json).unwrap_or_default();
    let selection = jstring_arg(&mut env, &selection_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let selection = parse_selection(&selection);
        let env_spec = silicon_core::porting::PortingEnv {
            config_version,
            app_version,
            app_platform,
            generated_at,
        };
        let (text, key_count) =
            silicon_core::porting::build_export(&env_spec, &catalog, &values, &selection);
        serde_json::json!({"text": text, "keyCount": key_count}).to_string()
    }))
    .unwrap_or_else(|_| "{}".to_string());
    new_jstring(&mut env, &result)
}

fn parse_selection(json_text: &str) -> silicon_core::porting::PortingSelection {
    let Ok(value) = serde_json::from_str::<serde_json::Value>(json_text) else {
        return silicon_core::porting::PortingSelection::new(Vec::new());
    };
    let ids = value
        .as_array()
        .map(|items| {
            items
                .iter()
                .filter_map(|item| item.as_str().map(str::to_string))
                .collect::<Vec<_>>()
        })
        .unwrap_or_default();
    silicon_core::porting::PortingSelection::new(ids)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_portingPrepareImport<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    catalog_json: JString<'local>,
    text: JString<'local>,
) -> jstring {
    let catalog = jstring_arg(&mut env, &catalog_json).unwrap_or_default();
    let text = jstring_arg(&mut env, &text).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::porting::prepare_import(&catalog, &text).to_string()
    }))
    .unwrap_or_else(|_| "{}".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_portingApplyImport<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    catalog_json: JString<'local>,
    text: JString<'local>,
    selection_json: JString<'local>,
) -> jstring {
    let catalog = jstring_arg(&mut env, &catalog_json).unwrap_or_default();
    let text = jstring_arg(&mut env, &text).unwrap_or_default();
    let selection = jstring_arg(&mut env, &selection_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let selection = parse_selection(&selection);
        silicon_core::porting::apply_import(&catalog, &text, &selection).to_string()
    }))
    .unwrap_or_else(|_| "{}".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_portingDynamicKey<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    key: JString<'local>,
) -> jstring {
    let key = jstring_arg(&mut env, &key).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        match silicon_core::porting::dynamic_key(&key) {
            Some((tag, default, only_when_set)) => serde_json::json!({
                "found": true,
                "t": tag,
                "default": default.as_json(),
                "onlyWhenSet": only_when_set,
            })
            .to_string(),
            None => "{\"found\":false}".to_string(),
        }
    }))
    .unwrap_or_else(|_| "{\"found\":false}".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_portingAudioResetKeys<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cores_json: JString<'local>,
    all_keys_json: JString<'local>,
) -> jstring {
    let cores = jstring_arg(&mut env, &cores_json).unwrap_or_default();
    let all_keys = jstring_arg(&mut env, &all_keys_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let cores: Vec<String> = serde_json::from_str(&cores).unwrap_or_default();
        let all_keys: Vec<String> = serde_json::from_str(&all_keys).unwrap_or_default();
        serde_json::Value::Array(
            silicon_core::porting::audio_reset_keys(&cores, &all_keys)
                .into_iter()
                .map(serde_json::Value::String)
                .collect(),
        )
        .to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_portingParseDocument<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    text: JString<'local>,
) -> jstring {
    let text = jstring_arg(&mut env, &text).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let Some(meta) = silicon_core::porting::read_meta(&text) else {
            return serde_json::json!({"ok": false}).to_string();
        };
        let mut items = Vec::new();
        let ok = silicon_core::porting::iterate_entries(&text, |entry_id, key, raw| {
            let item = match raw {
                silicon_core::porting::RawValue::Known(ty, value) => serde_json::json!({
                    "entryId": entry_id,
                    "key": key,
                    "malformed": false,
                    "t": ty.tag(),
                    "v": value,
                }),
                silicon_core::porting::RawValue::Malformed(reason) => serde_json::json!({
                    "entryId": entry_id,
                    "key": key,
                    "malformed": true,
                    "reason": reason,
                }),
            };
            items.push(item);
        });
        if !ok {
            return serde_json::json!({"ok": false}).to_string();
        }
        serde_json::json!({
            "ok": true,
            "meta": {
                "configVersion": meta.config_version,
                "appVersion": meta.app_version,
                "appPlatform": meta.app_platform,
                "generatedAt": meta.generated_at,
            },
            "items": items,
        })
        .to_string()
    }))
    .unwrap_or_else(|_| "{\"ok\":false}".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_effectsParseDescriptorsJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    json_text: JString<'local>,
) -> jstring {
    let text = jstring_arg(&mut env, &json_text).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let descriptors = silicon_core::effects::parse_descriptors_json(Some(&text));
        serde_json::Value::Array(
            descriptors
                .iter()
                .map(silicon_core::effects::descriptors::descriptor_to_json)
                .collect(),
        )
        .to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_effectsDefaultDescriptorsJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let descriptors = silicon_core::effects::default_descriptors();
        serde_json::Value::Array(
            descriptors
                .iter()
                .map(silicon_core::effects::descriptors::descriptor_to_json)
                .collect(),
        )
        .to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_effectsChainFromJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    json_text: JString<'local>,
) -> jstring {
    let text = jstring_arg(&mut env, &json_text).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::effects::EffectChain::from_json(Some(&text)).to_json()
    }))
    .unwrap_or_else(|_| silicon_core::effects::EffectChain::default().to_json());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_effectsSynthesizeChainFromLegacy<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    settings_json: JString<'local>,
    force_mono: jboolean,
) -> jstring {
    let text = jstring_arg(&mut env, &settings_json).unwrap_or_default();
    let force_mono = force_mono == JNI_TRUE;
    let result = catch_unwind(AssertUnwindSafe(|| {
        let Ok(value) = serde_json::from_str::<serde_json::Value>(&text) else {
            return silicon_core::effects::EffectChain::default().to_json();
        };
        let Some(obj) = value.as_object() else {
            return silicon_core::effects::EffectChain::default().to_json();
        };
        let settings = dsp_settings_from_obj(obj);
        silicon_core::effects::synthesize_chain_from_legacy(&settings, force_mono).to_json()
    }))
    .unwrap_or_else(|_| silicon_core::effects::EffectChain::default().to_json());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_effectsNormalizeDsp<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    field: JString<'local>,
    value: jint,
) -> jint {
    let field = jstring_arg(&mut env, &field).unwrap_or_default();
    catch_unwind(AssertUnwindSafe(|| match field.as_str() {
        "bass_depth" => silicon_core::effects::normalize_bass_depth(value),
        "bass_range" => silicon_core::effects::normalize_bass_range(value),
        "surround_delay_ms" => silicon_core::effects::normalize_surround_delay_ms(value),
        _ => value,
    }))
    .unwrap_or(value)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_effectsSpatializerFromJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    json_text: JString<'local>,
) -> jstring {
    let text = jstring_arg(&mut env, &json_text).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::effects::SpatializerConfig::from_json(Some(&text)).to_json()
    }))
    .unwrap_or_else(|_| silicon_core::effects::SpatializerConfig::default().to_json());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_effectsSpatializerWithPreset<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    json_text: JString<'local>,
    preset: JString<'local>,
) -> jstring {
    let (text, preset) = (
        jstring_arg(&mut env, &json_text).unwrap_or_default(),
        jstring_arg(&mut env, &preset).unwrap_or_default(),
    );
    let result = catch_unwind(AssertUnwindSafe(|| {
        let config = silicon_core::effects::SpatializerConfig::from_json(Some(&text));
        let preset = silicon_core::effects::spatializer::SpatializerPreset::from_id(Some(&preset));
        config.with_preset(preset).to_json()
    }))
    .unwrap_or_else(|_| silicon_core::effects::SpatializerConfig::default().to_json());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_effectsSpatializerToJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    config_json: JString<'local>,
) -> jstring {
    let text = jstring_arg(&mut env, &config_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::effects::SpatializerConfig::from_json(Some(&text)).to_json()
    }))
    .unwrap_or_else(|_| silicon_core::effects::SpatializerConfig::default().to_json());
    new_jstring(&mut env, &result)
}

/// Shared responder: the number of JSON fields read must match what Kotlin
/// sends. Keeps the defaults of DspSettings in one place (Rust).
fn dsp_settings_from_obj(
    obj: &serde_json::Map<String, serde_json::Value>,
) -> silicon_core::effects::DspSettings {
    let defaults = silicon_core::effects::DspSettings::default();
    let bool_of = |key: &str, default: bool| match obj.get(key) {
        Some(serde_json::Value::Bool(b)) => *b,
        _ => default,
    };
    let int_of = |key: &str, default: i32| match obj.get(key) {
        Some(serde_json::Value::Number(n)) => n.as_i64().map(|v| v as i32).unwrap_or(default),
        Some(serde_json::Value::Bool(b)) => {
            if *b {
                1
            } else {
                0
            }
        }
        _ => default,
    };
    silicon_core::effects::DspSettings {
        bass_enabled: bool_of("bassEnabled", defaults.bass_enabled),
        bass_depth: int_of("bassDepth", defaults.bass_depth),
        bass_range: int_of("bassRange", defaults.bass_range),
        surround_enabled: bool_of("surroundEnabled", defaults.surround_enabled),
        surround_depth: int_of("surroundDepth", defaults.surround_depth),
        surround_delay_ms: int_of("surroundDelayMs", defaults.surround_delay_ms),
        reverb_enabled: bool_of("reverbEnabled", defaults.reverb_enabled),
        reverb_depth: int_of("reverbDepth", defaults.reverb_depth),
        reverb_preset: int_of("reverbPreset", defaults.reverb_preset),
        bitcrush_enabled: bool_of("bitCrushEnabled", defaults.bitcrush_enabled),
        bitcrush_bits: int_of("bitCrushBits", defaults.bitcrush_bits),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_corePrefsPlanPush<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    key: JString<'local>,
    value_json: JString<'local>,
    extra: JString<'local>,
) -> jstring {
    let key = jstring_arg(&mut env, &key).unwrap_or_default();
    let value = jstring_arg(&mut env, &value_json).unwrap_or_default();
    let extra = jstring_arg(&mut env, &extra).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let value: serde_json::Value =
            serde_json::from_str(&value).unwrap_or(serde_json::Value::Null);
        let extra = if extra.is_empty() { None } else { Some(extra.as_str()) };
        silicon_core::core_prefs::plan_core_push(&key, &value, extra).to_json()
    }))
    .unwrap_or_else(|_| "{\"kind\":\"none\"}".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_corePrefsUnknownDurationTargets<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let targets = [
            (silicon_core::core_prefs::DECODER_GAME_MUSIC_EMU, "gme.unknown_duration_seconds"),
            (
                silicon_core::core_prefs::DECODER_LIB_SID_PLAY_FP,
                "sidplayfp.unknown_duration_seconds",
            ),
            (silicon_core::core_prefs::DECODER_C_RSID, "crsid.unknown_duration_seconds"),
            (silicon_core::core_prefs::DECODER_UADE, "uade.unknown_duration_seconds"),
        ];
        serde_json::Value::Array(
            targets
                .iter()
                .map(|(core, option)| serde_json::json!({"core": core, "option": option}))
                .collect(),
        )
        .to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_corePrefsVgmChipKeys<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let keys = [
            "SN76496", "YM2151", "YM2413", "YM2612", "YM2203", "YM2608", "YM2610", "YM3812",
            "YMF262", "AY8910", "NES_APU", "qsound", "saa1099", "c6280",
        ];
        serde_json::Value::Array(
            keys.iter()
                .map(|key| {
                    serde_json::json!({
                        "key": key,
                        "default": silicon_core::core_prefs::vgm_chip_default(key),
                    })
                })
                .collect(),
        )
        .to_string()
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_corePrefsValueSpec<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    key: JString<'local>,
) -> jstring {
    let key = jstring_arg(&mut env, &key).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        match silicon_core::core_prefs::core_pref_value_spec(&key) {
            Some((tag, default)) => serde_json::json!({"t": tag, "default": default}).to_string(),
            None => "null".to_string(),
        }
    }))
    .unwrap_or_else(|_| "null".to_string());
    new_jstring(&mut env, &result)
}

fn parse_json_string_array(raw: &str) -> Vec<String> {
    serde_json::from_str::<Vec<String>>(raw).unwrap_or_default()
}

fn metadata_from_obj(value: serde_json::Value) -> silicon_core::export::AudioExportMetadata {
    let mut metadata = silicon_core::export::AudioExportMetadata::default();
    let Some(obj) = value.as_object() else {
        return metadata;
    };
    let field = |key: &str| {
        obj.get(key)
            .and_then(|v| v.as_str())
            .map(|s| s.to_string())
    };
    metadata.title = field("title");
    metadata.artist = field("artist");
    metadata.album = field("album");
    metadata.composer = field("composer");
    metadata.genre = field("genre");
    metadata.date = field("date");
    metadata.copyright = field("copyright");
    metadata.comment = field("comment");
    metadata
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportFfmpegMetadataArguments<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    metadata_json: JString<'local>,
) -> jstring {
    let text = jstring_arg(&mut env, &metadata_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let metadata = metadata_from_obj(serde_json::from_str(&text).unwrap_or(serde_json::Value::Null));
        serde_json::to_string(&silicon_core::export::ffmpeg_metadata_arguments(&metadata))
            .unwrap_or_else(|_| "[]".to_string())
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportParseFfmpegArgumentList<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &raw).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| match silicon_core::export::parse_ffmpeg_argument_list(&raw) {
        Ok(arguments) => serde_json::json!({"ok": true, "arguments": arguments}).to_string(),
        Err(error) => serde_json::json!({"ok": false, "error": error}).to_string(),
    }))
    .unwrap_or_else(|_| r#"{"ok":false,"error":"parse failed"}"#.to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportEasyFfmpegOutputArguments<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    codec: JString<'local>,
    bitrate_bps: jint,
) -> jstring {
    let codec = jstring_arg(&mut env, &codec).unwrap_or_default();
    let bitrate = if bitrate_bps < 0 { None } else { Some(bitrate_bps) };
    let result = catch_unwind(AssertUnwindSafe(|| {
        serde_json::to_string(&silicon_core::export::easy_ffmpeg_output_arguments(&codec, bitrate))
            .unwrap_or_else(|_| "[]".to_string())
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportParseFfmpegEncoderNames<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    output: JString<'local>,
) -> jstring {
    let text = jstring_arg(&mut env, &output).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        serde_json::to_string(&silicon_core::export::parse_ffmpeg_encoder_names(&text))
            .unwrap_or_else(|_| "[]".to_string())
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportAvailableVideoCodecs<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    encoders_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &encoders_json).unwrap_or_else(|| "[]".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let encoders = parse_json_string_array(&raw);
        serde_json::to_string(&silicon_core::export::available_video_codecs(&encoders))
            .unwrap_or_else(|_| "[]".to_string())
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportAvailableVideoAudioCodecs<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    encoders_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &encoders_json).unwrap_or_else(|| "[]".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let encoders = parse_json_string_array(&raw);
        serde_json::to_string(&silicon_core::export::available_video_audio_codecs(&encoders))
            .unwrap_or_else(|_| "[]".to_string())
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportResolveVideoEncoder<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    codec: JString<'local>,
    encoders_json: JString<'local>,
) -> jstring {
    let codec = jstring_arg(&mut env, &codec).unwrap_or_default();
    let raw = jstring_arg(&mut env, &encoders_json).unwrap_or_else(|| "[]".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let encoders = parse_json_string_array(&raw);
        match silicon_core::export::resolve_video_encoder(&codec, &encoders) {
            Ok(encoder) => serde_json::json!({"ok": true, "encoder": encoder}).to_string(),
            Err(error) => serde_json::json!({"ok": false, "error": error}).to_string(),
        }
    }))
    .unwrap_or_else(|_| r#"{"ok":false,"error":"resolve failed"}"#.to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportResolveVideoAudioEncoder<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    codec: JString<'local>,
    encoders_json: JString<'local>,
) -> jstring {
    let codec = jstring_arg(&mut env, &codec).unwrap_or_default();
    let raw = jstring_arg(&mut env, &encoders_json).unwrap_or_else(|| "[]".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let encoders = parse_json_string_array(&raw);
        match silicon_core::export::resolve_video_audio_encoder(&codec, &encoders) {
            Ok(encoder) => serde_json::json!({"ok": true, "encoder": encoder}).to_string(),
            Err(error) => serde_json::json!({"ok": false, "error": error}).to_string(),
        }
    }))
    .unwrap_or_else(|_| r#"{"ok":false,"error":"resolve failed"}"#.to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportVideoEncoderPresetArguments<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    encoder: JString<'local>,
) -> jstring {
    let encoder = jstring_arg(&mut env, &encoder).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        serde_json::to_string(&silicon_core::export::video_encoder_preset_arguments(&encoder))
            .unwrap_or_else(|_| "[]".to_string())
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportBuildFfmpegVideoArguments<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    params_json: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &params_json).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let Ok(value) = serde_json::from_str::<serde_json::Value>(&raw) else {
            return "[]".to_string();
        };
        let Some(obj) = value.as_object() else {
            return "[]".to_string();
        };
        let string_of = |key: &str| obj.get(key).and_then(|v| v.as_str()).unwrap_or_default();
        let int_of = |key: &str| obj.get(key).and_then(|v| v.as_i64()).unwrap_or(0) as i32;
        let metadata = obj.get("metadata").cloned().map(metadata_from_obj);
        let params = silicon_core::export::BuildVideoArguments {
            executable: string_of("executable"),
            audio_file: string_of("audioFile"),
            output: string_of("output"),
            width: int_of("width"),
            height: int_of("height"),
            fps: int_of("fps"),
            audio_sample_rate_hz: int_of("audioSampleRateHz"),
            video_bitrate: string_of("videoBitrate"),
            video_encoder: string_of("videoEncoder"),
            audio_encoder: string_of("audioEncoder"),
            audio_codec: string_of("audioCodec"),
            audio_bitrate_bps: obj
                .get("audioBitrateBps")
                .and_then(|v| v.as_i64())
                .map(|v| v as i32),
            metadata: metadata.as_ref(),
            container: string_of("container"),
        };
        serde_json::to_string(&silicon_core::export::build_ffmpeg_video_arguments(&params))
            .unwrap_or_else(|_| "[]".to_string())
    }))
    .unwrap_or_else(|_| "[]".to_string());
    new_jstring(&mut env, &result)
}

fn curve_from_storage(value: &str) -> silicon_core::export::EndFadeCurve {
    silicon_core::export::EndFadeCurve::from_storage(value)
        .unwrap_or(silicon_core::export::EndFadeCurve::Linear)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportEndFadeGain<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    progress: jdouble,
    curve: JString<'local>,
) -> jfloat {
    let curve = jstring_arg(&mut env, &curve).unwrap_or_default();
    catch_unwind(AssertUnwindSafe(|| {
        silicon_core::export::end_fade_gain(progress, curve_from_storage(&curve))
    }))
    .unwrap_or(1.0)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportVideoExportFadeGain<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    frame_index: jlong,
    total_frames: jlong,
    fade_frames: jlong,
    curve: JString<'local>,
) -> jfloat {
    let curve = jstring_arg(&mut env, &curve).unwrap_or_default();
    catch_unwind(AssertUnwindSafe(|| {
        silicon_core::export::video_export_fade_gain(
            frame_index,
            total_frames,
            fade_frames,
            curve_from_storage(&curve),
        )
    }))
    .unwrap_or(1.0)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportAudioExportFadeFrames<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    fade_duration_ms: jint,
    sample_rate_hz: jint,
) -> jlong {
    catch_unwind(AssertUnwindSafe(|| {
        silicon_core::export::audio_export_fade_frames(fade_duration_ms, sample_rate_hz).unwrap_or(-1)
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportApplyAudioExportFade<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    samples: jni::objects::JFloatArray<'local>,
    frame_offset: jlong,
    frame_count: jint,
    total_frames: jlong,
    fade_duration_ms: jint,
    curve: JString<'local>,
    sample_rate_hz: jint,
) -> jstring {
    let curve = jstring_arg(&mut env, &curve).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let length = match env.get_array_length(&samples) {
            Ok(length) => length,
            Err(_) => return Some("Sample buffer is unreadable.".to_string()),
        };
        let mut buffer = vec![0.0f32; length.max(0) as usize];
        if env.get_float_array_region(&samples, 0, &mut buffer).is_err() {
            return Some("Sample buffer is unreadable.".to_string());
        }
        if let Err(error) = silicon_core::export::apply_audio_export_fade(
            &mut buffer,
            frame_offset,
            frame_count,
            total_frames,
            fade_duration_ms,
            curve_from_storage(&curve),
            sample_rate_hz,
        ) {
            return Some(error);
        }
        if env.set_float_array_region(&samples, 0, &buffer).is_err() {
            return Some("Sample buffer is unwritable.".to_string());
        }
        None
    }))
    .unwrap_or_else(|_| Some("Audio fade failed.".to_string()));
    match result {
        Some(error) => new_jstring(&mut env, &error),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportParseAudioExportTime<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    raw: JString<'local>,
) -> jdouble {
    let raw = jstring_arg(&mut env, &raw).unwrap_or_default();
    catch_unwind(AssertUnwindSafe(|| {
        silicon_core::export::parse_audio_export_time(&raw).unwrap_or(f64::NAN)
    }))
    .unwrap_or(f64::NAN)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportAudioExportEstimatedRemainingSeconds<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    rendered_frames: jlong,
    total_frames: jlong,
    elapsed_seconds: jdouble,
) -> jdouble {
    catch_unwind(AssertUnwindSafe(|| {
        silicon_core::export::audio_export_estimated_remaining_seconds(
            rendered_frames,
            total_frames,
            elapsed_seconds,
        )
        .unwrap_or(f64::NAN)
    }))
    .unwrap_or(f64::NAN)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportFormatAudioExportByteRate<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    bytes: jlong,
    elapsed_seconds: jdouble,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::export::format_audio_export_byte_rate(bytes, elapsed_seconds)
    }))
    .unwrap_or_else(|_| "—".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_exportModelCall<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    op: JString<'local>,
    args_json: JString<'local>,
) -> jstring {
    let op = jstring_arg(&mut env, &op).unwrap_or_default();
    let raw = jstring_arg(&mut env, &args_json).unwrap_or_else(|| "{}".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let args: serde_json::Value =
            serde_json::from_str(&raw).unwrap_or(serde_json::Value::Null);
        silicon_core::export::models::call(&op, &args).to_string()
    }))
    .unwrap_or_else(|_| "null".to_string());
    new_jstring(&mut env, &result)
}

fn base64_encode_bytes(bytes: &[u8]) -> String {
    use base64::Engine;
    base64::engine::general_purpose::STANDARD.encode(bytes)
}

fn base64_decode_text(text: &str) -> Option<Vec<u8>> {
    use base64::Engine;
    base64::engine::general_purpose::STANDARD.decode(text).ok()
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playlistCreatePackage<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    index_json: JString<'local>,
    entries_json: JString<'local>,
) -> jstring {
    let index = jstring_arg(&mut env, &index_json).unwrap_or_default();
    let entries_raw = jstring_arg(&mut env, &entries_json).unwrap_or_else(|| "[]".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let entries: serde_json::Value =
            serde_json::from_str(&entries_raw).unwrap_or(serde_json::json!([]));
        silicon_core::playlists::create_playlist_package(&index, &entries)
            .map(|bytes| base64_encode_bytes(&bytes))
    }))
    .unwrap_or(None);
    match result {
        Some(encoded) => new_jstring(&mut env, &encoded),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playlistParsePackage<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    bytes_base64: JString<'local>,
) -> jstring {
    let raw = jstring_arg(&mut env, &bytes_base64).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let Some(bytes) = base64_decode_text(&raw) else {
            return r#"{"ok":false}"#.to_string();
        };
        silicon_core::playlists::parse_playlist_package(&bytes).to_string()
    }))
    .unwrap_or_else(|_| r#"{"ok":false}"#.to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playlistSanitizeFileName<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    title: JString<'local>,
) -> jstring {
    let title = jstring_arg(&mut env, &title).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::playlists::sanitize_playlist_file_name(&title)
    }))
    .unwrap_or_else(|_| "Playlist".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playlistSuggestedExportFileName<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    title: JString<'local>,
    extension: JString<'local>,
) -> jstring {
    let title = jstring_arg(&mut env, &title).unwrap_or_default();
    let extension = jstring_arg(&mut env, &extension).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::playlists::suggested_playlist_export_file_name(&title, &extension)
    }))
    .unwrap_or_else(|_| "Playlist".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_archiveParseSourceId<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    source_id: JString<'local>,
) -> jstring {
    let source = jstring_arg(&mut env, &source_id);
    let result = catch_unwind(AssertUnwindSafe(|| {
        match silicon_core::archive::parse_archive_source_id(source.as_deref()) {
            Some((archive_path, entry_path)) => {
                serde_json::json!({"archivePath": archive_path, "entryPath": entry_path}).to_string()
            }
            None => "null".to_string(),
        }
    }))
    .unwrap_or_else(|_| "null".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_archiveBuildSourceId<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    archive_path: JString<'local>,
    entry_path: JString<'local>,
) -> jstring {
    let archive_path = jstring_arg(&mut env, &archive_path).unwrap_or_default();
    let entry_path = jstring_arg(&mut env, &entry_path).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::archive::build_archive_source_id(&archive_path, &entry_path)
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_archiveParseLogicalPath<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> jstring {
    let path = jstring_arg(&mut env, &path);
    let result = catch_unwind(AssertUnwindSafe(|| {
        match silicon_core::archive::parse_archive_logical_path(path.as_deref()) {
            Some((archive_path, directory_path)) => {
                serde_json::json!({"archivePath": archive_path, "directoryPath": directory_path})
                    .to_string()
            }
            None => "null".to_string(),
        }
    }))
    .unwrap_or_else(|_| "null".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_archiveBuildDirectoryPath<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    archive_path: JString<'local>,
    directory_path: JString<'local>,
) -> jstring {
    let archive_path = jstring_arg(&mut env, &archive_path).unwrap_or_default();
    let directory_path = jstring_arg(&mut env, &directory_path);
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::archive::build_archive_directory_path(
            &archive_path,
            directory_path.as_deref(),
        )
    }))
    .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_archiveIsSupported<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> jboolean {
    let path = jstring_arg(&mut env, &path).unwrap_or_default();
    let supported = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::archive::is_supported_archive(&path)
    }))
    .unwrap_or(false);
    if supported {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_archiveSha1Hex<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    value: JString<'local>,
) -> jstring {
    let value = jstring_arg(&mut env, &value).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| silicon_core::archive::sha1_hex(&value)))
        .unwrap_or_default();
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_archiveEnsureMounted<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cache_dir: JString<'local>,
    archive_file: JString<'local>,
) -> jstring {
    let cache_dir = jstring_arg(&mut env, &cache_dir).unwrap_or_default();
    let archive_file = jstring_arg(&mut env, &archive_file).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::archive::ensure_archive_mounted(&cache_dir, &archive_file)
    }))
    .unwrap_or(None);
    match result {
        Some(mount) => new_jstring(&mut env, &mount),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_archiveReadEntrySizes<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    archive_file: JString<'local>,
    relative_directory: JString<'local>,
) -> jstring {
    let archive_file = jstring_arg(&mut env, &archive_file).unwrap_or_default();
    let relative_directory = jstring_arg(&mut env, &relative_directory).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let sizes = silicon_core::archive::read_zip_entry_sizes_for_directory(
            &archive_file,
            &relative_directory,
        );
        let map: serde_json::Map<String, serde_json::Value> = sizes
            .into_iter()
            .map(|(key, value)| (key, serde_json::json!(value)))
            .collect();
        serde_json::Value::Object(map).to_string()
    }))
    .unwrap_or_else(|_| "{}".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_archiveClearMountCache<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cache_dir: JString<'local>,
) -> jstring {
    let cache_dir = jstring_arg(&mut env, &cache_dir).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::archive::clear_archive_mount_cache(&cache_dir).to_string()
    }))
    .unwrap_or_else(|_| r#"{"deletedMounts":0,"freedBytes":0}"#.to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_archiveEnforceMountCacheLimits<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cache_dir: JString<'local>,
    max_mounts: jint,
    max_bytes: jlong,
    max_age_days: jint,
) -> jstring {
    let cache_dir = jstring_arg(&mut env, &cache_dir).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::archive::enforce_archive_mount_cache_limits(
            &cache_dir,
            max_mounts,
            max_bytes,
            max_age_days,
        )
        .to_string()
    }))
    .unwrap_or_else(|_| r#"{"deletedMounts":0,"freedBytes":0}"#.to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_archiveExtractEntry<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    archive_file: JString<'local>,
    mount_dir: JString<'local>,
    entry_path: JString<'local>,
    output_file: JString<'local>,
    max_entry_bytes: jlong,
) -> jstring {
    let archive_file = jstring_arg(&mut env, &archive_file).unwrap_or_default();
    let mount_dir = jstring_arg(&mut env, &mount_dir).unwrap_or_default();
    let entry_path = jstring_arg(&mut env, &entry_path).unwrap_or_default();
    let output_file = jstring_arg(&mut env, &output_file).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::archive::extract_archive_entry(
            &archive_file,
            &mount_dir,
            &entry_path,
            &output_file,
            max_entry_bytes,
        )
        .err()
    }))
    .unwrap_or_else(|_| Some("Archive extraction failed.".to_string()));
    match result {
        Some(error) => new_jstring(&mut env, &error),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_cachePolicyCall<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    op: JString<'local>,
    args_json: JString<'local>,
) -> jstring {
    let op = jstring_arg(&mut env, &op).unwrap_or_default();
    let raw = jstring_arg(&mut env, &args_json).unwrap_or_else(|| "{}".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let args: serde_json::Value =
            serde_json::from_str(&raw).unwrap_or(serde_json::Value::Null);
        silicon_core::cache::call(&op, &args).to_string()
    }))
    .unwrap_or_else(|_| "null".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_httpBrowserCall<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    op: JString<'local>,
    args_json: JString<'local>,
) -> jstring {
    let op = jstring_arg(&mut env, &op).unwrap_or_default();
    let raw = jstring_arg(&mut env, &args_json).unwrap_or_else(|| "{}".to_string());
    let result = catch_unwind(AssertUnwindSafe(|| {
        let args: serde_json::Value =
            serde_json::from_str(&raw).unwrap_or(serde_json::Value::Null);
        silicon_core::http_browser::call(&op, &args).to_string()
    }))
    .unwrap_or_else(|_| "null".to_string());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbCall<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    op: JString<'local>,
    args: JString<'local>,
) -> jstring {
    let op = jstring_arg(&mut env, &op).unwrap_or_default();
    let args = jstring_arg(&mut env, &args).unwrap_or_default();
    let result = catch_unwind(AssertUnwindSafe(|| {
        let args: serde_json::Value = serde_json::from_str(&args).ok()?;
        let spec = smb_spec_from_json(&args)?;
        let result = match op.as_str() {
            "list" => silicon_core::smb::list(&spec, Some(args["path"].as_str().unwrap_or_default()))
                .map(|entries| serde_json::json!(entries)),
            "shares" => silicon_core::smb::list(&spec, None).map(|entries| serde_json::json!(entries)),
            "open" => silicon_core::smb::open(&spec).map(|(handle, size)| serde_json::json!({"handle": handle, "size": size})),
            _ => return None,
        };
        Some(match result {
            Ok(value) => serde_json::json!({"value": value}),
            Err(error) => serde_json::json!({"error": silicon_core::smb::error_message(&error), "kind": error.kind}),
        }.to_string())
    })).ok().flatten().unwrap_or_else(|| "{}".into());
    new_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbRead<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    offset: jlong,
    buffer: jni::objects::JByteArray<'local>,
    buffer_offset: jint,
    length: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let capacity = env.get_array_length(&buffer).unwrap_or(0);
        if offset < 0
            || buffer_offset < 0
            || length < 0
            || buffer_offset > capacity
            || length > capacity - buffer_offset
        {
            return -1;
        }
        match silicon_core::smb::read(handle, offset as u64, length as usize) {
            Ok(bytes) => {
                let signed: Vec<i8> = bytes.into_iter().map(|byte| byte as i8).collect();
                if env
                    .set_byte_array_region(&buffer, buffer_offset, &signed)
                    .is_err()
                {
                    -1
                } else {
                    signed.len() as jint
                }
            }
            Err(error) => {
                let _ = env.throw_new("java/io/IOException", error.to_string());
                -1
            }
        }
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbClose<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| silicon_core::smb::close(handle)));
}

#[no_mangle]
pub unsafe extern "C" fn silicon_core_smb_open(user_data: *mut std::ffi::c_void, request_uri: *const std::ffi::c_char, out_handle: *mut i64) -> i32 {
    unsafe { silicon_core::engine::io::smb_open(user_data, request_uri, out_handle) }
}

#[no_mangle]
pub unsafe extern "C" fn silicon_core_smb_read(user_data: *mut std::ffi::c_void, handle: i64, offset: i64, buffer: *mut u8, length: i32) -> i32 {
    unsafe { silicon_core::engine::io::smb_read(user_data, handle, offset, buffer, length) }
}

#[no_mangle]
pub extern "C" fn silicon_core_smb_size(user_data: *mut std::ffi::c_void, handle: i64) -> i64 {
    silicon_core::engine::io::smb_size(user_data, handle)
}

#[no_mangle]
pub extern "C" fn silicon_core_smb_close(user_data: *mut std::ffi::c_void, handle: i64) {
    silicon_core::engine::io::smb_close(user_data, handle);
}

#[no_mangle]
pub extern "C" fn silicon_core_smb_cancel(user_data: *mut std::ffi::c_void) {
    silicon_core::engine::io::smb_cancel(user_data);
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_ioProviderAddresses<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jni::sys::jlongArray {
    let addresses = [
        silicon_core::engine::io::resolve_archive_companion as *const () as usize as i64,
        silicon_core_smb_open as *const () as usize as i64,
        silicon_core_smb_read as *const () as usize as i64,
        silicon_core_smb_size as *const () as usize as i64,
        silicon_core_smb_close as *const () as usize as i64,
        silicon_core_smb_cancel as *const () as usize as i64,
    ];
    let Ok(array) = env.new_long_array(addresses.len() as jint) else {
        return std::ptr::null_mut();
    };
    if env.set_long_array_region(&array, 0, &addresses).is_err() {
        return std::ptr::null_mut();
    }
    array.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbConfigure<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    cache: JString<'local>,
    config: JString<'local>,
) {
    let Some(cache) = jstring_arg(&mut env, &cache) else {
        return;
    };
    let Some(config) = jstring_arg(&mut env, &config) else {
        return;
    };
    let _ = catch_unwind(AssertUnwindSafe(|| {
        silicon_core::smb::avio::configure(cache.into(), config.into())
    }));
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbUpdateCredentials<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    json: JString<'local>,
) {
    if let Some(json) = jstring_arg(&mut env, &json) {
        let _ = catch_unwind(AssertUnwindSafe(|| {
            silicon_core::smb::avio::update_credentials(&json)
        }));
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbCachedOpen<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    uri: JString<'local>,
    max_prefetch: jlong,
    rate: jlong,
    avio: jboolean,
) -> jlong {
    let Some(uri) = jstring_arg(&mut env, &uri) else {
        return -1;
    };
    catch_unwind(AssertUnwindSafe(|| {
        match silicon_core::smb::avio::open(
            &uri,
            (max_prefetch >= 0).then_some(max_prefetch),
            (rate > 0).then_some(rate),
            avio != JNI_FALSE,
        ) {
            Ok(handle) => handle,
            Err(error) => {
                let _ = env.throw_new("java/io/IOException", error.to_string());
                -1
            }
        }
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbCachedRead<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    offset: jlong,
    buffer: jni::objects::JByteArray<'local>,
    length: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        if offset < 0 || length < 0 || length > env.get_array_length(&buffer).unwrap_or(0) {
            return -1;
        }
        let mut bytes = vec![0u8; length as usize];
        match silicon_core::smb::avio::read(handle, offset as u64, &mut bytes) {
            Ok(count) => {
                let signed: Vec<i8> = bytes[..count].iter().map(|byte| *byte as i8).collect();
                if env.set_byte_array_region(&buffer, 0, &signed).is_err() {
                    -1
                } else {
                    count as jint
                }
            }
            Err(error) => {
                silicon_core::smb::avio::close(handle);
                let _ = env.throw_new("java/io/IOException", error.to_string());
                -1
            }
        }
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbCachedSize<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jlong {
    silicon_core_smb_size(std::ptr::null_mut(), handle)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbCachedSourceSize<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    uri: JString<'local>,
) -> jlong {
    let Some(uri) = jstring_arg(&mut env, &uri) else {
        return -1;
    };
    catch_unwind(AssertUnwindSafe(|| {
        silicon_core::smb::avio::source_size(&uri).unwrap_or(-1)
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbCachedPrefix<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
) -> jlong {
    catch_unwind(AssertUnwindSafe(|| {
        silicon_core::smb::avio::prefix(handle).unwrap_or(-1)
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbCachedClose<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    silicon_core_smb_close(std::ptr::null_mut(), handle)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_smbCachedCancelAll<
    'local,
>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
) {
    silicon_core_smb_cancel(std::ptr::null_mut());
}

fn http_result<T>(env: &mut JNIEnv, result: std::thread::Result<Result<T, String>>) -> Option<T> {
    match result {
        Ok(Ok(value)) => Some(value),
        Ok(Err(error)) => {
            let _ = env.throw_new("java/io/IOException", error);
            None
        }
        Err(_) => {
            let _ = env.throw_new("java/io/IOException", "HTTP transport failed");
            None
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_httpStart(
    mut env: JNIEnv, _class: JClass, request: JString,
) -> jlong {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let raw = jstring_arg(&mut env, &request).ok_or("Missing HTTP request")?;
        let request = serde_json::from_str(&raw).map_err(|error| error.to_string())?;
        silicon_core::source::http_transport::start(request)
    }));
    http_result(&mut env, result).unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_httpResponse(
    mut env: JNIEnv, _class: JClass, handle: jlong,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let response = silicon_core::source::http_transport::response(handle)?;
        serde_json::to_string(&response).map_err(|error| error.to_string())
    }));
    match http_result(&mut env, result) {
        Some(json) => new_jstring(&mut env, &json),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_httpRead(
    mut env: JNIEnv, _class: JClass, handle: jlong,
    buffer: jni::objects::JByteArray, offset: jint, length: jint,
) -> jint {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let size = env.get_array_length(&buffer).map_err(|error| error.to_string())?;
        if offset < 0 || length < 0 || offset > size || length > size - offset {
            return Err("Invalid HTTP read buffer".into());
        }
        if length == 0 { return Ok(0); }
        let mut bytes = vec![0; (length as usize).min(64 * 1024)];
        let count = silicon_core::source::http_transport::read(handle, &mut bytes)?;
        let signed: Vec<i8> = bytes[..count].iter().map(|byte| *byte as i8).collect();
        env.set_byte_array_region(&buffer, offset, &signed).map_err(|error| error.to_string())?;
        Ok(if count == 0 { -1 } else { count as jint })
    }));
    http_result(&mut env, result).unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_httpClose(
    _env: JNIEnv, _class: JClass, handle: jlong,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| silicon_core::source::http_transport::close(handle)));
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSessionCreate(
    _env: JNIEnv, _class: JClass,
) -> jlong {
    catch_unwind(silicon_core::playback::session::create).unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSessionClose(
    _env: JNIEnv, _class: JClass, handle: jlong,
) {
    let _ = catch_unwind(|| silicon_core::playback::session::close(handle));
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSessionChange(
    mut env: JNIEnv, _class: JClass, handle: jlong, change: JString,
) -> jboolean {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let raw = jstring_arg(&mut env, &change)?;
        let change = serde_json::from_str(&raw).ok()?;
        silicon_core::playback::session::with_session(handle, |session| session.change(change))
    })).ok().flatten();
    if result.is_some() { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSessionActivate(
    mut env: JNIEnv, _class: JClass, handle: jlong, playlist: JString, entry: JString, shuffle: jboolean, reorder: jboolean,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let playlist = serde_json::from_str(&jstring_arg(&mut env, &playlist)?).ok()?;
        let entry = if entry.is_null() { None } else { jstring_arg(&mut env, &entry) };
        silicon_core::playback::session::with_session(handle, |session| {
            session.activate(playlist, entry, shuffle != 0, reorder != 0).ok()
        }).flatten()
    })).ok().flatten();
    match result {
        Some(value) => new_jstring(&mut env, &value.to_string()),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSessionAdjacent(
    mut env: JNIEnv, _class: JClass, handle: jlong, entry: JString, offset: jint, wrap: jboolean,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let entry = if entry.is_null() { None } else { jstring_arg(&mut env, &entry) };
        silicon_core::playback::session::with_session(handle, |session| {
            session.adjacent(entry.as_deref(), offset, wrap != 0)
        })
    })).ok().flatten().unwrap_or(serde_json::Value::Null);
    new_jstring(&mut env, &result.to_string())
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSessionSnapshot(
    mut env: JNIEnv, _class: JClass, handle: jlong,
) -> jstring {
    let result = catch_unwind(|| silicon_core::playback::session::with_session(handle, |session| {
        serde_json::to_string(session).ok()
    })).ok().flatten().flatten();
    match result {
        Some(value) => new_jstring(&mut env, &value),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackRemoteQueueUpdate(
    mut env: JNIEnv, _class: JClass, current: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let current = jstring_arg(&mut env, &current)?;
        let current = serde_json::from_str(&current).ok()?;
        Some(silicon_core::playback::session::remote_queue_update(current))
    })).ok().flatten();
    match result {
        Some(value) => new_jstring(&mut env, &value.to_string()),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackRemoteQueueResolve(
    mut env: JNIEnv, _class: JClass, source: JString,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let source = if source.is_null() { None } else { jstring_arg(&mut env, &source) };
        silicon_core::playback::session::remote_queue_resolve(source.as_deref())
    })).unwrap_or_else(|_| serde_json::json!([]));
    new_jstring(&mut env, &result.to_string())
}


#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSessionNavigationEntry(
    mut env: JNIEnv, _class: JClass, handle: jlong, source: JString, subtune: jint,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let source = if source.is_null() { None } else { jstring_arg(&mut env, &source) };
        silicon_core::playback::session::with_session(handle, |session| session.navigation_entry(source.as_deref(), subtune)).flatten()
    })).ok().flatten();
    match result {
        Some(value) => new_jstring(&mut env, &value),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSessionGeneration(
    _env: JNIEnv, _class: JClass, handle: jlong, transport: jboolean, advance: jboolean,
) -> jlong {
    catch_unwind(|| silicon_core::playback::session::with_session(handle, |session| {
        session.generation(transport != 0, advance != 0)
    })).ok().flatten().unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_flopster101_siliconplayer_SiliconCoreBridge_playbackSessionRetainStopped(
    mut env: JNIEnv, _class: JClass, handle: jlong, keep: jboolean, engine: jboolean,
) -> jstring {
    let result = catch_unwind(|| silicon_core::playback::session::with_session(handle, |session| {
        session.retain_stopped_selection(keep != 0, engine != 0)
    })).ok().flatten();
    match result {
        Some(value) => new_jstring(&mut env, &value.to_string()),
        None => std::ptr::null_mut(),
    }
}
