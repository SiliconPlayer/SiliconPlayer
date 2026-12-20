use rusqlite::{named_params, params, Connection, OptionalExtension};
use std::io;
use std::path::Path;

#[derive(Debug, Clone, PartialEq, serde::Deserialize, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LibraryTrackEntity {
    pub path: String,
    pub source_id: String,
    pub dedup_key: String,
    pub title: String,
    pub artist: String,
    pub album_artist: String,
    pub album: String,
    pub track_no: i32,
    pub disc_no: i32,
    pub duration_ms: i64,
    pub year: i32,
    pub format: String,
    pub size_bytes: i64,
    pub mtime_ms: i64,
    pub added_at_ms: i64,
}

#[derive(Debug, Clone, PartialEq, serde::Deserialize, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LibrarySourceEntity {
    pub id: String,
    pub enabled: bool,
    pub last_sync_ms: i64,
}

#[derive(Debug, Clone, PartialEq, serde::Deserialize, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LibraryAlbumRow {
    pub name: String,
    pub artist: String,
    pub distinct_artists: i32,
    pub track_count: i32,
    pub duration_ms: i64,
    pub year: i32,
    pub artwork_path: Option<String>,
}

#[derive(Debug, Clone, PartialEq, serde::Deserialize, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LibraryArtistRow {
    pub name: String,
    pub track_count: i32,
    pub album_count: i32,
    pub artwork_path: Option<String>,
}

#[derive(Debug, Clone, PartialEq, serde::Deserialize, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LibraryTrackSourcePair {
    pub path: String,
    pub source_id: String,
}

pub const SOURCE_MEDIASTORE: &str = "mediastore";
pub const SOURCE_SCANNER: &str = "scanner";

pub const SCHEMA_SQL: &str = r#"
CREATE TABLE IF NOT EXISTS `library_tracks` (
    `path` TEXT NOT NULL,
    `sourceId` TEXT NOT NULL,
    `dedupKey` TEXT NOT NULL,
    `title` TEXT NOT NULL,
    `artist` TEXT NOT NULL,
    `albumArtist` TEXT NOT NULL,
    `album` TEXT NOT NULL,
    `trackNo` INTEGER NOT NULL,
    `discNo` INTEGER NOT NULL,
    `durationMs` INTEGER NOT NULL,
    `year` INTEGER NOT NULL,
    `format` TEXT NOT NULL,
    `sizeBytes` INTEGER NOT NULL,
    `mtimeMs` INTEGER NOT NULL,
    `addedAtMs` INTEGER NOT NULL,
    PRIMARY KEY(`path`)
);
CREATE INDEX IF NOT EXISTS `index_library_tracks_dedupKey` ON `library_tracks` (`dedupKey`);
CREATE TABLE IF NOT EXISTS `library_sources` (
    `id` TEXT NOT NULL,
    `enabled` INTEGER NOT NULL,
    `lastSyncMs` INTEGER NOT NULL,
    PRIMARY KEY(`id`)
);
"#;

pub struct LibraryDatabase {
    conn: Connection,
}

impl LibraryDatabase {
    /// Opens `library.db` in place without destroying existing Room data.
    pub fn open(path: &Path) -> io::Result<Self> {
        if let Some(parent) = path.parent() {
            std::fs::create_dir_all(parent)?;
        }
        let conn = Connection::open(path).map_err(to_io)?;
        Self::from_connection(conn)
    }

    pub fn open_in_memory() -> io::Result<Self> {
        let conn = Connection::open_in_memory().map_err(to_io)?;
        Self::from_connection(conn)
    }

