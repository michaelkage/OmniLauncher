# Native architecture and migration plan

## Product invariant

**Everything is a feature. Nothing is filler.** Every screen, tile, gesture, animation, setting, permission, background process, and interaction must have an explicit user purpose. Baseline launcher capabilities are designed as configurable, composable features rather than assumed defaults.

Omni is an adaptive operating experience, not merely an app grid. Product capabilities are organized around five rules:
1. Configurable: layouts, gestures, ranking, refresh cadence, animations, and information density have explicit settings.
2. Intelligent: app priority can use usage frequency, recency, time of day, and user-pinned importance.
3. Interactive: information components expose intentional, registered actions.
4. Composable: layouts, tiles, widgets, and actions are reusable declarative components.
5. Intentional: no background work, permission, visual element, or complexity without a user-facing benefit.

## Executive decision

Omni remains an Android application whose platform shell and UI are Kotlin/Jetpack Compose. The Rust crate is an optional deterministic domain engine, not a replacement for Android framework code. Migration proceeds incrementally behind parity tests; Kotlin remains the production source of truth until a native adapter is built, tested on-device, and deliberately enabled.

The Rust crate builds as `rlib` and `cdylib`. Its C ABI exposes coarse-grained preset validation and an explicit string-free function. There is not yet a JNI shim, Android NDK build target, Gradle integration, Kotlin native wrapper, or runtime call site. No Android behavior currently depends on Rust.

## Adaptive intelligence engine

Implemented in `intelligence.rs`:
- Accepts scalar usage snapshots only; Android `UsageStats`, PackageManager and app objects never cross the boundary.
- Ranks using log-scaled foreground duration and exponentially decaying recency.
- Supports user-pinned priority and stable source indices.
- Assigns configurable large/medium/small tile tiers to ranked results.
- Exposes reset-window arithmetic while requiring the platform adapter to compute the local-time 04:00 boundary.
- Tests ordering, tile allocation, pinned priority and reset-boundary behavior.

Android remains responsible for Usage Access consent, timezone-aware reset calculation, hourly in-process refresh, and collecting package usage. The app must function normally when Usage Access is denied; ranking then falls back to the user's chosen/default order. Usage data is sensitive: collect only what the feature needs, keep it local, expose a clear off switch, and do not transmit it.

## Platform boundary

Kotlin owns Activity/lifecycle, Compose, accessibility, gestures, PackageManager, app icons/intents, UsageStatsManager, Usage Access consent, timezone, scheduling, SAF, storage, Shizuku/Binder, and root capability providers. Rust receives plain byte slices and scalar domain values only. Android objects never cross FFI.

## Existing Rust modules

- `model.rs`: typed serde domain models.
- `validation.rs`: deterministic schema/resource validation.
- `search.rs`: filtering that returns source indices.
- `intelligence.rs`: deterministic usage ranking, pinned priority, tile allocation and reset-window arithmetic.
- `layout.rs`: pure nested-tree mutation.
- `theme.rs`: bounded theme codec.
- `archive.rs`: bounded .omni ZIP codec.
- `ffi.rs`: C ABI validation/free pair.
- `benches/core.rs`: Criterion baseline.

## FFI and security

The current ABI is validation-only: `omni_core_validate_preset(data, len)` returns an owned NUL-terminated JSON result, freed exactly once with `omni_core_string_free`. Input bytes are borrowed for the duration of the call. No panic may unwind across C ABI. Search/ranking/layout/archive/theme are not exported yet.

Presets remain declarative data only. Interaction entries are inert until a reviewed Kotlin action registry supports a known trigger/action pair. .omni remains a ZIP with exactly one `layout.json`, at most 10 MiB compressed input and 1 MiB expanded JSON.

## Implementation sequence

1. **Parity and domain engine:** shared Kotlin/Rust schema fixtures, deterministic validation/search/layout/theme/archive and adaptive ranking.
2. **Usage adapter:** optional Usage Access explanation/settings handoff; local-only foreground totals and last-used timestamps; configurable hourly refresh; local 04:00 reset; graceful fallback.
3. **Adaptive UI:** default two large, four medium and remaining small tiles; user overrides; responsive Compose rendering.
4. **Native build:** pinned NDK, arm64-v8a and x86_64, minimal JNI shim, optional build until device-tested.
5. **Safe native adapter:** one Kotlin boundary, load-failure handling, Kotlin validation fallback, bounded SAF bytes.
6. **Composable capabilities:** versioned feature descriptors, typed action registry, configurable gestures, contextual tiles, permission states, refresh scheduling, disable controls and tests.

## Acceptance criteria

Kotlin/Rust parity fixtures, Rust fmt/tests/Clippy, Android tests and debug APK assembly must pass. JNI ownership/error paths and supported ABIs must be device-tested. Performance claims require before/after measurements. App remains fully usable without native code or optional permissions.

## Status

Implemented: typed domain models, validation, search, nested layout operations, theme/archive codecs, validation C ABI, deterministic Rust adaptive ranking/tile allocation, Criterion baseline, and shared schema fixtures. The Android app now has an optional Usage Access adapter, local 04:00 usage-window collection, hourly in-process refresh, post-settings refresh, a persisted adaptive-tiles switch, adaptive grid ranking, large/medium/small bento tile sizing, and usage-duration labels on large tiles. A safe allowlisted action registry opens system alarms and calendar apps; the clock and new date component are interactive. The bundled presets include date components, and a new Adaptive Bento preset demonstrates the adaptive grid. Missing permission/data falls back to the existing app order and compact tiles; explicit alphabetical preset ordering is preserved.

Implemented on Android:
- Persistent app pin management, a local-only monthly NGN expense logger, Google web search, configurable double-tap logo actions, and configurable horizontal swipe-left/swipe-right actions over the app area. Swipe actions are restricted to a reviewed allowlist: no-op, open Google, open Android settings, toggle adaptive tiles, or cycle to the next bundled preset. Gesture preferences are persisted locally. Swipe sensitivity is adjustable from 40–160 dp (72 dp default); action IDs are sanitized at load and dispatch boundaries, and pure resolution/allowlist behavior is covered by unit tests. Completed horizontal swipes show a brief direction/action confirmation; the detector is horizontal-only so vertical list scrolling remains with LazyColumn.
- Weather tile with explicit device-location permission consent, a manual-city geocoding fallback that requires no location permission, recent-location recovery, permission-revocation checks, and visible refresh timestamps. Device location is requested only while the user has selected device mode; no background-location permission is requested.
- Persistent dashboard refresh through WorkManager: a connectivity-constrained immediate refresh plus unique hourly periodic work for weather and USD-based currency rates. Successful data sources are cached independently in local preferences; a failure in either source requests retry. The currency endpoint may publish rates less frequently than the hourly poll.
- Weather and currency tiles read their local cache while the launcher is open. Weather/currency network requests run on IO dispatchers, and coroutine cancellation is propagated.

The local expense log does not need a periodic worker; its UI updates when entries are added. Clock/date are derived from the device clock. Usage intelligence remains local and refreshes in-process rather than adding a separate persistent background collector.

Not implemented: configurable tile counts/weights, vertical/swipe-edge gesture variants, JNI/NDK/Gradle integration, Kotlin native wrapper, device-level native tests, and production Rust routing. These remain explicit milestones.
