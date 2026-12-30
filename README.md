# Omni Launcher

**A modular, declarative Android launcher.**

Omni uses native Kotlin and Jetpack Compose to render versioned JSON presets. Presets are data, not executable plugins or scripts.

## Current capabilities

- Native Android HOME activity and app launching.
- Bundled presets, saved/imported presets, and a visual layout editor supporting nested stacks.
- Searchable app grids and lists, pinned apps, configurable labels/columns/visible-app limits, and adaptive app ordering using optional local usage signals.
- Independently configurable left/right horizontal swipe actions and sensitivity.
- Material You dynamic colour on Android 12+, system/light/dark modes, and selectable palettes.
- Theme-pack import, preview, apply, export, and removal with schema and size validation.
- Bounded `.omni` preset archive import/export through Android's Storage Access Framework.
- Dashboard components including weather, currency, and a local expense tracker.
- Weather supports explicit foreground-location consent and manual-city fallback; periodic refresh uses WorkManager.
- Unit tests for gesture actions, app search/ordering, preset validation/archive safety, theme packs, and dashboard data handling.

## Build and install

Requirements: Android Studio, JDK 17, Android SDK 36. The app currently targets SDK 36 and supports Android API 26+.

Open the project in Android Studio, sync Gradle, and run the `app` configuration on a device or emulator. To use it as the home screen, select **Omni Launcher** in Android Settings → Apps → Default apps → Home app (wording varies by device).

### Download a CI debug APK

Every successful Android CI run uploads an artifact named `OmniLauncher-debug-apk`:

1. Open [Android CI workflow runs](https://github.com/michaelkage/OmniLauncher/actions/workflows/android.yml).
2. Select a successful run for the commit you want.
3. Download and extract `OmniLauncher-debug-apk`.
4. Install the APK on an Android API 26+ device. Android may ask you to allow installs from the app opening the APK.

Artifacts are retained for 14 days. These are unsigned debug builds intended for testing, not production distribution.

Before treating a build as ready for daily use, follow the [physical-device validation checklist](docs/DEVICE_TESTING.md). CI passing confirms unit tests and APK assembly, not real-device stability.

## Architecture

- Kotlin / Jetpack Compose owns Android UI, platform APIs, permissions, and intents.
- A typed, versioned preset model and validator define the declarative layout format.
- A component registry renders supported launcher components.
- App catalogue and icon decoding are asynchronous, with shared icon bitmap caching.
- WorkManager schedules network-constrained dashboard refreshes.
- The `native/omni-core` Rust crate contains deterministic domain/core functionality; it is not yet wired into the Android runtime through JNI.

## Optional access backends

Standard launcher operation does not require Shizuku or root. The current prototype includes Shizuku installation detection and a user-triggered SU identity probe. Shizuku user-service integration and reviewed privileged operation adapters are not implemented; do not assume privileged functionality is available.

## Presets and themes

Bundled presets are under `app/src/main/assets/presets/`. Imported presets are stored privately and remain distinct from bundled entries. The `.omni` archive currently accepts exactly one `layout.json`; scripts and extra archive entries are rejected. See [docs/PRESET_FORMAT.md](docs/PRESET_FORMAT.md).

Theme packs are data-only and validated before import. Arbitrary executable extensions are not supported.

## Current limitations

- No physical-device validation has yet been recorded as complete; use the checklist before daily use.
- No signed production/release APK or Play Store distribution pipeline is configured.
- Shizuku binder/user-service integration and privileged root/Shizuku adapters remain incomplete.
- Rust core is not yet integrated with Android through JNI/NDK.
- Asset-bearing preset bundles and a community add-on catalogue are not implemented.

## License

GNU General Public License v3.0 only. See [LICENSE](LICENSE).
