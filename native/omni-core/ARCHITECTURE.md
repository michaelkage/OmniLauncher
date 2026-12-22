# Native architecture and migration plan

## Executive decision

Omni remains an Android application whose platform shell and UI are Kotlin/Jetpack Compose. The Rust crate is an optional deterministic domain engine, not a replacement for Android framework code. The migration proceeds incrementally behind parity tests; Kotlin remains the production source of truth until a native adapter is built, tested on-device, and deliberately enabled.

The Rust crate currently builds as `rlib` and `cdylib`. Its C ABI exposes coarse-grained preset validation and an explicit string-free function. There is not yet a JNI shim, Android NDK build target, Gradle integration, Kotlin native wrapper, or runtime call site. No Android behavior currently depends on Rust.

## Repository stack map

| Concern | Current implementation | Ownership |
| --- | --- | --- |
| HOME/launcher entry point, lifecycle, intents, activity results | `MainActivity.kt` | Kotlin / Android |
| App discovery and package metadata | `apps/AppCatalogue.kt`, `LaunchableApp.kt` | Kotlin / PackageManager |
| Reactive Compose component rendering | `preset/ComponentRegistry.kt` | Kotlin / Compose |
| Preset document model and JSON serialization | `preset/PresetModels.kt` | Kotlin today; mirrored domain model in Rust |
| Preset persistence and bundled assets | `preset/PresetRepository.kt` | Kotlin / Android storage |
| .omni SAF import/export | `preset/PresetArchive.kt` | Kotlin adapter today; bounded archive primitives in Rust |
| Theme pack storage and UI | `theme/ThemePackFormat.kt`, `ThemePackRepository.kt` | Kotlin / Android storage |
| Visual editor, Compose state, drag/drop and accessibility | `MainActivity.kt`, `LayoutEditorOperations.kt`, `DragTargetIndex.kt` | Kotlin / Compose |
| Optional Shizuku/root capability discovery | `access/AccessCapabilities.kt` | Kotlin / Android; privileged adapters remain future work |
| Deterministic validation, nested layout operations, app filtering, theme codec, archive codec | `native/omni-core/src` | Rust candidate domain core |

The current app catalogue queries launcher activities through Android PackageManager, resolves labels and drawables, removes duplicate component names, and sorts labels. Those Android objects must not cross the FFI boundary. A Kotlin adapter can pass only stable scalar data (label/package name) to Rust and retain the original Kotlin app records for rendering and launching.

## Workload and bottleneck assessment

The current code already moves app catalogue loading, preset decoding/indexing, and selected theme restoration onto `Dispatchers.IO`; it uses request generations to prevent stale asynchronous results replacing newer state. Component renderers memoize filtered app lists, and app icon bitmaps are cached with Compose `remember`. These are useful optimizations that should remain in place.

The measurable candidate costs are:
- repeated case-folding and string matching during app search/filter operations;
- JSON decoding and strict validation for imported or edited documents;
- bounded ZIP decompression/compression for .omni archives;
- immutable nested-tree edits and theme-pack validation.

Do not assume Rust will make the UI smoother by itself. Compose recomposition, Android package queries, drawable decoding, activity launches, and frame scheduling are platform/UI workloads. Moving them into Rust would add crossings and complexity without a demonstrated benefit. Benchmark representative inputs before moving any hot path.

## Rust module responsibilities

- `model.rs`: typed serde representation of the Rust-side preset/theme domain. It must remain schema-compatible with `PresetModels.kt` and the documented schema.
- `validation.rs`: deterministic schema and resource-limit validation with structured paths.
- `search.rs`: filtering over borrowed app metadata; returns indices into Kotlin-owned input ordering rather than copying app records.
- `layout.rs`: pure nested-tree append/remove/reorder operations.
- `theme.rs`: bounded theme pack decoding, validation, and encoding.
- `archive.rs`: bounded .omni ZIP operations; no filesystem or Android dependency.
- `ffi.rs`: small C ABI surface. Keep calls coarse-grained (one document/operation per call), not per component or per frame.
- `benches/core.rs`: Criterion microbenchmark baseline. Extend with realistic 100/1,000/5,000-app catalogues and document-size/archive cases before claiming performance gains.

## Platform boundary

Keep these responsibilities in Kotlin:
- Activity, lifecycle, Compose UI/state, accessibility semantics, gestures and frame scheduling.
- PackageManager queries, PackageInstaller, app icons/drawables, Android intents and launch permissions.
- Storage Access Framework document picker and Android Uri/ContentResolver streams.
- SharedPreferences/DataStore and app-private storage APIs.
- Shizuku binder/user-service setup, Android permission checks, user consent and any root capability provider.

Rust may process plain byte slices and scalar domain values. Kotlin owns Android streams and can bridge them using bounded buffers. Do not pass Java object references, Android Uri values, Binder handles, Compose state, or Drawable/Bitmap pointers into Rust.