    fn from_connection(mut conn: Connection) -> io::Result<Self> {
        conn.busy_timeout(std::time::Duration::from_secs(5))
            .map_err(to_io)?;
        let version: i32 = conn
            .pragma_query_value(None, "user_version", |row| row.get(0))
            .map_err(to_io)?;
        if version < 3 {
            let tx = conn
                .transaction_with_behavior(rusqlite::TransactionBehavior::Immediate)
                .map_err(to_io)?;
            let columns = {
                let mut stmt = tx
                    .prepare("PRAGMA table_info(library_tracks)")
                    .map_err(to_io)?;
                let rows = stmt
                    .query_map([], |row| row.get::<_, String>(1))
                    .map_err(to_io)?;
                rows.collect_rows()?
            };
            if !columns.is_empty() && !columns.iter().any(|column| column == "dedupKey") {
                tx.execute(
                    "ALTER TABLE library_tracks ADD COLUMN dedupKey TEXT NOT NULL DEFAULT ''",
                    [],
                )
                .map_err(to_io)?;
                let paths = {
                    let mut stmt = tx
                        .prepare("SELECT path FROM library_tracks")
                        .map_err(to_io)?;
                    let rows = stmt
                        .query_map([], |row| row.get::<_, String>(0))
                        .map_err(to_io)?;
                    rows.collect_rows()?
                };
                let mut update = tx
                    .prepare("UPDATE library_tracks SET dedupKey = ?1 WHERE path = ?2")
                    .map_err(to_io)?;
                for path in paths {
                    update
                        .execute(params![dedup_key_for_path(&path), path])
                        .map_err(to_io)?;
                }
            }
            tx.execute_batch(SCHEMA_SQL).map_err(to_io)?;
            tx.pragma_update(None, "user_version", 3).map_err(to_io)?;
            tx.commit().map_err(to_io)?;
        }
        Ok(Self { conn })
    }

    pub fn connection(&self) -> &Connection {
        &self.conn
    }

    pub fn track_count(&self) -> io::Result<i64> {
        self.conn
            .query_row("SELECT COUNT(*) FROM library_tracks", [], |r| r.get(0))
            .map_err(to_io)
    }

    pub fn tracks_for_source(&self, source_id: &str) -> io::Result<Vec<LibraryTrackEntity>> {
        let mut stmt = self
            .conn
            .prepare("SELECT path, sourceId, dedupKey, title, artist, albumArtist, album, trackNo, discNo, durationMs, year, format, sizeBytes, mtimeMs, addedAtMs FROM library_tracks WHERE sourceId = ?1 ORDER BY path")
            .map_err(to_io)?;
        let rows = stmt
            .query_map(params![source_id], map_track_row)
            .map_err(to_io)?;
        rows.collect_rows()
    }

    pub fn track_count_for_source(&self, source_id: &str) -> io::Result<i64> {
        self.conn
            .query_row(
                "SELECT COUNT(*) FROM library_tracks WHERE sourceId = ?1",
                params![source_id],
                |r| r.get(0),
            )
            .map_err(to_io)
    }

    pub fn track_source_pairs(&self) -> io::Result<Vec<LibraryTrackSourcePair>> {
        let mut stmt = self
            .conn
            .prepare("SELECT path, sourceId FROM library_tracks ORDER BY path")
            .map_err(to_io)?;
        let rows = stmt
            .query_map([], |r| {
                Ok(LibraryTrackSourcePair {
                    path: r.get(0)?,
                    source_id: r.get(1)?,
                })
            })
            .map_err(to_io)?;
        rows.collect_rows()
    }

    pub fn upsert_track(&self, track: &LibraryTrackEntity) -> io::Result<()> {
        self.conn
            .execute(
                "INSERT OR REPLACE INTO library_tracks (path, sourceId, dedupKey, title, artist, albumArtist, album, trackNo, discNo, durationMs, year, format, sizeBytes, mtimeMs, addedAtMs) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14, ?15)",
                params![
                    track.path,
                    track.source_id,
                    track.dedup_key,
                    track.title,
                    track.artist,
                    track.album_artist,
                    track.album,
                    track.track_no,
                    track.disc_no,
                    track.duration_ms,
                    track.year,
                    track.format,
                    track.size_bytes,
                    track.mtime_ms,
                    track.added_at_ms,
                ],
            )
            .map_err(to_io)?;
        Ok(())
    }

    pub fn upsert_tracks(&mut self, tracks: &[LibraryTrackEntity]) -> io::Result<()> {
        let tx = self.conn.transaction().map_err(to_io)?;
        insert_tracks(&tx, tracks)?;
        tx.commit().map_err(to_io)
    }

    pub fn delete_tracks_by_path(&self, paths: &[String]) -> io::Result<()> {
        let tx = self.conn.unchecked_transaction().map_err(to_io)?;
        {
            let mut stmt = tx
                .prepare("DELETE FROM library_tracks WHERE path = ?1")
                .map_err(to_io)?;
            for path in paths {
                stmt.execute(params![path]).map_err(to_io)?;
            }
        }
        tx.commit().map_err(to_io)
    }

