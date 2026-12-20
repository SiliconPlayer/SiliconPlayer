use serde::{Deserialize, Serialize};

#[derive(Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TrackSnapshot {
    pub decoder_name: Option<String>,
    pub title: String,
    pub artist: String,
    pub album: String,
    pub sample_rate_hz: i32,
    pub has_native_sample_rate: bool,
    pub channel_count: i32,
    pub bit_depth_label: String,
    pub repeat_mode_capabilities_flags: i32,
    pub playback_capabilities_flags: i32,
    pub duration_bits: i64,
    pub subtune_count: i32,
    pub current_subtune_index: i32,
}

pub fn subtune_index(index: i32, count: i32) -> i32 {
    index.clamp(0, count.saturating_sub(1).max(0))
}

pub fn now_playing_text(
    title: String,
    album: String,
    count: i32,
    subtune: &str,
) -> (String, String) {
    let subtune = subtune.trim();
    if count > 1 && !subtune.is_empty() && subtune != title.trim() {
        let album = if title.trim().is_empty() {
            album
        } else {
            title.trim().to_owned()
        };
        (subtune.to_owned(), album)
    } else {
        (title, album)
    }
}

impl TrackSnapshot {
    pub fn resolve(mut self, subtune_title: &str) -> Self {
        self.current_subtune_index = subtune_index(self.current_subtune_index, self.subtune_count);
        (self.title, self.album) =
            now_playing_text(self.title, self.album, self.subtune_count, subtune_title);
        self
    }
}
