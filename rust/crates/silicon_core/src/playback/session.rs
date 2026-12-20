use super::queue::{resolve_adjacent_index, shuffled_indices};
use crate::recents::same_path;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::HashMap;
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Mutex, OnceLock};

#[derive(Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaybackSession {
    playlist: Option<Value>,
    entry_id: Option<String>,
    shuffle: bool,
    pending_entry_id: Option<String>,
    pending_subtune: Option<PendingSubtune>,
    stopped_playlist: Option<StoppedPlaylist>,
    source_id: Option<String>,
    request_url: Option<String>,
    local_file: Option<String>,
    stopped_file: Option<String>,
    stopped_source_id: Option<String>,
    engine_source: Option<String>,
    stopped_engine_source: Option<String>,
    stopped_subtune: Option<i32>,
    playing: bool,
    starting: bool,
    repeat_mode: Option<String>,
    subtune_index: i32,
    subtune_count: i32,
    load_generation: i64,
    transport_generation: i64,
}

#[derive(Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PendingSubtune {
    source_id: String,
    subtune_index: i32,
}

#[derive(Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct StoppedPlaylist {
    playlist: Value,
    entry_id: String,
}

#[derive(Deserialize)]
#[serde(tag = "field", content = "value", rename_all = "camelCase")]
pub enum Change {
    Playlist(Option<Value>),
    EntryId(Option<String>),
    Shuffle(bool),
    PendingEntryId(Option<String>),
    PendingSubtune(Option<PendingSubtune>),
    StoppedPlaylist(Option<StoppedPlaylist>),
    SourceId(Option<String>),
    RequestUrl(Option<String>),
    LocalFile(Option<String>),
    StoppedFile(Option<String>),
    StoppedSourceId(Option<String>),
    EngineSource(Option<String>),
    StoppedEngineSource(Option<String>),
    StoppedSubtune(Option<i32>),
    Playing(bool),
    Starting(bool),
    RepeatMode(Option<String>),
    SubtuneIndex(i32),
    SubtuneCount(i32),
}

impl PlaybackSession {
    pub fn change(&mut self, change: Change) {
        match change {
            Change::Playlist(value) => self.playlist = value,
            Change::EntryId(value) => self.entry_id = value,
            Change::Shuffle(value) => self.shuffle = value,
            Change::PendingEntryId(value) => self.pending_entry_id = value,
            Change::PendingSubtune(value) => self.pending_subtune = value,
            Change::StoppedPlaylist(value) => self.stopped_playlist = value,
            Change::SourceId(value) => self.source_id = value,
            Change::RequestUrl(value) => self.request_url = value,
            Change::LocalFile(value) => self.local_file = value,
            Change::StoppedFile(value) => self.stopped_file = value,
            Change::StoppedSourceId(value) => self.stopped_source_id = value,
            Change::EngineSource(value) => self.engine_source = value,
            Change::StoppedEngineSource(value) => self.stopped_engine_source = value,
            Change::StoppedSubtune(value) => self.stopped_subtune = value,
            Change::Playing(value) => self.playing = value,
            Change::Starting(value) => self.starting = value,
            Change::RepeatMode(value) => self.repeat_mode = value,
            Change::SubtuneIndex(value) => self.subtune_index = value,
            Change::SubtuneCount(value) => self.subtune_count = value,
        }
    }

    pub fn activate(
        &mut self,
        mut playlist: Value,
        entry_id: Option<String>,
        shuffle: bool,
        reorder: bool,
    ) -> Result<Value, String> {
        let entries = playlist
            .get_mut("entries")
            .and_then(Value::as_array_mut)
            .ok_or("Invalid playback queue")?;
        let mut order = if reorder {
            shuffled_indices(entries.len() as i32).map_err(|error| error.to_string())?
        } else {
            (0..entries.len() as i32).collect()
        };
        if reorder {
            if let Some(id) = entry_id.as_deref() {
                if let Some(position) = order.iter().position(|index| {
                    entries[*index as usize].get("id").and_then(Value::as_str) == Some(id)
                }) {
                    let selected = order.remove(position);
                    order.insert(0, selected);
                }
            }
            let ordered = order
                .iter()
                .map(|index| entries[*index as usize].clone())
                .collect();
            *entries = ordered;
        }
        let selected = entry_id.or_else(|| entries.first()?.get("id")?.as_str().map(str::to_owned));
        self.playlist = Some(playlist);
        self.entry_id = selected;
        self.shuffle = shuffle;
        Ok(json!({"order": order, "entryId": self.entry_id}))
    }