    pub fn source(&self, id: &str) -> io::Result<Option<LibrarySourceEntity>> {
        self.conn
            .query_row(
                "SELECT id, enabled, lastSyncMs FROM library_sources WHERE id = ?1",
                params![id],
                |r| {
                    Ok(LibrarySourceEntity {
                        id: r.get(0)?,
                        enabled: r.get::<_, i64>(1)? != 0,
                        last_sync_ms: r.get(2)?,
                    })
                },
            )
            .optional()
            .map_err(to_io)
    }

    pub fn all_sources(&self) -> io::Result<Vec<LibrarySourceEntity>> {
        let mut stmt = self
            .conn
            .prepare("SELECT id, enabled, lastSyncMs FROM library_sources ORDER BY id")
            .map_err(to_io)?;
        let rows = stmt
            .query_map([], |r| {
                Ok(LibrarySourceEntity {
                    id: r.get(0)?,
                    enabled: r.get::<_, i64>(1)? != 0,
                    last_sync_ms: r.get(2)?,
                })
            })
            .map_err(to_io)?;
        rows.collect_rows()
    }

    pub fn upsert_source(&self, source: &LibrarySourceEntity) -> io::Result<()> {
        self.conn
            .execute(
                "INSERT OR REPLACE INTO library_sources (id, enabled, lastSyncMs) VALUES (?1, ?2, ?3)",
                params![source.id, i64::from(source.enabled), source.last_sync_ms],
            )
            .map_err(to_io)?;
        Ok(())
    }

    pub fn set_source_enabled(&self, id: &str, enabled: bool) -> io::Result<()> {
        self.conn
            .execute(
                "UPDATE library_sources SET enabled = ?1 WHERE id = ?2",
                params![i64::from(enabled), id],
            )
            .map_err(to_io)?;
        Ok(())
    }

    pub fn set_source_synced(&self, id: &str, synced_at_ms: i64) -> io::Result<()> {
        self.conn
            .execute(
                "UPDATE library_sources SET lastSyncMs = ?1 WHERE id = ?2",
                params![synced_at_ms, id],
            )
            .map_err(to_io)?;
        Ok(())
    }

