use super::{LibraryAlbumRow, LibraryArtistRow, LibrarySourceEntity, LibraryTrackEntity};
use serde_json::{json, Value};

pub fn track_to_json(track: &LibraryTrackEntity) -> Value {
    json!({
        "path": track.path,
        "sourceId": track.source_id,
        "dedupKey": track.dedup_key,
        "title": track.title,
        "artist": track.artist,
        "albumArtist": track.album_artist,
        "album": track.album,
        "trackNo": track.track_no,
        "discNo": track.disc_no,
        "durationMs": track.duration_ms,
        "year": track.year,
        "format": track.format,
        "sizeBytes": track.size_bytes,
        "mtimeMs": track.mtime_ms,
        "addedAtMs": track.added_at_ms,
    })
}

pub fn tracks_to_json(tracks: &[LibraryTrackEntity]) -> String {
    Value::Array(tracks.iter().map(track_to_json).collect()).to_string()
}

pub fn album_rows_to_json(rows: &[LibraryAlbumRow]) -> String {
    Value::Array(
        rows.iter()
            .map(|row| {
                json!({
                    "name": row.name,
                    "artist": row.artist,
                    "distinctArtists": row.distinct_artists,
                    "trackCount": row.track_count,
                    "durationMs": row.duration_ms,
                    "year": row.year,
                    "artworkPath": row.artwork_path.clone().unwrap_or_default(),
                })
            })
            .collect(),
    )
    .to_string()
}

pub fn artist_rows_to_json(rows: &[LibraryArtistRow]) -> String {
    Value::Array(
        rows.iter()
            .map(|row| {
                json!({
                    "name": row.name,
                    "trackCount": row.track_count,
                    "albumCount": row.album_count,
                    "artworkPath": row.artwork_path.clone().unwrap_or_default(),
                })
            })
            .collect(),
    )
    .to_string()
}

pub fn source_to_json(source: &LibrarySourceEntity) -> Value {
    json!({
        "id": source.id,
        "enabled": source.enabled,
        "lastSyncMs": source.last_sync_ms,
    })
}

pub fn sources_to_json(sources: &[LibrarySourceEntity]) -> String {
    Value::Array(sources.iter().map(source_to_json).collect()).to_string()
}