    pub fn navigation_entry(&self, source: Option<&str>, subtune: i32) -> Option<String> {
        let Some(entries) = self
            .playlist
            .as_ref()
            .and_then(|playlist| playlist.get("entries"))
            .and_then(Value::as_array)
        else {
            return self.entry_id.clone();
        };
        let matches = |entry: &Value, source: Option<&str>, index: i32, strict: bool| {
            let entry_source = entry.get("source").and_then(Value::as_str);
            let entry_subtune = entry.get("subtune_index").and_then(Value::as_i64);
            let same = entry_source.is_some()
                && (entry_source == source || same_path(entry_source, source));
            same && if strict {
                entry_subtune == Some(index as i64)
            } else {
                entry_subtune.is_none() || entry_subtune == Some(index as i64)
            }
        };
        self.pending_subtune
            .as_ref()
            .and_then(|pending| {
                entries.iter().find(|entry| {
                    matches(entry, Some(&pending.source_id), pending.subtune_index, true)
                })
            })
            .or_else(|| {
                entries
                    .iter()
                    .find(|entry| matches(entry, source, subtune, false))
            })
            .and_then(|entry| entry.get("id")?.as_str().map(str::to_owned))
            .or_else(|| self.entry_id.clone())
    }

    pub fn retain_stopped_selection(&mut self, keep: bool, engine: bool) -> Value {
        if keep {
            if engine {
                if self.engine_source.is_some() {
                    self.stopped_engine_source = self.engine_source.clone();
                    self.stopped_subtune = (self.subtune_count > 1).then_some(self.subtune_index);
                }
            } else if self.local_file.is_some() || self.source_id.is_some() {
                self.stopped_file = self.local_file.clone();
                self.stopped_source_id = self
                    .request_url
                    .clone()
                    .or_else(|| self.source_id.clone())
                    .or_else(|| self.local_file.clone());
            }
        }
        json!({
            "file": self.stopped_file,
            "source": self.stopped_source_id,
            "engineSource": self.stopped_engine_source,
            "subtune": self.stopped_subtune,
        })
    }

    pub fn generation(&mut self, transport: bool, advance: bool) -> i64 {
        let generation = if transport {
            &mut self.transport_generation
        } else {
            &mut self.load_generation
        };
        if advance {
            *generation = generation.wrapping_add(1);
        }
        *generation
    }

    pub fn adjacent(&self, entry_id: Option<&str>, offset: i32, wrap: bool) -> Value {
        let Some(entries) = self
            .playlist
            .as_ref()
            .and_then(|playlist| playlist.get("entries"))
            .and_then(Value::as_array)
        else {
            return Value::Null;
        };
        let Some(id) = entry_id.or(self.entry_id.as_deref()) else {
            return Value::Null;
        };
        let Some(current) = entries
            .iter()
            .position(|entry| entry.get("id").and_then(Value::as_str) == Some(id))
        else {
            return Value::Null;
        };
        let size = entries.len() as i32;
        let Some(first) = resolve_adjacent_index(current as i32, offset, size, wrap) else {
            return Value::Null;
        };
        let step = if offset < 0 { -1 } else { 1 };
        let candidates: Vec<i32> = (0..size)
            .filter_map(|probe| resolve_adjacent_index(first, probe * step, size, wrap))
            .collect();
        json!({"first": first, "wrapped": wrap && first as i64 != current as i64 + offset as i64, "candidates": candidates})
    }
}

static SESSIONS: OnceLock<Mutex<HashMap<i64, PlaybackSession>>> = OnceLock::new();
static NEXT_ID: AtomicI64 = AtomicI64::new(1);

fn sessions() -> &'static Mutex<HashMap<i64, PlaybackSession>> {
    SESSIONS.get_or_init(|| Mutex::new(HashMap::new()))
}

pub fn create() -> i64 {
    let id = NEXT_ID.fetch_add(1, Ordering::Relaxed);
    sessions()
        .lock()
        .unwrap()
        .insert(id, PlaybackSession::default());
    id
}

pub fn close(id: i64) {
    sessions().lock().unwrap().remove(&id);
}

pub fn with_session<T>(id: i64, operation: impl FnOnce(&mut PlaybackSession) -> T) -> Option<T> {
    let mut sessions = sessions().lock().unwrap();
    sessions.get_mut(&id).map(operation)
}