    /// Enabled-source track count with optional dedup across sources (scanner wins
    /// over mediastore, then smaller path).
    pub fn enabled_track_count(&self, dedupe: bool) -> io::Result<i64> {
        let sql = if dedupe {
            r#"SELECT COUNT(*) FROM library_tracks t
               WHERE t.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
                 AND NOT EXISTS (
                   SELECT 1 FROM library_tracks u
                   WHERE u.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
                     AND u.dedupKey = t.dedupKey
                     AND (
                       CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END <
                         CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                       OR (
                         CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END =
                           CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                         AND u.path < t.path
                       )
                     )
                 )"#
        } else {
            r#"SELECT COUNT(*) FROM library_tracks t
               WHERE t.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)"#
        };
        self.conn.query_row(sql, [], |r| r.get(0)).map_err(to_io)
    }

    pub fn all_tracks(&self, dedupe: bool) -> io::Result<Vec<LibraryTrackEntity>> {
        let dedupe_clause = if dedupe { DEDUPE_FILTER } else { "" };
        let sql = format!(
            "SELECT t.* FROM library_tracks t WHERE t.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1) {dedupe_clause} ORDER BY t.title COLLATE NOCASE ASC, t.artist COLLATE NOCASE ASC"
        );
        let mut stmt = self.conn.prepare(&sql).map_err(to_io)?;
        let rows = stmt.query_map([], map_track_row).map_err(to_io)?;
        rows.collect_rows()
    }

    pub fn album_rows(&self, dedupe: bool) -> io::Result<Vec<LibraryAlbumRow>> {
        let dedupe_clause = if dedupe { DEDUPE_FILTER } else { "" };
        let sql = format!(
            r#"SELECT COALESCE(t.album, '') AS name,
                      MIN(COALESCE(NULLIF(t.albumArtist, ''), NULLIF(t.artist, ''), '')) AS artist,
                      COUNT(DISTINCT COALESCE(NULLIF(t.albumArtist, ''), NULLIF(t.artist, ''), '')) AS distinctArtists,
                      COUNT(*) AS trackCount,
                      SUM(t.durationMs) AS durationMs,
                      MAX(t.year) AS year,
                      MIN(t.path) AS artworkPath
               FROM library_tracks t
               WHERE t.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1) {dedupe_clause}
               GROUP BY COALESCE(t.album, '')
               ORDER BY name COLLATE NOCASE ASC"#
        );
        let mut stmt = self.conn.prepare(&sql).map_err(to_io)?;
        let rows = stmt.query_map([], map_album_row).map_err(to_io)?;
        rows.collect_rows()
    }

    pub fn artist_rows(&self, dedupe: bool) -> io::Result<Vec<LibraryArtistRow>> {
        let dedupe_clause = if dedupe { DEDUPE_FILTER } else { "" };
        let sql = format!(
            r#"SELECT t.artist AS name, COUNT(*) AS trackCount,
                      COUNT(DISTINCT COALESCE(t.album, '')) AS albumCount,
                      MIN(t.path) AS artworkPath
               FROM library_tracks t
               WHERE t.artist != ''
                 AND t.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1) {dedupe_clause}
               GROUP BY t.artist
               ORDER BY name COLLATE NOCASE ASC"#
        );
        let mut stmt = self.conn.prepare(&sql).map_err(to_io)?;
        let rows = stmt.query_map([], map_artist_row).map_err(to_io)?;
        rows.collect_rows()
    }

    pub fn artist_tracks(&self, artist: &str, dedupe: bool) -> io::Result<Vec<LibraryTrackEntity>> {
        let dedupe_clause = if dedupe {
            r#"AND NOT EXISTS (
              SELECT 1 FROM library_tracks u
              WHERE u.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
                AND (u.albumArtist = ?1 OR (COALESCE(u.albumArtist, '') = '' AND u.artist = ?1))
                AND u.dedupKey = t.dedupKey
                AND (
                  CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END <
                    CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                  OR (
                    CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END =
                      CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                    AND u.path < t.path
                  )
                )
            )"#
        } else {
            ""
        };
        let sql = format!(
            r#"SELECT t.* FROM library_tracks t
               WHERE (t.albumArtist = ?1 OR (COALESCE(t.albumArtist, '') = '' AND t.artist = ?1))
                 AND t.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
                 {dedupe_clause}
               ORDER BY COALESCE(t.album, '') COLLATE NOCASE ASC,
                        t.discNo ASC, t.trackNo ASC, t.title COLLATE NOCASE ASC"#
        );
        let mut stmt = self.conn.prepare(&sql).map_err(to_io)?;
        let rows = stmt
            .query_map(params![artist], map_track_row)
            .map_err(to_io)?;
        rows.collect_rows()
    }
    pub fn album_tracks(&self, album: &str, dedupe: bool) -> io::Result<Vec<LibraryTrackEntity>> {
        let mut stmt = self
            .conn
            .prepare(
                r#"SELECT t.* FROM library_tracks t
        WHERE COALESCE(t.album, '') = :album
          AND t.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
          AND (:dedupe = 0 OR NOT EXISTS (
              SELECT 1 FROM library_tracks u
              WHERE u.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
                AND COALESCE(u.album, '') = :album
                AND u.dedupKey = t.dedupKey
                AND (
                  CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END <
                      CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                  OR (
                    CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END =
                        CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                    AND u.path < t.path
                  )
              )
          ))
        ORDER BY COALESCE(NULLIF(t.albumArtist, ''), NULLIF(t.artist, ''), '') ASC,
                 t.discNo ASC, t.trackNo ASC, t.title COLLATE NOCASE ASC"#,
            )
            .map_err(to_io)?;
        let rows = stmt
            .query_map(
                named_params! { ":album": album, ":dedupe": dedupe },
                map_track_row,
            )
            .map_err(to_io)?;
        rows.collect_rows()
    }

    pub fn artist_album_rows(
        &self,
        artist: &str,
        dedupe: bool,
    ) -> io::Result<Vec<LibraryAlbumRow>> {
        let mut stmt = self.conn.prepare(r#"SELECT COALESCE(t.album, '') AS name,
               :artist AS artist,
               COUNT(DISTINCT COALESCE(NULLIF(t.albumArtist, ''), NULLIF(t.artist, ''), '')) AS distinctArtists,
               COUNT(*) AS trackCount,
               SUM(t.durationMs) AS durationMs,
               MAX(t.year) AS year,
               MIN(t.path) AS artworkPath
        FROM library_tracks t
        WHERE (t.albumArtist = :artist OR (COALESCE(t.albumArtist, '') = '' AND t.artist = :artist))
          AND t.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
          AND (:dedupe = 0 OR NOT EXISTS (
              SELECT 1 FROM library_tracks u
              WHERE u.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
                AND (u.albumArtist = :artist OR (COALESCE(u.albumArtist, '') = '' AND u.artist = :artist))
                AND u.dedupKey = t.dedupKey
                AND (
                  CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END <
                      CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                  OR (
                    CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END =
                        CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                    AND u.path < t.path
                  )
              )
          ))
        GROUP BY COALESCE(t.album, '')
        ORDER BY name COLLATE NOCASE ASC"#).map_err(to_io)?;
        let rows = stmt
            .query_map(
                named_params! { ":artist": artist, ":dedupe": dedupe },
                map_album_row,
            )
            .map_err(to_io)?;
        rows.collect_rows()
    }

    pub fn search_album_rows(
        &self,
        pattern: &str,
        dedupe: bool,
    ) -> io::Result<Vec<LibraryAlbumRow>> {
        let mut stmt = self.conn.prepare(r#"SELECT COALESCE(t.album, '') AS name,
               MIN(COALESCE(NULLIF(t.albumArtist, ''), NULLIF(t.artist, ''), '')) AS artist,
               COUNT(DISTINCT COALESCE(NULLIF(t.albumArtist, ''), NULLIF(t.artist, ''), '')) AS distinctArtists,
               COUNT(*) AS trackCount,
               SUM(t.durationMs) AS durationMs,
               MAX(t.year) AS year,
               MIN(t.path) AS artworkPath
        FROM library_tracks t
        WHERE COALESCE(t.album, '') LIKE :pattern ESCAPE '\'
          AND t.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
          AND (:dedupe = 0 OR NOT EXISTS (
              SELECT 1 FROM library_tracks u
              WHERE u.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
                AND COALESCE(u.album, '') LIKE :pattern ESCAPE '\'
                AND u.dedupKey = t.dedupKey
                AND (
                  CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END <
                      CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                  OR (
                    CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END =
                        CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                    AND u.path < t.path
                  )
              )
          ))
        GROUP BY COALESCE(t.album, '')
        ORDER BY name COLLATE NOCASE ASC
        LIMIT 24"#).map_err(to_io)?;
        let rows = stmt
            .query_map(
                named_params! { ":pattern": pattern, ":dedupe": dedupe },
                map_album_row,
            )
            .map_err(to_io)?;
        rows.collect_rows()
    }

    pub fn search_artist_rows(
        &self,
        pattern: &str,
        dedupe: bool,
    ) -> io::Result<Vec<LibraryArtistRow>> {
        let mut stmt = self
            .conn
            .prepare(
                r#"SELECT t.artist AS name, COUNT(*) AS trackCount,
               COUNT(DISTINCT COALESCE(t.album, '')) AS albumCount,
               MIN(t.path) AS artworkPath
        FROM library_tracks t
        WHERE t.artist != ''
          AND t.artist LIKE :pattern ESCAPE '\'
          AND t.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
          AND (:dedupe = 0 OR NOT EXISTS (
              SELECT 1 FROM library_tracks u
              WHERE u.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
                AND u.artist != ''
                AND u.artist LIKE :pattern ESCAPE '\'
                AND u.dedupKey = t.dedupKey
                AND (
                  CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END <
                      CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                  OR (
                    CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END =
                        CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                    AND u.path < t.path
                  )
              )
          ))
        GROUP BY t.artist
        ORDER BY name COLLATE NOCASE ASC
        LIMIT 24"#,
            )
            .map_err(to_io)?;
        let rows = stmt
            .query_map(
                named_params! { ":pattern": pattern, ":dedupe": dedupe },
                map_artist_row,
            )
            .map_err(to_io)?;
        rows.collect_rows()
    }

    pub fn search_tracks(
        &self,
        pattern: &str,
        dedupe: bool,
    ) -> io::Result<Vec<LibraryTrackEntity>> {
        let mut stmt = self
            .conn
            .prepare(
                r#"SELECT t.* FROM library_tracks t
        WHERE t.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
          AND (:dedupe = 0 OR NOT EXISTS (
              SELECT 1 FROM library_tracks u
              WHERE u.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
                AND (
                    u.title LIKE :pattern ESCAPE '\'
                    OR u.artist LIKE :pattern ESCAPE '\'
                    OR COALESCE(u.album, '') LIKE :pattern ESCAPE '\'
                )
                AND u.dedupKey = t.dedupKey
                AND (
                  CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END <
                      CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                  OR (
                    CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END =
                        CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
                    AND u.path < t.path
                  )
              )
          ))
          AND (
              t.title LIKE :pattern ESCAPE '\'
              OR t.artist LIKE :pattern ESCAPE '\'
              OR COALESCE(t.album, '') LIKE :pattern ESCAPE '\'
          )
        ORDER BY t.title COLLATE NOCASE ASC
        LIMIT 100"#,
            )
            .map_err(to_io)?;
        let rows = stmt
            .query_map(
                named_params! { ":pattern": pattern, ":dedupe": dedupe },
                map_track_row,
            )
            .map_err(to_io)?;
        rows.collect_rows()
    }

    pub fn replace_source_tracks(
        &mut self,
        source_id: &str,
        tracks: &[LibraryTrackEntity],
    ) -> io::Result<()> {
        let tx = self.conn.transaction().map_err(to_io)?;
        tx.execute(
            "DELETE FROM library_tracks WHERE sourceId = ?1",
            params![source_id],
        )
        .map_err(to_io)?;
        insert_tracks(&tx, tracks)?;
        tx.commit().map_err(to_io)
    }

    pub fn desktop_imported(&self) -> io::Result<bool> {
        self.conn
            .execute_batch(
                "CREATE TABLE IF NOT EXISTS library_migrations (id TEXT PRIMARY KEY NOT NULL)",
            )
            .map_err(to_io)?;
        self.conn
            .query_row(
                "SELECT EXISTS(SELECT 1 FROM library_migrations WHERE id = 'desktop_json_v1')",
                [],
                |r| r.get(0),
            )
            .map_err(to_io)
    }

    pub fn import_desktop(
        &mut self,
        tracks: &[LibraryTrackEntity],
        enabled: bool,
        last_sync_ms: i64,
    ) -> io::Result<()> {
        if self.desktop_imported()? {
            return Ok(());
        }
        let tx = self
            .conn
            .transaction_with_behavior(rusqlite::TransactionBehavior::Immediate)
            .map_err(to_io)?;
        let imported: bool = tx
            .query_row(
                "SELECT EXISTS(SELECT 1 FROM library_migrations WHERE id = 'desktop_json_v1')",
                [],
                |r| r.get(0),
            )
            .map_err(to_io)?;
        if !imported {
            tx.execute("INSERT OR REPLACE INTO library_sources (id, enabled, lastSyncMs) VALUES ('scanner', ?1, ?2)", params![enabled, last_sync_ms]).map_err(to_io)?;
            insert_tracks(&tx, tracks)?;
            tx.execute(
                "INSERT INTO library_migrations (id) VALUES ('desktop_json_v1')",
                [],
            )
            .map_err(to_io)?;
        }
        tx.commit().map_err(to_io)
    }
}

fn insert_tracks(conn: &Connection, tracks: &[LibraryTrackEntity]) -> io::Result<()> {
    {
        let mut stmt = conn
                .prepare("INSERT OR REPLACE INTO library_tracks (path, sourceId, dedupKey, title, artist, albumArtist, album, trackNo, discNo, durationMs, year, format, sizeBytes, mtimeMs, addedAtMs) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14, ?15)")
                .map_err(to_io)?;
        for track in tracks {
            stmt.execute(params![
                track.path,
                track.source_id,
                track.dedup_key,
                track.title,
                track.artist,
                track.album_artist,
                track.album,
                track.track_no,
                track.disc_no,
                track.duration_ms,
                track.year,
                track.format,
                track.size_bytes,
                track.mtime_ms,
                track.added_at_ms,
            ])
            .map_err(to_io)?;
        }
    }
    Ok(())
}

const DEDUPE_FILTER: &str = r#"AND NOT EXISTS (
    SELECT 1 FROM library_tracks u
    WHERE u.sourceId IN (SELECT id FROM library_sources WHERE enabled = 1)
      AND u.dedupKey = t.dedupKey
      AND (
        CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END <
          CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
        OR (
          CASE u.sourceId WHEN 'scanner' THEN 0 ELSE 1 END =
            CASE t.sourceId WHEN 'scanner' THEN 0 ELSE 1 END
          AND u.path < t.path
        )
      )
  )"#;

