# ZinisterOS Roadmap

**Status:** Phase 0 approved with adjustments (2026-12-26) and committed to `main`. No phase below is complete except Phase 0.
**Date:** 2026-12-26
**Related documents:** [Architecture](ARCHITECTURE.md) · [Hardware assessment](HARDWARE.md)

## 1. How to read this roadmap

Each phase ends with a device check and a short written result. A phase is not done because code merges. It is done when the exit check passes on a named device and build.

**Difficulty scale**

| Rating | Meaning |
|---|---|
| Low | Small, well-understood work. Few unknowns. |
| Medium | New tooling or careful integration. Some unknowns. |
| Medium-High | Several connected parts. Needs on-device tuning. |
| High | Large design or platform risk. Likely needs a spike before the build. |
| Very High | May not be possible for a normal app. Research only until proven. |

No calendar estimates are given. Phase 1 will show how fast the phone-only loop really is. Guessing dates before that would be misleading.

**Hard rules**

- Do not build fake versions of system features. No fake live app windows. No fake call screen.
- Do not claim a feature works until it passes on a real device.
- Keep the Oppo A54 profile light. Measure before adding visual effects.
- Keep the premium visual identity in every quality profile: glass, rim light, depth, and smooth motion.
- Keep the repository free of APKs, signing keys, API keys, and private chat data.

## 2. Phase summary

| Phase | Goal | Difficulty | Main test device | Exit gate |
|---|---|---|---|---|
| 0 | Research, architecture, hardware and roadmap | Low | None | Three documents reviewed and decisions approved. |
| 1 | Project skeleton, CI APK, compatibility probe | Medium | Oppo A54 | Debug APK builds in CI, installs, and exports a full sensor, GPU and frame-time report. |
| 2 | Spatial stage with one glass window, mono and touch-first | Medium-High | Oppo A54 | One real glass window with crisp text holds a measured frame budget or a declared 30 FPS cap. |
| 3 | Stereo and 3DoF VR runtime | High | Gyro-capable phone | Stereo view, recenter, dwell selection, and stable head tracking pass a comfort and drift check. |
| 4 | Spatial shell: home, dock, control centre, several own windows | High | Oppo A54 + gyro phone | Three app-owned windows can be opened, moved, resized, focused and closed without frame or memory failure. |
| 5 | Notification panel and actions | Medium-High | Oppo A54 | Panel shows, dismisses, and triggers exposed actions for tested apps. Limits are visible in the UI. |
| 6 | Cinema and web content | High | Oppo A54 + gyro phone | Local video plays in a spatial cinema screen. YouTube path is chosen from a completed WebView spike. |
| 7 | Single-app mirror and call integration research | Very High | Android 14+ test phone | A go/no-go note. Nothing ships unless it is reliable and allowed for a normal app. |
| 8 | Hardening and release candidate | Medium-High | Both phones | Thermal soak, memory checks, crash recovery, signed APK, and release notes. |

## 3. First feature to implement

**First user-facing feature:** the **Spatial Home Stage with one floating glass window**.

It should contain one live panel (a clock and device status card), the dark environment, a pointer, and recenter/reset controls. On the Oppo A54 it runs in phone-in-hand mono mode with touch. On a gyro phone it adds stereo and 3DoF head look. This one feature proves the important parts: glass rendering, readable text, a spatial window, input, frame pacing, and the quality controller.

Before that feature, Phase 1 builds the **Diagnostics Lab**. It is not a product feature. It is the instrument that tells us whether the Oppo A54 can meet the frame target and whether a real gyroscope exists.

## 4. Phase details

### Phase 0 — Foundation and decisions

**Difficulty:** Low. **Status:** complete. Approved with adjustments on 2026-12-26 and committed to `main`.

Work: compare technical options, record Android limits, choose the stack, define modules, write performance budgets, and list decisions.