## FFI contract and safety

The current ABI:
- `omni_core_validate_preset(data, len)` accepts a borrowed byte pointer and length and returns an owned NUL-terminated JSON result pointer, or null for invalid pointer/empty input or allocation/string conversion failure.
- `omni_core_string_free(value)` must be called exactly once for each non-null result returned by the validation function.
- The caller must keep input bytes alive and readable for the duration of the call.
- Rust must never retain the borrowed input pointer after returning.
- Do not unwind panics across the C ABI. The release profile uses `panic = "abort"`; retain explicit input checks and avoid treating abort as recoverable error handling.
- A future JNI adapter must check JNI array lengths before allocation/copy, translate null/error results to Java exceptions or typed results, and release native strings on every path (including exceptions).

The current ABI is validation-only. It does not expose search/layout/archive/theme functions yet. Add each export only with a documented ownership contract and direct tests.

## Schema parity and security

Kotlin and Rust currently have separate model/validator implementations. Before Rust becomes authoritative for any operation:
1. Define canonical fixtures for valid and invalid schema-v1 documents.
2. Run the same fixtures through Kotlin and Rust and compare accept/reject outcomes plus normalized error paths.
3. Test unknown fields, nesting/count limits, malformed UTF-8, oversized inputs, duplicate ZIP entries, extra entries, path traversal names, and decompression bounds.
4. Preserve the data-only rule: presets cannot execute scripts, URLs, reflection, shell commands, arbitrary binder calls, or dynamic native libraries.
5. Treat interaction entries as inert declarations until a reviewed Kotlin action registry explicitly supports a known trigger/action pair.

Do not silently expand the existing .omni format. Its current contract is a ZIP with exactly one `layout.json`, at most 10 MiB compressed archive input and 1 MiB expanded JSON. Image assets and scripts are not part of the supported archive format.

## Android integration sequence

### Phase 0 — establish parity (current)
- Keep Kotlin runtime unchanged.
- Stabilize Rust tests, Clippy, formatting and dependency lockfile.
- Add shared schema fixtures and benchmark baselines.
- Document ABI ownership and failure behavior.

### Phase 1 — native build plumbing
- Pin an Android NDK version compatible with the project's Android Gradle Plugin.
- Build `omni-core` for supported ABIs (initially arm64-v8a and x86_64 emulator; add armeabi-v7a only if required).
- Produce `libomni_core.so` with reproducible CI artifacts.
- Add a minimal JNI shim in C/C++ or a carefully audited JNI bridge. Kotlin cannot call the current C ABI directly through `external fun` without JNI exports.
- Keep native build optional for local/CI Android builds until all supported ABI artifacts are available.

### Phase 2 — safe Kotlin adapter
- Add a single `NativeOmniCore` boundary with library-load failure handling and capability reporting.
- Start with validation of imported preset bytes only; keep Kotlin validation as fallback and compare results in tests.
- Ensure SAF streams remain Kotlin-owned and bounded before bytes cross JNI.
- Do not move app discovery, rendering, gestures, or launch operations into Rust.

### Phase 3 — measured domain migration
- Compare Rust and Kotlin throughput/allocations for app filtering and document validation on real representative inputs.
- Migrate one operation at a time only when benchmarks show a meaningful improvement and parity tests are green.
- Keep a Kotlin fallback for unsupported ABIs and native load failures.
- Add device tests for ABI loading, malformed inputs, memory ownership, and lifecycle behavior.

### Phase 4 — optional advanced native workloads
Only consider animation math, richer indexing, or other native workloads if profiling identifies a CPU-bound bottleneck. Do not add Tokio, Rayon, custom allocators, SIMD, WebAssembly, Python/Polars, or a scripting runtime by default. A launcher is latency-sensitive and mostly platform/UI-bound; extra runtime machinery can cost more than it saves.

## Acceptance criteria

A migration step is complete only when:
- Kotlin/Rust parity fixtures pass;
- Rust `cargo fmt --all -- --check`, `cargo test --all-targets`, and `cargo clippy --all-targets -- -D warnings` pass;
- Android unit tests and debug APK assembly pass;
- JNI ownership/error paths are covered by tests;
- benchmark methodology and before/after numbers are recorded for any performance claim;
- the Android app remains fully usable if the native library is unavailable.

## Current status

Implemented in Rust: typed domain models, validation, search returning source indices, nested layout operations, theme codec, bounded archive codec, C ABI validation/free pair, Criterion app-search benchmark, and unit tests.

Not implemented: JNI adapter, NDK/Gradle integration, Kotlin wrapper, shared cross-language fixtures, device-level native tests, and production routing of app operations through Rust. These are explicit next milestones, not completed features.