pub fn dedup_key_for_path(path: &str) -> String {
    let mut segments = Vec::new();
    for segment in path.split('/') {
        match segment {
            "" | "." => {}
            ".." => {
                segments.pop();
            }
            other => segments.push(other),
        }
    }
    let mut normalized = format!(
        "{}{}",
        if path.starts_with('/') { "/" } else { "" },
        segments.join("/")
    );
    for prefix in ["/sdcard/", "/mnt/sdcard/", "/storage/emulated/legacy/"] {
        if let Some(rest) = normalized.strip_prefix(prefix) {
            normalized = format!("/storage/emulated/0/{rest}");
            break;
        }
    }
    normalized.to_lowercase()
}

fn map_track_row(row: &rusqlite::Row<'_>) -> rusqlite::Result<LibraryTrackEntity> {
    Ok(LibraryTrackEntity {
        path: row.get("path")?,
        source_id: row.get("sourceId")?,
        dedup_key: row.get("dedupKey")?,
        title: row.get("title")?,
        artist: row.get("artist")?,
        album_artist: row.get("albumArtist")?,
        album: row.get("album")?,
        track_no: row.get("trackNo")?,
        disc_no: row.get("discNo")?,
        duration_ms: row.get("durationMs")?,
        year: row.get("year")?,
        format: row.get("format")?,
        size_bytes: row.get("sizeBytes")?,
        mtime_ms: row.get("mtimeMs")?,
        added_at_ms: row.get("addedAtMs")?,
    })
}