Exit gate (met): approval with adjustments is recorded in [ARCHITECTURE.md](ARCHITECTURE.md#8-decisions-and-approval-status). The adjusted documents are committed to `main`. No app code in this phase.

### Phase 1 — Project skeleton, CI and compatibility probe

**Difficulty:** Medium. This phase is not visual, but it is the most important one. It removes guesses about the hardware and the build loop.

**Work**

1. Create the Gradle project with `:app`, `:core:spatial`, `:engine:gl`, and `:platform`. Use `minSdk 29` (Android 10) and the current stable compile/target SDK at the time of the build. Pin Gradle, Android Gradle Plugin, Kotlin, and JDK versions in one version catalog.
2. Add a GitHub Actions workflow that builds `assembleDebug`, runs pure Kotlin unit tests, and uploads the APK as an artifact. Use read-only repository permissions. Pin third-party actions to full commit hashes.
3. Add a Diagnostics Lab screen with:
   - Device model, build, Android version, RAM, storage, and display modes. Confirm the refresh rate is 60 Hz.
   - GLES vendor, renderer, version, and checked extensions. Record the EGL config.
   - Every sensor exposed by Android on this exact unit: type, name, vendor, version, maximum rate, and a short live sample. Show clearly whether `TYPE_GYROSCOPE` is a physical gyroscope or a vendor pseudo sensor. Do not infer this from the model name or from desk sources. Regional hardware variants can differ.
   - Thermal status and battery temperature.
   - A 30-second render test with four scenes: clear screen, one textured quad, two stereo quads with a copy pass, and two stereo quads at 60% per-eye resolution into a full-screen lens pass. Animate the quad slowly.
   - Frame statistics: average, 95th percentile, missed-vsync count, and memory use. Export them as a text/JSON report.
   - A "Save report" action that writes to app storage and opens the Android share sheet. Also save a PNG of the last frame.
4. Build the debug pipeline first. Do not store signing credentials and do not create a release-signing setup in Phase 1. The CI runner generates a fresh debug key, so Android may refuse to update over a previous build. Uninstall the old build when that happens. Add persistent debug signing later, only when update-in-place installs are needed.
5. Add a 2D onboarding screen that shows permissions and device limits. No spatial permissions yet.

**Deliverable:** installable debug APK, CI workflow, Lab report, and one page of measured results.

**Exit gate**

- The APK builds on CI from a push made on the phone.
- The APK installs and launches on the Oppo A54.
- The Lab report lists the real sensor and GLES facts.
- A 10-minute run does not crash or lose the GL context.
- We know the frame time of the four test scenes. We know if 60 FPS is realistic, or if 30 FPS is the honest floor.

**Decisions produced:** which phone does stereo and head tracking; starting render scale; whether Cardboard SDK is needed for sensors or optics.

### Phase 2 — Spatial Home Stage v0 (mono, touch-first)

**Difficulty:** Medium-High. This is the first real renderer and interaction pass.

**Work**

- Start the custom EGL render thread on a `SurfaceView`. Draw a dark gradient environment with a few soft shapes.
- Add one world-locked glass window at about 2 m. Build the glass shader from the architecture plan: tint, rounded SDF edge, rim, Fresnel, grain, contact shadow, and a baked reflection strip. No blur pass. Keep the full glass look; optimize sampling cost, not the identity.
- Render a live clock and status card with Android `Canvas` into a reusable bitmap. Upload only when the content changes.
- Add touch look, tap selection, a single window drag control, and reset/recenter.
- Add the quality controller in basic form: render scale and a 30 FPS fallback. Log frame statistics in the Lab.
- Add an original type scale and colour tokens. Check readability on the 720p screen in a headset, not only by eye on the phone.
- Use one key-light direction, depth fog, and eased panel motion for open, close, and focus. Tune against a few original reference images.

**Deliverable:** the first usable Spatial Home Stage, mono, no special permissions.

**Exit gate**

- On the Oppo A54, a 10-minute run holds the Phase 1 budget at the Performance profile, or holds a locked 30 FPS with no stutter spikes beyond the agreed limit.
- Text is readable in the intended viewer. Glass looks like layered glass, not a flat grey rectangle.
- Window drag and reset work. No permission prompt appears. No crash in the log.
- Record frame time, memory (PSS), and battery temperature after 10 minutes.

**Do not add yet:** web views, notifications, or system capture. Prove the base first.

### Phase 3 — Stereo and 3DoF VR runtime

**Difficulty:** High. **Requires a phone with a physical gyroscope.** The Oppo A54 can render the stereo test, but it cannot give trustworthy head tracking.

**Work**

- Add stereo split view, eye offset, adjustable IPD, field of view, and viewer profile. Add the lens distortion pass and prove it with a viewer QR profile or manual tuning.
- Build head tracking from gyroscope and accelerometer data. Use timestamped samples and prediction for the next display time. Correct gyro bias. Drift must be visible in the Lab and fixed by recenter.
- Try the open-source Cardboard SDK head tracker as a second implementation behind the same interface. Keep the one that is more stable on the test phone. Do not ship two trackers at once.
- Add a centre reticle and dwell selection. Add a hold-and-turn drag for windows. Add recenter on a gamepad or headset button.
- Add a comfort check: no accidental selection while looking around, stable horizon, smooth recenter, and clear feedback.
- On the Oppo A54, keep mono touch mode. Do not enable a gaze pointer based on a pseudo-gyroscope.

**Deliverable:** a stereo build with recenter, dwell, window movement, and a calibration screen.

**Exit gate**

- On a gyro phone, a 10-minute session keeps the horizon stable and recenter returns the stage to the expected place.
- Dwell selects only the intended window. Head motion of daily range does not cause drift that breaks use before recenter.
- Frame timing and thermal behaviour are recorded in stereo on the gyro phone, and the stereo test is also recorded on the Oppo A54.
- The comfort check is done with a real viewer. If it is not comfortable, the feature is not done.

### Phase 4 — Spatial shell v1

**Difficulty:** High. This turns a demo stage into a small spatial environment.

**Work**

- Window manager for app-owned windows: open, close, focus, move, resize, and remember layout. Use pooled textures and a limit on live panels.
- Home environment polish: layered background, soft lighting, subtle idle motion, original artwork or procedural shapes.
- Launcher and dock: a small set of real ZinisterOS features, honest app handoff shortcuts that open installed apps with standard intents, and share actions that send content to other apps. No fake app previews.
- Keep the legitimate integration paths in [ARCHITECTURE.md](ARCHITECTURE.md#31-real-android-application-integration-all-legitimate-paths) documented and open. Implement the supported ones; do not close the door on real app integration.
- Control centre: brightness and volume controls where Android permits, quality profile, recenter, calm-mode toggle, and a clear "stop VR" action. Use system APIs for brightness and audio; do not fake a system control that does not work.
- Settings and onboarding: viewer profile, quality, time-outs, privacy notes, and device limits.
- Split the code by feature package and keep interfaces stable. Do not create extra Gradle modules unless build time demands it.

**Deliverable:** a usable spatial home with several ZinisterOS windows.

**Exit gate**

- Three panels, one focused, run on the Oppo A54 in the Performance profile without missing the chosen frame target or leaking memory.
- Window states survive a background/foreground cycle.
- A new user can start phone mode, open a panel, move it, open the control centre, and exit without instructions beyond one short card.

### Phase 5 — Notification panel and actions

**Difficulty:** Medium-High. The API is public, but user access, app behaviour, and privacy need careful handling.

**Work**

- Add a `NotificationListenerService` with a clear onboarding screen. Open the system notification-access page. Detect when access is granted or revoked.
- Show a small, readable spatial panel: app icon or label, title, short text, time, and up to two or three exposed actions. Group duplicates. Do not show full sensitive text on the home stage by default.
- Support dismiss and send-action through the notification's own `PendingIntent`. For replies, use `RemoteInput` only when the notification exposes it. Show "reply not supported" otherwise. Never invent a chat UI for another app.
- Add a privacy setting: show notification text, show only "new notification", or hide the panel. Keep notification data in memory only.
- Test with at least SMS, Gmail, Telegram, and WhatsApp on the Oppo A54. Record what each app allows. Do not assume that a button shown in the panel will always work.
- Handle the sideloaded-app case: if Android blocks the switch under restricted settings, show the exact App info steps.

**Deliverable:** a notification panel with honest action support and an onboarding flow.

**Exit gate**

- Incoming notifications appear, update, and disappear in the panel for tested apps.
- Dismiss and exposed actions work where the app allows them. Reply is tested and labelled best effort.
- After access is revoked, the panel is empty and explains how to restore it.
- A privacy review confirms no notification text is written to disk or sent over the network.

**Not in this phase:** reading calls, controlling call audio, or showing a call screen.

### Phase 6 — Cinema and web content

**Difficulty:** High. Video in a texture is known to work on Android, but WebView video into a GL texture needs a real spike.

**Work**

- Add Media3/ExoPlayer for local files chosen with the system document picker. Decode to a `SurfaceTexture`, draw the external texture in a cinema window, and add play/pause, seek, volume, and stop. No file permissions beyond the picker grant.
- Add two or three original cinema environments (for example, dark theatre, night sky, soft studio). Make screen size, distance, and angle adjustable.
- Add a basic audio-focus and headset route check. Audio plays through the phone speaker or Bluetooth. No spatial audio promise.
- **YouTube spike (time-boxed):** test the official IFrame Player API in a WebView. First try a 2D overlay in phone mode. Then try to get that WebView into a GL texture. Check referrer rules, playback, controls, and audio. If the texture path fails or is unstable, ship the official app handoff or a flat overlay only. Do not download streams, remove ads, or block player controls.
- Update the quality controller for video: if decoding plus rendering misses the budget, lower the render scale or the video resolution, not the UI readability.

**Deliverable:** local video in a spatial cinema window, plus one proven YouTube path.

**Exit gate**

- A 720p H.264/AAC local file plays for 20 minutes on the Oppo A54 with acceptable frame pacing and no audio desync.
- Cinema controls work in phone mode and in stereo on a gyro phone.
- The YouTube path is either observed working or clearly rejected in a written spike result. No mixed claim.

### Phase 7 — System-app integration research (gate)

**Difficulty:** Very High. Most of this phase may end in "no". That is a valid result.

**Work**

This gate covers the legitimate Android paths in [ARCHITECTURE.md](ARCHITECTURE.md#31-real-android-application-integration-all-legitimate-paths). App handoff, share, notifications, and web content are implemented features, not research. This phase tests the paths that need a newer OS or are uncertain.

- **Single-app mirror spike:** on an Android 14 QPR2 or later test phone, request a capture session, let the user pick one app, and draw the stream in one spatial window. Test whether the shared app stays live while ZinisterOS is in the foreground. Test pause/resume, screen lock, rotation, and capture stop. Do not use hidden APIs. This feature is not for the Oppo A54 and is off by default.
- **Call notification actions:** test whether the installed WhatsApp version exposes answer and decline actions in its call notification. Test what happens to the foreground when the action is triggered. Record whether ZinisterOS resumes on its own. Do not add a fake in-call UI or attempt to capture call media.
- **Re-check the other paths:** confirm that whole-display capture, system overlay, home-screen role, default dialer role, and accessibility service still have the limits listed in Section 3.1 on the test phones. Do not build them unless the limit changes.
- **Write a decision note:** what works, on which Android version and app version, and what needs system access. Drop any path that needs root or a system signature.

**Deliverable:** one short go/no-go note for mirroring and calls.

**Exit gate:** a clear decision. If the phase produces a reliable feature, it may be added behind a visible experimental label. If not, it stays out of the product.

### Phase 8 — Hardening and release candidate

**Difficulty:** Medium-High.

**Work**

- Run 30-minute and 60-minute thermal soaks in mono and stereo. Record frame drops, battery temperature, and the point where the quality controller steps down.
- Check memory over repeated open/close cycles. Fix leaks in bitmaps, textures, sensor listeners, and notification bindings. Confirm the app releases GPU resources on stop.
- Add crash capture: save the last stack trace and a short device report, then offer a share action after the next launch. No automatic upload.
- Add accessibility basics for setup screens: large touch targets, content descriptions, no colour-only status. In VR, keep text large and contrast high.
- Signing stays deferred unless a real release is planned. Do not add release keys in an earlier phase. When a release is planned, configure persistent signing then, with keys in CI secrets only. Produce the APK, a checksum, install steps, known-limits page, and third-party licence notices.
- Re-test all permission revoke paths: notification access, capture consent, and headset/sensor loss.

**Deliverable:** signed release candidate and release notes.

**Exit gate:** both test phones pass the final checklist, all limits are documented, and no secret or APK is committed.

## 5. Phone-only development and APK workflow

### 5.1 Daily loop

1. **Edit on the phone.** Use the GitHub website, a phone code editor, or Termux with git. Commit and push to a working branch. The repository is the source of truth.
2. **GitHub Actions builds.** A push or a manual run executes unit tests, builds `:app:assembleDebug`, and uploads `zinisteros-debug.apk` as a workflow artifact.
3. **Download and install.** Open the Actions run in the phone browser, download the artifact ZIP, extract it in Files, and tap the APK. Allow installs from that browser or file manager when Android asks. On Android 13+, the first sideload may also need "Allow restricted settings" for special accesses.
4. **Test and report.** The Lab writes a report and a PNG. Use the share sheet to send them to the repository issue tracker or save them. For a crash, full-screen mode is not needed; the next launch should show the saved crash report.
5. **Repeat.** No desktop tool is required at any step.

### 5.2 Planned CI workflow

A single `.github/workflows/android.yml` will run on `push`, `pull_request`, and `workflow_dispatch`:

1. Check out the repository. Pin actions to full commit hashes.
2. Install a JDK version compatible with the pinned Gradle and Android Gradle Plugin. Use a Gradle cache.
3. Run `./gradlew testDebugUnitTest :app:assembleDebug`.
4. Upload `app/build/outputs/apk/debug/*.apk` as an artifact with a 14- or 30-day retention period.
5. Do not create a release artifact or use signing secrets. Phase 1 publishes only a debug APK built with the runner's debug key.

The first run installs the Android SDK components it needs. Later runs use the Gradle cache. Free minutes depend on repository visibility and the current GitHub plan; check the quota before relying on many long runs. This project must not need a paid runner.

### 5.3 Debug signing now, persistent signing later

GitHub-hosted runners are fresh machines. Gradle creates a new debug keystore on each run if none exists. Two APKs with different debug keys cannot update each other, and the phone will show "App not installed".

For the first pipeline:

- Build with the default debug key that the CI runner creates. Do not store any signing credentials.
- When Android refuses an update, uninstall the old build and install the new one. This loses saved settings and is slow, but it is acceptable while the app is early.

Later, when update-in-place installs are needed:

- Generate one debug keystore once and store it as an Actions secret. Decode it into the runner before the build. Reuse it for every debug APK. This is a debug key, not a production key.
- Do not commit a keystore or password. Do not create a release-signing setup until a release is actually planned.

### 5.4 Optional local build in Termux

A local build is possible but not the primary route. Termux needs OpenJDK, an Android SDK, Gradle, and a phone-native `aapt2`. On ARM phones, the normal `aapt2` from Maven is an x86 Linux binary and must be replaced. Builds are memory-hungry and can be killed by Android's background process limits. AndroidIDE's own documentation asks for about 1.5–2 GB of free RAM and at least 4 GB of free storage, which is tight on a 4 GB phone that also runs the system UI.

Use local builds only when CI is unavailable or offline iteration is essential. Use `--no-daemon` and close other apps. Do not make the project depend on community ARM workarounds. CI remains the supported path.

### 5.5 Debugging without a desktop

- **Built in:** Lab reports, frame statistics, crash capture, and PNG export cover most work.
- **Wireless ADB:** Android 11+ supports wireless debugging. Termux can install `android-tools`, pair over Wi-Fi, and run `adb logcat`, `adb install -r`, and `adb shell dumpsys gfxinfo`. This is useful on the Redmi or any Android 11+ phone. The Oppo A54 ships with Android 10/11 depending on variant; do not assume wireless debugging is present.
- **No USB desktop:** the workflow never requires one. If a test needs a desktop-only tool, find a phone-side replacement or drop the test.
- **What CI cannot check:** visual comfort in a headset, real thermal throttling, real sensor drift, and real WhatsApp notification actions. These are manual device checks with recorded evidence.

## 6. Feature reality check on the Oppo A54

Full evidence and budgets are in [HARDWARE.md](HARDWARE.md).

| Feature | Oppo A54 outlook |
|---|---|
| Glass home stage, mono, touch | Realistic. This is the first product target. |
| Stereo test scene | Realistic to render and measure. Comfort and head tracking are not. |
| 3DoF head tracking and gaze selection | Unconfirmed on the stock A54/A54s until the Phase 1 sensor probe. Desk sources list no gyroscope. Needs a gyro phone for VR. |
| Eye tracking, hand tracking, 6DoF | Not feasible. |
| Notifications panel and exposed actions | Realistic with user-granted access. Actions depend on each app. |
| Local cinema video | Realistic at 720p. Test decode plus render together. |
| YouTube in a 3D window | Official embed or handoff only. Live texture rendering unproven. |
| App handoff and share | Feasible with standard Android intents. ZinisterOS leaves the foreground during handoff. |
| Web content in a panel | Feasible in phone mode with WebView. Live WebView-to-texture is unproven. |
| Multiple real apps in windows | Not feasible. |
| Single-app mirror | Not on the A54. Experimental on Android 14 QPR2+ only. |
| WhatsApp call UI in VR | Not feasible. Notification actions are best effort only. |
| Phone-only CI build | Feasible with GitHub Actions. |

## 7. Definition of done for every phase

- Code builds in CI and unit tests pass.
- A debug APK is installed from the artifact on a named phone.
- Exit checks are written down with numbers, not adjectives.
- Known limits appear in the UI or release notes.
- No hidden system API, root step, fake screen, or unlicensed asset is added.
- Any new dependency has a short reason in the commit or decision record.

## 8. Phase 1 start conditions

Phase 0 decisions are approved with adjustments. See [ARCHITECTURE.md](ARCHITECTURE.md#8-decisions-and-approval-status). Phase 1 starts only after the Phase 0 documentation commit is complete.

Confirm at the start of Phase 1:

- The exact Oppo model, chipset, OS build, and sensor list on the physical unit. Verify the gyroscope with Android sensor APIs.
- Which phone has a physical gyroscope for stereo and head-tracking tests, and whether it is available.

Deferred by design: persistent debug signing and release signing. Phase 1 uses only the CI runner's debug key.

## 9. References for the build workflow

- [AndroidIDE getting started and minimum requirements](https://docs.androidide.com/tutorials/get-started.html)
- [Android app signing](https://developer.android.com/studio/publish/app-signing)
- [Termux-based phone build notes from the community](https://github.com/Xtratter/termux-android-build) and [Termux build notes from another project](https://github.com/MBancu/freebuff-termux-setup/blob/main/docs/termux-build.md) — community evidence, not official support.
- [GitHub artifact download action](https://github.com/actions/download-artifact)
- Platform references are shared with [ARCHITECTURE.md](ARCHITECTURE.md#9-references).

