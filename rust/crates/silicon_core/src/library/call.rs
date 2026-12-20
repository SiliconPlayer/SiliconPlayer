use super::{LibraryDatabase, LibrarySourceEntity, LibraryTrackEntity};
use serde_json::{json, Value};
use std::io;

fn invalid_args() -> io::Error {
    io::Error::new(io::ErrorKind::InvalidInput, "Invalid library arguments")
}

pub fn call(db: &mut LibraryDatabase, op: &str, args: Value) -> io::Result<Value> {
    let text = |key: &str| {
        args.get(key)
            .and_then(Value::as_str)
            .ok_or_else(invalid_args)
    };
    let number = |key: &str| {
        args.get(key)
            .and_then(Value::as_i64)
            .ok_or_else(invalid_args)
    };
    let flag = |key: &str| {
        args.get(key)
            .and_then(Value::as_bool)
            .ok_or_else(invalid_args)
    };
    let tracks = || {
        serde_json::from_value::<Vec<LibraryTrackEntity>>(args["tracks"].clone())
            .map_err(io::Error::other)
    };
    let dedupe = args.get("dedupe").and_then(Value::as_bool).unwrap_or(false);
    Ok(match op {
        "tracksForSource" => json!(db.tracks_for_source(text("sourceId")?)?),
        "trackCount" => json!(db.track_count()?),
        "enabledTrackCount" => json!(db.enabled_track_count(dedupe)?),
        "trackCountForSource" => json!(db.track_count_for_source(text("sourceId")?)?),
        "trackSourcePairs" => json!(db.track_source_pairs()?),
        "albumTracks" => json!(db.album_tracks(text("album")?, dedupe)?),
        "artistAlbumRows" => json!(db.artist_album_rows(text("artist")?, dedupe)?),
        "upsertTracks" => {
            db.upsert_tracks(&tracks()?)?;
            json!(true)
        }
        "deleteTracksByPath" => {
            let paths = serde_json::from_value::<Vec<String>>(args["paths"].clone())
                .map_err(io::Error::other)?;
            db.delete_tracks_by_path(&paths)?;
            json!(true)
        }
        "albumRows" => json!(db.album_rows(dedupe)?),
        "searchAlbumRows" => json!(db.search_album_rows(text("pattern")?, dedupe)?),
        "searchArtistRows" => json!(db.search_artist_rows(text("pattern")?, dedupe)?),
        "searchTracks" => json!(db.search_tracks(text("pattern")?, dedupe)?),
        "allTracks" => json!(db.all_tracks(dedupe)?),
        "artistTracks" => json!(db.artist_tracks(text("artist")?, dedupe)?),
        "artistRows" => json!(db.artist_rows(dedupe)?),
        "source" => json!(db.source(text("id")?)?),
        "allSources" => json!(db.all_sources()?),
        "upsertSource" => {
            let source: LibrarySourceEntity =
                serde_json::from_value(args).map_err(io::Error::other)?;
            db.upsert_source(&source)?;
            json!(true)
        }
        "setSourceEnabled" => {
            db.set_source_enabled(text("id")?, flag("enabled")?)?;
            json!(true)
        }
        "setSourceSynced" => {
            db.set_source_synced(text("id")?, number("syncedAtMs")?)?;
            json!(true)
        }
        "replaceSourceTracks" => {
            db.replace_source_tracks(text("sourceId")?, &tracks()?)?;
            json!(true)
        }
        "desktopImported" => json!(db.desktop_imported()?),
        "importDesktop" => {
            db.import_desktop(&tracks()?, flag("enabled")?, number("lastSyncMs")?)?;
            json!(true)
        }
        _ => return Err(invalid_args()),
    })
}
