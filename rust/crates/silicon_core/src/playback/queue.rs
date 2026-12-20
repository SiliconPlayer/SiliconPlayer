//! Queue navigation helpers shared by Android and desktop playback.

/// Adjacent-queue index with explicit wrap; `None` at the boundary without
/// wrap or when the current index is outside the queue.
pub fn resolve_adjacent_index(
    current_index: i32,
    offset: i32,
    size: i32,
    wrap: bool,
) -> Option<i32> {
    if size <= 0 || current_index < 0 || current_index >= size {
        return None;
    }
    let raw_target_index = current_index.checked_add(offset)?;
    if wrap {
        return Some(raw_target_index.rem_euclid(size));
    }
    if raw_target_index >= 0 && raw_target_index < size {
        Some(raw_target_index)
    } else {
        None
    }
}

pub fn shuffled_indices(size: i32) -> Result<Vec<i32>, getrandom::Error> {
    let mut indices: Vec<i32> = (0..size).collect();
    for index in (1..indices.len()).rev() {
        let bound = index as u32 + 1;
        let threshold = bound.wrapping_neg() % bound;
        let mut random = getrandom::u32()?;
        while random < threshold {
            random = getrandom::u32()?;
        }
        indices.swap(index, (random % bound) as usize);
    }
    Ok(indices)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn shuffle_keeps_every_queue_entry_once() {
        let mut indices = shuffled_indices(100).unwrap();
        indices.sort_unstable();
        assert_eq!(indices, (0..100).collect::<Vec<_>>());
        assert!(shuffled_indices(0).unwrap().is_empty());
        assert_eq!(shuffled_indices(1).unwrap(), vec![0]);
    }

    #[test]
    fn adjacent_index_matches_android_advance_math() {
        assert_eq!(resolve_adjacent_index(2, 1, 5, false), Some(3));
        assert_eq!(resolve_adjacent_index(4, 1, 5, false), None);
        assert_eq!(resolve_adjacent_index(0, -1, 5, false), None);
        assert_eq!(resolve_adjacent_index(4, 1, 5, true), Some(0));
        assert_eq!(resolve_adjacent_index(0, -1, 5, true), Some(4));
        assert_eq!(resolve_adjacent_index(1, 1, 5, true), Some(2));
        assert_eq!(resolve_adjacent_index(-1, 1, 5, true), None);
        assert_eq!(resolve_adjacent_index(0, 1, 0, true), None);
        assert_eq!(resolve_adjacent_index(i32::MAX, 1, i32::MAX, true), None);
    }
}
