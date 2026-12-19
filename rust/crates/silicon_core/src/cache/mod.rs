//! Progressive remote-source cache policy: metadata, chunk state and
//! prefetch planning.

use serde_json::{json, Value};

pub const PROGRESSIVE_REMOTE_SOURCE_CACHE_DIR: &str = "progressive_remote_sources";
pub const PROGRESSIVE_REMOTE_SOURCE_CACHE_VERSION: i32 = 1;
pub const DEFAULT_PROGRESSIVE_CACHE_CHUNK_SIZE_BYTES: i32 = 64 * 1024;
pub const CHUNK_STATE_UNCACHED: u8 = 0;
pub const CHUNK_STATE_CACHED: u8 = 1;
pub const CHUNK_STATE_FETCHING: u8 = 2;

pub fn meta_contents(size_bytes: i64, chunk_size_bytes: i32) -> String {
    format!(
        "version={PROGRESSIVE_REMOTE_SOURCE_CACHE_VERSION}\nsizeBytes={size_bytes}\nchunkSizeBytes={chunk_size_bytes}\n"
    )
}

pub fn meta_matches(existing: Option<&str>, size_bytes: i64, chunk_size_bytes: i32) -> bool {
    existing == Some(meta_contents(size_bytes, chunk_size_bytes).as_str())
}

pub fn chunk_count(size_bytes: i64, chunk_size_bytes: i32) -> i32 {
    if size_bytes <= 0 || chunk_size_bytes <= 0 {
        return 0;
    }
    ((size_bytes + chunk_size_bytes as i64 - 1) / chunk_size_bytes as i64) as i32
}

fn chunk_end_offset(chunk_index: i32, size_bytes: i64, chunk_size_bytes: i32) -> i64 {
    let chunk_offset = chunk_index as i64 * chunk_size_bytes as i64;
    let remaining = (size_bytes - chunk_offset).max(0);
    chunk_offset + remaining.min(chunk_size_bytes as i64)
}

fn current_chunk_size(chunk_index: i32, size_bytes: i64, chunk_size_bytes: i32) -> i32 {
    let chunk_offset = chunk_index as i64 * chunk_size_bytes as i64;
    let remaining = (size_bytes - chunk_offset).max(0);
    remaining.min(chunk_size_bytes as i64) as i32
}

pub fn cached_prefix_bytes(states: &[u8], size_bytes: i64, chunk_size_bytes: i32) -> i64 {
    let count = chunk_count(size_bytes, chunk_size_bytes);
    let mut prefix = 0i64;
    for chunk in 0..count {
        let state = states.get(chunk as usize).copied().unwrap_or(CHUNK_STATE_UNCACHED);
        if state != CHUNK_STATE_CACHED {
            break;
        }
        prefix = chunk_end_offset(chunk, size_bytes, chunk_size_bytes);
    }
    prefix.min(size_bytes.max(0))
}

pub fn prefetch_target_bytes(max_bytes_to_prefetch: Option<i64>, size_bytes: i64) -> i64 {
    let requested = match max_bytes_to_prefetch {
        Some(value) => value.max(0),
        None => size_bytes,
    };
    requested.min(size_bytes)
}

pub fn has_remaining_prefetch_work(
    states: &[u8],
    size_bytes: i64,
    chunk_size_bytes: i32,
    max_bytes_to_prefetch: Option<i64>,
) -> bool {
    let target = prefetch_target_bytes(max_bytes_to_prefetch, size_bytes);
    if target <= 0 {
        return false;
    }
    cached_prefix_bytes(states, size_bytes, chunk_size_bytes) < target
}

/// Resolves persisted chunk-map bytes against the existing data file length:
/// entries are only cached when their chunk is fully persisted.
pub fn restore_chunk_states(
    persisted: &[u8],
    data_file_length: i64,
    size_bytes: i64,
    chunk_size_bytes: i32,
) -> Vec<u8> {
    let count = chunk_count(size_bytes, chunk_size_bytes);
    let mut states = vec![CHUNK_STATE_UNCACHED; count.max(0) as usize];
    for chunk in 0..count.min(persisted.len() as i32) {
        let raw = persisted[chunk as usize];
        if raw != 0
            && chunk_end_offset(chunk, size_bytes, chunk_size_bytes) <= data_file_length
        {
            states[chunk as usize] = CHUNK_STATE_CACHED;
        }
    }
    states
}

/// Chunk indices whose cached flag must be cleared because the data file is short.
pub fn stale_cached_chunks(
    states: &[u8],
    data_file_length: i64,
    size_bytes: i64,
    chunk_size_bytes: i32,
) -> Vec<i32> {
    let count = chunk_count(size_bytes, chunk_size_bytes);
    let mut stale = Vec::new();
    for chunk in 0..count {
        let state = states.get(chunk as usize).copied().unwrap_or(CHUNK_STATE_UNCACHED);
        if state == CHUNK_STATE_CACHED
            && chunk_end_offset(chunk, size_bytes, chunk_size_bytes) > data_file_length
        {
            stale.push(chunk);
        }
    }
    stale
}

/// Delay required to keep background prefetch under the byte rate limit.
pub fn rate_limit_delay_ms(
    bytes_fetched: i64,
    started_at_ms: i64,
    now_ms: i64,
    rate_limit_bytes_per_second: Option<i64>,
) -> i64 {
    let Some(rate) = rate_limit_bytes_per_second else {
        return 0;
    };
    let rate = rate.max(1);
    let target_elapsed = (bytes_fetched * 1000) / rate;
    let actual_elapsed = (now_ms - started_at_ms).max(0);
    (target_elapsed - actual_elapsed).max(0)
}

