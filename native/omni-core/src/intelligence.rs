//! Deterministic launcher intelligence: usage ranking and adaptive tile allocation.
//!
//! Android owns collection and permission checks. This module accepts only scalar
//! snapshots and returns indices into caller-owned app records.
use std::cmp::Ordering as CmpOrdering;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum TileSize {
    Small,
    Medium,
    Large,
}

#[derive(Debug, Clone, Copy)]
pub struct UsageSignal<'a> {
    pub package_name: &'a str,
    pub foreground_ms: u64,
    pub last_used_epoch_ms: u64,
    pub pinned: bool,
}

#[derive(Debug, Clone, Copy)]
pub struct RankingConfig {
    /// Weight applied to log-scaled foreground duration.
    pub usage_weight: f64,
    /// Weight applied to recency, decaying exponentially over the half-life.
    pub recency_weight: f64,
    /// Half-life for recency in milliseconds.
    pub recency_half_life_ms: u64,
    /// Number of apps assigned large tiles, in ranked order.
    pub large_tiles: usize,
    /// Number of apps assigned medium tiles after large tiles.
    pub medium_tiles: usize,
}

impl Default for RankingConfig {
    fn default() -> Self {
        Self {
            usage_weight: 1.0,
            recency_weight: 0.35,
            recency_half_life_ms: 6 * 60 * 60 * 1_000,
            large_tiles: 2,
            medium_tiles: 4,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct RankedApp {
    pub source_index: usize,
    pub score: f64,
    pub tile_size: TileSize,
}

/// Scores an app snapshot and returns source indices in descending priority.
/// Pinned apps always precede unpinned apps; ties retain stable source order.
pub fn rank_apps(
    signals: &[UsageSignal<'_>],
    now_epoch_ms: u64,
    config: RankingConfig,
) -> Vec<RankedApp> {
    let half_life = config.recency_half_life_ms.max(1) as f64;
    let mut ranked: Vec<RankedApp> = signals
        .iter()
        .enumerate()
        .map(|(source_index, signal)| {
            let usage = (signal.foreground_ms as f64 / 60_000.0).ln_1p();
            let age = now_epoch_ms.saturating_sub(signal.last_used_epoch_ms) as f64;
            let recency = 2_f64.powf(-age / half_life);
            let score = usage * config.usage_weight + recency * config.recency_weight;
            RankedApp {
                source_index,
                score: if signal.pinned { score + 1_000_000.0 } else { score },
                tile_size: TileSize::Small,
            }
        })
        .collect();

    ranked.sort_by(|left, right| {
        right.score.partial_cmp(&left.score).unwrap_or(CmpOrdering::Equal)
            .then_with(|| left.source_index.cmp(&right.source_index))
    });

    for (rank, app) in ranked.iter_mut().enumerate() {
        app.tile_size = if rank < config.large_tiles {
            TileSize::Large
        } else if rank < config.large_tiles.saturating_add(config.medium_tiles) {
            TileSize::Medium
        } else {
            TileSize::Small
        };
    }
    ranked
}

/// Returns the UTC-independent local-day reset boundary supplied by the platform.
/// The caller computes the local 04:00 boundary using Android's timezone APIs.
pub fn usage_window_start(now_epoch_ms: u64, local_reset_boundary_epoch_ms: u64) -> u64 {
    if local_reset_boundary_epoch_ms <= now_epoch_ms {
        local_reset_boundary_epoch_ms
    } else {
        local_reset_boundary_epoch_ms.saturating_sub(24 * 60 * 60 * 1_000)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn usage_and_recency_determine_rank_and_tile_sizes() {
        let signals = [
            UsageSignal { package_name: "a", foreground_ms: 10 * 60_000, last_used_epoch_ms: 9_900, pinned: false },
            UsageSignal { package_name: "b", foreground_ms: 60 * 60_000, last_used_epoch_ms: 1_000, pinned: false },
            UsageSignal { package_name: "c", foreground_ms: 1_000, last_used_epoch_ms: 9_999, pinned: false },
        ];
        let ranked = rank_apps(&signals, 10_000, RankingConfig { large_tiles: 1, medium_tiles: 1, ..RankingConfig::default() });
        assert_eq!(ranked[0].source_index, 1);
        assert_eq!(ranked[0].tile_size, TileSize::Large);
        assert_eq!(ranked[1].source_index, 0);
        assert_eq!(ranked[1].tile_size, TileSize::Medium);
        assert_eq!(ranked[2].source_index, 2);
        assert_eq!(ranked[2].tile_size, TileSize::Small);
    }

    #[test]
    fn pinned_apps_are_prioritized_without_losing_source_identity() {
        let signals = [
            UsageSignal { package_name: "heavy", foreground_ms: u64::MAX / 2, last_used_epoch_ms: 1, pinned: false },
            UsageSignal { package_name: "pinned", foreground_ms: 0, last_used_epoch_ms: 0, pinned: true },
        ];
        let ranked = rank_apps(&signals, 10_000, RankingConfig::default());
        assert_eq!(ranked[0].source_index, 1);
    }

    #[test]
    fn future_reset_boundary_resolves_to_previous_day() {
        let day = 86_400_000;
        assert_eq!(usage_window_start(day + 1_000, day + 2_000), 2_000);
        assert_eq!(usage_window_start(day + 3_000, day + 2_000), day + 2_000);
    }
}