fn map_album_row(row: &rusqlite::Row<'_>) -> rusqlite::Result<LibraryAlbumRow> {
    Ok(LibraryAlbumRow {
        name: row.get(0)?,
        artist: row.get(1)?,
        distinct_artists: row.get(2)?,
        track_count: row.get(3)?,
        duration_ms: row.get(4)?,
        year: row.get(5)?,
        artwork_path: row.get(6)?,
    })
}

fn map_artist_row(row: &rusqlite::Row<'_>) -> rusqlite::Result<LibraryArtistRow> {
    Ok(LibraryArtistRow {
        name: row.get(0)?,
        track_count: row.get(1)?,
        album_count: row.get(2)?,
        artwork_path: row.get(3)?,
    })
}

fn to_io(err: rusqlite::Error) -> io::Error {
    io::Error::new(io::ErrorKind::Other, err)
}

trait CollectRows<T>: Sized {
    fn collect_rows(self) -> io::Result<Vec<T>>;
}

impl<T, I> CollectRows<T> for I
where
    I: Iterator<Item = rusqlite::Result<T>>,
{
    fn collect_rows(self) -> io::Result<Vec<T>> {
        let mut out = Vec::new();
        for item in self {
            out.push(item.map_err(to_io)?);
        }
        Ok(out)
    }
}

