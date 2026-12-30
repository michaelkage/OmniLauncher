# Physical-device validation

This checklist is for validating an Omni Launcher debug build on a real Android device. CI unit tests and APK assembly do not replace these checks. Record the device model, Android version, build commit, and any failures before treating a scenario as verified.

## Install the debug build

1. Open the [Android CI workflow runs](https://github.com/michaelkage/OmniLauncher/actions/workflows/android.yml).
2. Open a successful run for the commit being tested.
3. Download the `OmniLauncher-debug-apk` artifact and extract the ZIP.
4. Install the APK on a device running Android 8.0 (API 26) or newer. If Android prompts you, allow installation from the app used to open the APK.
5. Launch Omni Launcher, then set it as the default Home app in Android's Default apps / Home app settings.
6. Keep another launcher available so you can switch back if the debug build misbehaves.

Debug builds are for testing, not Play Store distribution. The CI artifact is retained for 14 days.

## Smoke test

- [ ] App installs and launches without crashing.
- [ ] Android lets Omni Launcher become the default Home app.
- [ ] Pressing Home returns to the launcher reliably, including after launching and leaving several apps.
- [ ] App drawer/grid and list surfaces render; app labels and icons appear.
- [ ] Launch several apps from the launcher and return Home.
- [ ] Open launcher settings and return without losing the current layout.
- [ ] Switch among bundled presets; restart the launcher and confirm the selected preset persists.
- [ ] Open the layout editor, make a small change, save it, leave the screen, and confirm the change persists.
- [ ] Test left and right swipe actions independently, including setting either side to None.
- [ ] Verify vertical scrolling still works in screens containing vertically scrollable content.
- [ ] Change theme/appearance, restart, and confirm the selected appearance is restored.
- [ ] Import and export a preset archive using Android's document picker.
- [ ] Test with system dark mode both enabled and disabled.

## Dashboard and permissions

- [ ] Weather remains usable when location permission is denied.
- [ ] Grant foreground location permission only after the app explains the request; verify weather can resolve the device location.
- [ ] Revoke location permission in Android settings; verify the launcher does not crash and does not continue a location-based refresh.
- [ ] Enter a city manually and verify weather can load without granting location permission.
- [ ] Disable network access, reopen the dashboard, and verify cached values or a clear unavailable state are shown without a crash.
- [ ] Restore network access and verify scheduled refresh eventually updates the displayed data.
- [ ] Verify currency data shows its update time and handles offline/API failure gracefully.
- [ ] Verify expense entry survives app restart and the monthly total is sensible.
- [ ] If enabling usage-based adaptive ordering, grant Usage Access explicitly; deny it as well and verify ordinary app launching remains functional.

## Stability and regression

- [ ] Rotate the device if supported by the current launcher configuration; verify no crash or lost state.
- [ ] Background the launcher, wait several minutes, and return Home.
- [ ] Reboot the device and verify the launcher can be selected and opened.
- [ ] Test on battery saver and with background restrictions enabled.
- [ ] Check that repeated app launches do not cause obvious icon-loading jank, blank tiles, or unbounded memory growth.
- [ ] Check TalkBack labels and touch target usability for primary launcher controls.
- [ ] Switch back to the previous Home app and verify recovery is straightforward.

## Test record

Record:

- Device model:
- Android version / API:
- Omni Launcher version and commit:
- Date:
- Checklist failures (include steps to reproduce):
- Logcat or crash report reference:

Do not mark the launcher daily-driver ready until the smoke test, permission-denial paths, reboot test, and stability checks have been exercised on physical hardware.