/// Pure policy entry points shared with the platform cache implementation.
pub fn call(op: &str, args: &Value) -> Value {
    let int = |key: &str, default: i64| {
        args.get(key)
            .and_then(Value::as_i64)
            .unwrap_or(default)
    };
    let size_bytes = int("sizeBytes", 0);
    let chunk_size_bytes = int("chunkSizeBytes", DEFAULT_PROGRESSIVE_CACHE_CHUNK_SIZE_BYTES as i64) as i32;
    let states: Vec<u8> = args
        .get("states")
        .and_then(Value::as_str)
        .map(|text| text.bytes().collect())
        .unwrap_or_default();
    match op {
        "metaContents" => json!(meta_contents(size_bytes, chunk_size_bytes)),
        "metaMatches" => {
            let existing = args.get("existing").and_then(Value::as_str);
            json!(meta_matches(existing, size_bytes, chunk_size_bytes))
        }
        "chunkCount" => json!(chunk_count(size_bytes, chunk_size_bytes)),
        "chunkSize" => {
            let chunk_index = int("chunkIndex", 0) as i32;
            json!(current_chunk_size(chunk_index, size_bytes, chunk_size_bytes))
        }
        "chunkEndOffset" => {
            let chunk_index = int("chunkIndex", 0) as i32;
            json!(chunk_end_offset(chunk_index, size_bytes, chunk_size_bytes))
        }
        "cachedPrefixBytes" => json!(cached_prefix_bytes(&states, size_bytes, chunk_size_bytes)),
        "prefetchTargetBytes" => {
            let max = args.get("maxBytesToPrefetch").and_then(Value::as_i64);
            json!(prefetch_target_bytes(max, size_bytes))
        }
        "hasRemainingPrefetchWork" => {
            let max = args.get("maxBytesToPrefetch").and_then(Value::as_i64);
            json!(has_remaining_prefetch_work(
                &states,
                size_bytes,
                chunk_size_bytes,
                max
            ))
        }
        "restoreChunkStates" => {
            let data_length = int("dataFileLength", 0);
            let persisted = args
                .get("persisted")
                .and_then(Value::as_str)
                .map(|text| text.bytes().collect::<Vec<u8>>())
                .unwrap_or_default();
            let restored = restore_chunk_states(&persisted, data_length, size_bytes, chunk_size_bytes);
            let text: String = restored.into_iter().map(|byte| byte as char).collect();
            json!(text)
        }
        "staleCachedChunks" => {
            let data_length = int("dataFileLength", 0);
            json!(stale_cached_chunks(&states, data_length, size_bytes, chunk_size_bytes))
        }
        "rateLimitDelayMs" => {
            let rate = args.get("rateLimitBytesPerSecond").and_then(Value::as_i64);
            json!(rate_limit_delay_ms(
                int("bytesFetched", 0),
                int("startedAtMs", 0),
                int("nowMs", 0),
                rate
            ))
        }
        _ => Value::Null,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn meta_round_trips_and_matches() {
        let text = meta_contents(1000, 64);
        assert_eq!(
            text,
            "version=1\nsizeBytes=1000\nchunkSizeBytes=64\n"
        );
        assert!(meta_matches(Some(&text), 1000, 64));
        assert!(!meta_matches(Some(&text), 1001, 64));
        assert!(!meta_matches(None, 1000, 64));
    }

    #[test]
    fn chunk_math_and_prefix() {
        assert_eq!(chunk_count(0, 64), 0);
        assert_eq!(chunk_count(128, 64), 2);
        assert_eq!(chunk_count(129, 64), 3);
        assert_eq!(current_chunk_size(2, 129, 64), 1);
        assert_eq!(chunk_end_offset(2, 129, 64), 129);
        let states = [CHUNK_STATE_CACHED, CHUNK_STATE_CACHED, CHUNK_STATE_UNCACHED];
        assert_eq!(cached_prefix_bytes(&states, 129, 64), 128);
        assert!(has_remaining_prefetch_work(&states, 129, 64, None));
        assert!(!has_remaining_prefetch_work(&states, 129, 64, Some(128)));
    }

    #[test]
    fn restore_requires_persisted_chunk_data() {
        let persisted = vec![1, 1, 1];
        let restored = restore_chunk_states(&persisted, 70, 129, 64);
        assert_eq!(restored, vec![CHUNK_STATE_CACHED, CHUNK_STATE_UNCACHED, CHUNK_STATE_UNCACHED]);
        let stale = stale_cached_chunks(&[1, 1, 1], 70, 129, 64);
        assert_eq!(stale, vec![1, 2]);
    }

    #[test]
    fn rate_limit_shapes_prefetch_delay() {
        assert_eq!(rate_limit_delay_ms(1000, 0, 250, Some(1000)), 750);
        assert_eq!(rate_limit_delay_ms(1000, 0, 1200, Some(1000)), 0);
        assert_eq!(rate_limit_delay_ms(1000, 0, 0, None), 0);
        assert_eq!(rate_limit_delay_ms(1000, 0, 0, Some(0)), 1_000_000);
    }
}