#[cfg(test)]
mod live_db_tests {
    use super::*;

    #[test]
    fn migrates_legacy_v2_without_rescanning() {
        let conn = Connection::open_in_memory().unwrap();
        let legacy_schema = SCHEMA_SQL.replace("    `dedupKey` TEXT NOT NULL,\n", "")
            .replace("CREATE INDEX IF NOT EXISTS `index_library_tracks_dedupKey` ON `library_tracks` (`dedupKey`);\n", "");
        conn.execute_batch(&legacy_schema).unwrap();
        conn.pragma_update(None, "user_version", 2).unwrap();
        conn.execute("INSERT INTO library_tracks VALUES ('/sdcard/Music/A.flac', 'scanner', 'A', 'Artist', '', 'Album', 1, 1, 2000, 2020, 'FLAC', 100, 2, 3)", []).unwrap();
        conn.execute("INSERT INTO library_sources VALUES ('scanner', 1, 123)", [])
            .unwrap();
        let db = LibraryDatabase::from_connection(conn).unwrap();
        let tracks = db.all_tracks(false).unwrap();
        assert_eq!(tracks.len(), 1);
        assert_eq!(tracks[0].dedup_key, "/storage/emulated/0/music/a.flac");
        assert_eq!(tracks[0].added_at_ms, 3);
        assert_eq!(db.source("scanner").unwrap().unwrap().last_sync_ms, 123);
        assert_eq!(db.album_tracks("Album", false).unwrap(), tracks);
        assert_eq!(db.search_tracks("%Artist%", false).unwrap(), tracks);
        assert_eq!(db.artist_album_rows("Artist", false).unwrap().len(), 1);
    }
}