#[derive(Default, Serialize)]
#[serde(rename_all = "camelCase")]
struct RemoteQueue {
    current: Vec<String>,
    last_non_empty: Vec<String>,
}

impl RemoteQueue {
    fn update(&mut self, current: Vec<String>) {
        if !current.is_empty() {
            self.last_non_empty = current.clone();
        }
        self.current = current;
    }

    fn resolve(&self, source: Option<&str>) -> &[String] {
        let Some(source) = source.filter(|source| !source.trim().is_empty()) else {
            return &[];
        };
        for queue in [&self.current, &self.last_non_empty] {
            if queue
                .iter()
                .any(|candidate| candidate == source || same_path(Some(candidate), Some(source)))
            {
                return queue;
            }
        }
        &[]
    }
}

static REMOTE_QUEUE: OnceLock<Mutex<RemoteQueue>> = OnceLock::new();

pub fn remote_queue_update(current: Vec<String>) -> Value {
    let mut queue = REMOTE_QUEUE.get_or_init(Mutex::default).lock().unwrap();
    queue.update(current);
    json!(*queue)
}

pub fn remote_queue_resolve(source: Option<&str>) -> Value {
    let queue = REMOTE_QUEUE.get_or_init(Mutex::default).lock().unwrap();
    json!(queue.resolve(source))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn activation_and_navigation_preserve_queue_order_and_selection() {
        let mut session = PlaybackSession::default();
        let playlist = json!({"id":"queue","entries":[{"id":"one"},{"id":"two"},{"id":"three"}]});
        let activated = session
            .activate(playlist.clone(), Some("three".into()), false, false)
            .unwrap();
        assert_eq!(activated["entryId"], "three");
        assert!(session.adjacent(None, 1, false).is_null());
        assert_eq!(
            session.adjacent(None, 1, true),
            json!({"first":0,"wrapped":true,"candidates":[0,1,2]})
        );
        let activated = session.activate(playlist, None, true, true).unwrap();
        let order = activated["order"].as_array().unwrap();
        assert_eq!(order.len(), 3);
        assert_eq!(
            session.entry_id.as_deref(),
            session.playlist.as_ref().unwrap()["entries"][0]["id"].as_str()
        );
    }

    #[test]
    fn shuffle_resume_keeps_selected_entry_first_and_navigation_matches_subtunes() {
        let mut session = PlaybackSession::default();
        let queue = json!({"entries":[
            {"id":"one","source":"/music/song.mod","subtune_index":0},
            {"id":"two","source":"/music/song.mod","subtune_index":1},
            {"id":"three","source":"/music/other.mod"}
        ]});
        let activated = session
            .activate(queue, Some("two".into()), true, true)
            .unwrap();
        assert_eq!(activated["order"][0], 1);
        assert_eq!(
            session
                .navigation_entry(Some("/music/song.mod"), 0)
                .as_deref(),
            Some("one")
        );
        session.change(Change::PendingSubtune(Some(PendingSubtune {
            source_id: "/music/song.mod".into(),
            subtune_index: 1,
        })));
        assert_eq!(
            session
                .navigation_entry(Some("/music/song.mod"), 0)
                .as_deref(),
            Some("two")
        );
    }

    #[test]
    fn retains_stopped_selection_for_resume() {
        let mut session = PlaybackSession::default();
        session.change(Change::LocalFile(Some("/cache/audio".into())));
        session.change(Change::SourceId(Some("https://example.org/audio".into())));
        session.change(Change::RequestUrl(Some(
            "https://example.org/audio?token=1".into(),
        )));
        assert_eq!(
            session.retain_stopped_selection(true, false)["source"],
            "https://example.org/audio?token=1"
        );
        session.change(Change::EngineSource(Some("/cache/audio".into())));
        session.change(Change::SubtuneIndex(2));
        session.change(Change::SubtuneCount(4));
        let stopped = session.retain_stopped_selection(true, true);
        assert_eq!(stopped["engineSource"], "/cache/audio");
        assert_eq!(stopped["subtune"], 2);
    }

    #[test]
    fn remote_queue_retains_last_nonempty_context() {
        let mut queue = RemoteQueue::default();
        queue.update(vec![
            "https://example.org/a".into(),
            "https://example.org/b".into(),
        ]);
        queue.update(vec![]);
        assert_eq!(queue.resolve(Some("https://example.org/a")).len(), 2);
        assert!(queue.resolve(Some("https://example.org/c")).is_empty());
    }
}
