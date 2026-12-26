# ZinisterOS Hardware Compatibility Assessment

**Status:** Desk research only. No sensor, GPU, thermal, or frame-time test has run on the phone yet. Sensor findings are signals to verify on the physical unit, not final facts.
**Date:** 2026-12-26
**Related documents:** [Architecture](ARCHITECTURE.md) · [Roadmap](ROADMAP.md)

## 1. Device identity: confirm the exact model first

The retail names and chipsets in this family differ by region. The reported Helio G35, PowerVR GE8320, 4 GB RAM combination fits the **Oppo A54s** and some **Oppo A54 (CPH2239)** units. Other CPH2239 units use the Helio P35. Both chips use the same IMG GE8320 GPU. The **Oppo A54 5G** is a different phone with a Snapdragon 480, Adreno 619, a 90 Hz screen, and a listed gyroscope. Do not use A54 5G specifications for the low-end target.

| Source | Model | Chip | GPU | Sensors listed | Other |
|---|---|---|---|---|---|
| Oppo India specification page | A54 (CPH2239) | MT6765V/CBA (Helio P35 family) | IMG GE8320 @ 680 MHz | Geomagnetic, light, proximity, accelerometer, gravity. **No gyroscope.** | 4 GB RAM option. |
| Oppo New Zealand specification page | A54s (CPH2273) | MediaTek Helio G35 | IMG GE8320 @ 680 MHz | Geomagnetic, light, proximity, accelerometer, gravity, step counting. **No gyroscope.** | 4 GB + 128 GB. |
| GSMArena | A54 / A54s | Helio P35 / Helio G35 | PowerVR GE8320 | Fingerprint, accelerometer, proximity, compass. **No gyroscope.** | A54: Android 10, ColorOS 7.2. A54s: Android 11, ColorOS 11.1. |
| EE and Vodafone device guides | A54s | Helio G35 | PowerVR GE8320 | Accelerometer: yes. Compass: yes. **Gyroscope: no.** | Android 11. |
| Device Info HW community database | A54 (CPH2239) | MT6765G Helio G35 in the submitted unit | PowerVR Rogue GE8320, GLES 3.2 | Magnetometer present. Gyroscope entry: `oem-pseudo-gyro`. | 4 GB RAM, 1600×720. |
| Oppo Global specification page | A54 5G (CPH2195) | Snapdragon 480 | Adreno 619 @ 650 MHz | Geomagnetic, proximity, light, accelerometer, gravity, **gyroscope**. | 90 Hz screen. Different phone. |

**Conclusion:** every checked source for the A54 and A54s lists **no physical gyroscope**. Some units report a vendor software sensor called `oem-pseudo-gyro`. That is not a hardware gyroscope and is not suitable for VR head tracking. Regional hardware variants can differ, so this desk evidence is not a final verdict for every unit. Phase 1 must read the exact model, SoC, OS build, and sensor list with Android sensor APIs on the actual phone, and classify any gyroscope sensor as physical or vendor pseudo. The user's reported Helio G35 fits an A54s or a G35 revision of CPH2239.

The optional **Redmi Note 13 Pro** is a better VR test candidate. Xiaomi's FAQ and specification pages list a gyroscope for both the 4G and 5G models, and GSMArena agrees. Availability and the exact model still need confirmation. It is not the low-end performance target.

## 2. Main hardware profile

| Part | Reported or documented value | Impact on ZinisterOS |
|---|---|---|
| CPU | MediaTek Helio G35 or Helio P35, 12 nm, 8× ARM Cortex-A53 (4 performance + 4 efficiency cores) | Fine for Kotlin control, Canvas UI, and event handling. Weak for JavaScript-heavy WebView pages, physics, or large CPU-side scene work. |
| GPU | IMG PowerVR GE8320 (Series8XE Rogue), 680 MHz in Oppo's listing | Entry-level. Fill rate and shared memory bandwidth are the limit, not polygon count. |
| GPU APIs | OpenGL ES 3.2 reported on the device and listed by Imagination. Vulkan support claims range from 1.0 to 1.3. | Use GLES 3.0 as the baseline. Probe the real Vulkan and GLES extension list before using anything optional. |
| RAM | 4 GB LPDDR4X, shared with the system and GPU | The app must stay small. ColorOS and system services take a large share. Treat 4 GB as the real ceiling. |
| Display | 6.51–6.52 inch, 1600×720, 20:9, 60 Hz (refresh rate reported by the user; confirm with the probe) | 1.15 megapixels. Each stereo eye gets at most 800×720. Scanout and display latency add to VR motion-to-photon delay. |
| Storage | 64 GB or 128 GB eMMC | Enough for the APK, logs, and a few test videos. Keep the app and assets small. |
| Sensors | Accelerometer, geomagnetic compass, light, proximity, gravity. No physical gyroscope listed by sources. Verify on the actual unit. | Touch mode works. Gaze and reliable head tracking depend on the Phase 1 sensor probe. |
| OS | Android 10/ColorOS 7.2 on A54; Android 11/ColorOS 11.1 on A54s, depending on variant and updates | No Android 14 app-screen-sharing picker. Background and special-access rules vary by ColorOS build. |
| Battery and thermals | 5000 mAh, 18 W charging, no active cooling | Sustained stereo rendering in a closed headset will warm the phone. Expect throttling until measured. |
| Audio | Phone speaker, 3.5 mm jack, Bluetooth | Use headphones for private audio. No spatial-audio hardware. |

Imagination lists the GE8320 at 4 pixels per clock, 64 FP32 operations per clock, and 128 FP16 operations per clock. At 680 MHz these are theoretical peaks of about 2.72 billion pixels per second and 43.5 GFLOPS FP32. Real scenes are limited by shared 32-bit memory bandwidth, blending, texture reads, and driver overhead. Do not use peak numbers to promise frame rates.

## 3. The gyroscope problem

This is the largest hardware risk in the project.

**Verify first.** This section records desk evidence and the expected result. It does not settle the question for the user's phone. Regional variants of a phone can have different sensor sets. Phase 1 reads `SensorManager` on the physical unit, lists every sensor with name, vendor, and version, and checks whether `TYPE_GYROSCOPE` is a physical gyroscope or a vendor pseudo sensor. Use the probe result, not the model name.

A Cardboard-style head tracker takes accelerometer and gyroscope samples and fuses them into an orientation. The gyroscope measures fast rotation. The accelerometer corrects tilt using gravity. Without the gyroscope, yaw cannot be tracked with low latency. A magnetometer can give a slow compass heading, but it is noisy and disturbed by nearby metal, speakers, and electronics. It cannot replace a gyro for looking around.

What this means on the Oppo A54:

- The stereo image can be drawn. It can even be moved by a timer or gamepad. It is not a responsive VR view.
- A gaze pointer, dwell selection, head-locked menus, and natural window placement cannot work reliably.
- The so-called `oem-pseudo-gyro` may be derived from other sensors or may be a stub. Using it would give unpredictable drift and lag. Do not use it for VR.
- Phone-in-hand mode with touch is honest and useful on this phone. It is not the full spatial-computer experience, but it is a real product surface.

What this means for the project:

- Keep the Oppo A54 as the **performance floor** and **phone-mode test device** until the Phase 1 probe says otherwise.
- If the probe finds a physical gyroscope on the user's unit, run the stereo and tracking tests on it too.
- Otherwise, use a gyro-capable phone for stereo, 3DoF tracking, recenter, and comfort tests. The Redmi Note 13 Pro is a likely candidate.
- If no gyro phone is available, keep head tracking out of the near-term scope. Do not fake it with a pseudo sensor.

## 4. Display, viewer, and comfort limits

- The 1600×720 screen has about 270 pixels per inch. Inside a viewer, pixels and screen-door gaps will be visible. Small text will be hard to read. Use large type, high contrast, and fewer controls.
- A 20:9 phone is tall and narrow compared with older 16:9 Cardboard phones. The viewer must fit a 6.5-inch phone. In landscape, each eye gets an 800×720 half. Lens placement and IPD must match the viewer.
- The field of view depends on the lenses and the phone's display size. There is no standard value. The viewer profile must expose IPD, field of view, and lens distortion, or accept a QR profile.
- A 60 Hz LCD has a 16.67 ms frame interval and adds scanout delay. There is no asynchronous reprojection guarantee on a generic phone. Motion-to-photon latency may be high enough to cause discomfort even when the frame rate is stable. Measure it if possible with a high-speed camera; otherwise treat comfort reports as the gate.
- Some viewers have a conductive foam button that touches the screen. Whether it fits this phone is unknown. A Bluetooth gamepad is the dependable fallback.
- No eye tracking, hand tracking, or camera pass-through is possible with this hardware. The rear cameras face away from the user; the front camera faces the face at very short range and has no infrared illumination.

## 5. GPU and rendering capability

- **Supported:** OpenGL ES 3.2, ETC2 and ASTC textures, and normal GLES 3.0 shader features. The engine starts at GLES 3.0 and checks optional features at runtime.
- **Likely limits:** Fill rate, blend cost, texture bandwidth, and many full-screen passes. The GPU shares memory with the CPU. Keep the default frame to an opaque background pass, one glass/content layer per window, and one lens pass in stereo.
- **Do not assume:** support for multiview, GPU timer queries, ASTC on every unit, or reliable Vulkan. Probe each one. A missing extension must only disable an optional path, never crash the app.
- **Glass:** avoid screen-space blur and refraction. They need extra full-screen samples and copies. Use tint, rim light, Fresnel, grain, contact shadow, and a baked reflection strip instead. This is the visual identity. Keep it on every quality profile and cut sampling cost, not the look. See [ARCHITECTURE.md](ARCHITECTURE.md#46-rendering-design).
- **Text:** render Canvas content to a texture only when it changes. Do not redraw static text every frame. Do not allocate bitmaps in the frame loop.
- **Vulkan:** the chip family has Vulkan support, but budget PowerVR drivers and the extra engine code make it a poor first choice. Revisit only if GLES driver overhead is measured as the bottleneck.

## 6. Memory, storage, and thermal pressure

- The app cannot use the whole 4 GB. ColorOS, the launcher, and system services remain resident. Set an initial goal of **300 MB PSS** for the app in a normal scene. PSS is a shared-memory-weighted measure of one process's RAM use. Treat it as a budget to validate, not a measured value.
- Limit live content textures. A 1024×1024 RGBA texture is 4 MB before mipmaps. A few pooled textures at 512–1024 px are enough for panels.
- Keep encoded assets small. Use ETC2 for any environment textures. Avoid large HDRIs, glTF packs, and long uncompressed audio.
- Helio G35 is a 12 nm budget chip with no vapour chamber. A closed headset traps heat. Expect the phone to throttle in a long stereo session. The quality controller must step down on frame time and thermal status. Do not lock 60 FPS at the cost of a hot phone and unstable pacing.
- Charging while playing adds heat. Warn about it in the comfort notes, and do not treat a plugged-in benchmark as the normal thermal case.

## 7. Android API availability on this phone

| API or feature | Stock A54/A54s outlook | Notes |
|---|---|---|
| OpenGL ES 3.0+ and `SurfaceView` | Available | Vulkan optional and not assumed. |
| `SensorManager` accelerometer and compass | Available | No physical gyroscope listed. Verify `TYPE_GYROSCOPE` on the unit. |
| NotificationListenerService | Should work with user-granted access | Verify binding on ColorOS. Do not assume that special access survives updates. |
| MediaProjection whole-display capture | Available after user consent | Not useful for a live third-party window inside ZinisterOS. |
| Android 14 per-app screen sharing | Not available | Android 10/11 software. |
| Media3 local video decode | Expected to work | Start at 720p H.264/AAC. Test decode plus GL render together. |
| Android WebView | Available | Rendering YouTube live into a GL texture is unproven. |
| Wireless ADB | Not guaranteed | Android 11+ only. A54s may have it; older A54 software may not. Use in-app diagnostics. |
| Android 15 OTP redaction for untrusted listeners | Not on this OS | Must still be handled on newer phones. |
| Background service limits | ColorOS-specific | Test notification binding and thermal behaviour on the exact build. |

## 8. Feature feasibility on the Oppo A54

| Feature | Practical on the A54? | Reason |
|---|---|---|
| Dark glass home stage in mono | **Yes, target** | App-owned GLES content. Touch works. This is the first product target. |
| Stereo test scene | **Yes, for rendering tests** | The screen splits into two 800×720 eyes. Measure fill rate and heat. |
| Comfortable stereo VR with head look | **Unconfirmed; desk sources say no** | No physical gyroscope listed. A pseudo sensor is not usable for tracking. Verify on the physical unit in Phase 1. |
| Gaze pointer and dwell selection | **Unconfirmed; desk sources say no** | Depends on reliable head orientation. Verify the gyroscope first. |
| Touch look and window drag in phone mode | **Yes** | Normal touch input. |
| Gamepad/headset-button input in stereo | **Possible** | Bluetooth gamepad if available. No gaze. Button fit in the viewer is unknown. |
| Eye, hand, or 6DoF position tracking | **No** | No suitable sensors. Not possible with this phone alone. |
| Notification panel | **Yes, with user grant** | NLS is supported. Test each app's actions on ColorOS. |
| Notification reply and call actions | **Best effort** | Only if the posting app exposes a working action. No call UI. |
| Local cinema video | **Likely yes at 720p** | Hardware decode plus one textured screen. Must be tested with rendering running. |
| YouTube in a floating window | **Unproven** | Official embed or handoff only. Live WebView texture is a Phase 6 spike. |
| Multiple real apps in windows | **No** | No public API. Android 14 app sharing is absent. |
| Single-app mirror | **No on this phone** | Needs Android 14 QPR2+ and a working app picker. |
| WhatsApp call UI in VR | **No** | Notification action at most. It may open the full-screen WhatsApp app. |
| Phone-only CI build and install | **Yes** | GitHub Actions plus in-app reports. |
| Local Termux build | **Not recommended as the main path** | 4 GB RAM, ARM `aapt2`, memory and heat limits. |

## 9. Performance budgets

These are starting budgets for Phase 1 and 2. They are **not measured results**. Change them only with device evidence.

The display gives 60 frames per second at 16.67 ms per frame. Leave headroom for Android, sensor work, and thermal variation. Performance work must not remove the visual identity. When a budget is tight, lower render scale and background detail first. Keep the glass tint, rim, depth, typography, and eased motion in every profile.

| Budget | 60 FPS target | 30 FPS fallback |
|---|---|---|
| 95th-percentile frame time | ≤ 16.7 ms | ≤ 33.3 ms |
| App CPU work per frame (main and render threads) | ≤ 4 ms | ≤ 8 ms |
| GPU work if timing is available | ≤ 10–11 ms | ≤ 24 ms |
| Missed-vsync frames in a 60-second run | ≤ 5% after warm-up | ≤ 5% |
| Overdraw in Performance profile | ≤ 3 full-screen-equivalent passes | Same |
| Live panels | 2 safe, 3 hard cap | 2 |
| Per-eye stereo render scale | 0.55–0.65 | 0.50 |
| Total app PSS after 10 minutes | ≤ 300 MB goal | Same |
| Graphics memory goal | ≤ 150 MB | Same |
| Cold start to first interactive frame | ≤ 3 seconds goal | Same |
| 10-minute run | No crash, no lost GL context | Same |
| 20-minute thermal run | ≥ 90% of target frames after warm-up at Performance, or a clean step-down | Same |
| APK size | ≤ 15 MB before native libraries; ≤ 25 MB per ABI if native tracking is added | Same |

The 60% stereo render scale example is 480×432 per eye, upscaled by the lens pass to 800×720 per eye. Total pixels rendered to offscreen eye buffers are about 0.41 megapixels. The final lens pass writes about 1.15 megapixels. This is why the lens pass must be one cheap sample, not a chain of effects.

**How to measure**

- Use monotonic frame timestamps on the render thread, `Choreographer` vsync data where useful, and EGL swap timing. Compute average, 95th percentile, and missed-vsync count in the app.
- Add GPU timer queries only if the GLES driver exposes a working timer-query extension. Do not block the pipeline to time the GPU in normal runs.
- Read PSS from `Debug.MemoryInfo` or `ActivityManager`. Read graphics memory separately when the OS reports it.
- Record battery temperature and `PowerManager.getCurrentThermalStatus()` before, during, and after the run. Note whether the phone is charging.
- Store the phone model, OS build, thermal status, render scale, and frame statistics with every result. A result without these details is not usable evidence.

## 10. Phase 1 probe checklist

Copy these fields into the Lab report:

1. `Build.MANUFACTURER`, `Build.MODEL`, `Build.DEVICE`, Android release, SDK level, security patch, ColorOS version.
2. CPU ABI list, core count, and GPU renderer string.
3. GLES version, GLSL version, EGL vendor/version, and the full extension list.
4. Supported `Display.Mode` values and the active refresh rate.
5. Total RAM, available RAM, app heap limit, and internal storage free space.
6. Every sensor the OS exposes on this unit: type, name, vendor, version, maximum range, resolution, and minimum delay. Then a 5-second live sample. Explicitly classify `TYPE_GYROSCOPE` as physical or vendor pseudo. Do not assume that regional variants share the same sensors.
7. Whether `SensorManager.getDefaultSensor(TYPE_GYROSCOPE)` is null. If not null, show its name and vendor and whether readings look like real rotation. Compare the live values with a physical turn of the phone.
8. Results of the four render scenes in [ROADMAP.md](ROADMAP.md#4-phase-details).
9. Battery temperature, thermal status, and charging state at start and end.
10. Whether notification access can be granted on this build, and whether the listener binds (do this in Phase 5, not Phase 1, unless a quick check is needed).
11. Whether wireless debugging is present in Developer options (for the debugging workflow).

## 11. Risks and mitigations

| Risk | Likelihood on the A54 | Effect | Mitigation |
|---|---|---|---|
| No physical gyroscope | High from desk sources; verify on the unit | No real head tracking or gaze on the main phone | Phone-mode first. Verify the actual unit with Android sensor APIs in Phase 1. Use a gyro phone for VR if the probe finds no physical gyroscope. |
| Stereo rendering misses 60 FPS | Medium to high | Motion discomfort, lower quality | Start at 0.6 per-eye scale, no MSAA, no blur. Step down to 30 FPS cleanly. |
| Thermal throttling in a headset | High in long stereo sessions | Uneven pacing and heat | 20–60 minute soaks. Thermal-aware quality profile. Warn about charging while playing. |
| 720p text is hard to read | Medium | Poor usability | Large type, fewer small controls, focus zoom, viewer calibration. Test in the real viewer. |
| Viewer does not fit a 6.5-inch 20:9 phone | Medium | Cannot test VR or unsafe fit | Choose a viewer that explicitly fits the phone. Use a gamepad if the viewer button does not reach the screen. |
| ColorOS kills or blocks a special service | Medium | Notifications stop | Test on the exact build. Provide clear re-enable steps. Do not use hidden API workarounds. |
| Real app windows cannot be delivered | Certain for multiple apps | Product promise gap | Set scope now: own windows, handoff, notifications. |
| Long-term drift after recenter | Medium on gyro phone | Windows move from where the user left them | Fast recenter, clear drift indicator, optional auto-recenter on idle. |
| Phone-only debug loop is slow | Medium | Slow progress | Built-in reports, debug APK pipeline first, optional wireless ADB on supported phones. Add persistent signing only when update-in-place installs are needed. |

## 12. What must be confirmed before or during Phase 1

- Exact retail model, model number, chipset, Android version, and ColorOS build on the test phone.
- Whether a physical gyroscope is present in `SensorManager` on that exact unit. Regional variants can differ. Read the sensor list with Android APIs; do not rely on the model name. Do not accept a vendor pseudo sensor as a physical gyroscope.
- Which phone will be the stereo and head-tracking test device, and whether it is available.
- Which phone VR viewer is available: model, supported phone sizes, IPD range, and whether it has a QR profile or a working button.
- Whether the 60 Hz refresh rate and 4 GB RAM match the actual unit.

## 13. References

Device specifications and sensor evidence:

- [Oppo A54 specifications, Oppo India](https://www.oppo.com/in/smartphones/series-a/a54/specs) — chip, GPU, RAM, and sensor list.
- [Oppo A54s specifications, Oppo New Zealand](https://www.oppo.com/nz/smartphones/series-a/a54s/specs) — Helio G35, GE8320, sensor list.
- [Oppo A54 5G specifications, Oppo Global](https://www.oppo.com/en/smartphones/series-a/a54-5g/specs) — different phone, includes gyroscope and 90 Hz display.
- [GSMArena: Oppo A54](https://www.gsmarena.com/oppo_a54-10818.php) and [Oppo A54s](https://www.gsmarena.com/oppo_a54s-11144.php) — OS versions, display, chip, and sensors.
- [EE device guide: Oppo A54s](https://deviceguides.ee.co.uk/oppo/a54s-android-11-0/specifications) and [Vodafone device guide: Oppo A54s](https://deviceguides.vodafone.co.uk/oppo/a54s-android-11-0/specifications) — explicit "Gyroscope: No".
- [Device Info HW: CPH2239](https://deviceinfohw.ru/devices/item.php?item=87193) — community hardware report with `oem-pseudo-gyro`, MT6765G, and GLES version.
- [Xiaomi Redmi Note 13 Pro FAQ](https://www.mi.com/global/support/faq/details/KA-91489), [Redmi Note 13 Pro 5G FAQ](https://www.mi.com/global/support/faq/details/KA-90694), and [Redmi Note 13 Pro 5G specifications](https://www.mi.com/global/product/redmi-note-13-pro-5g/specs) — gyroscope listed for the optional test phone.

GPU, tracking, and platform:

- [Imagination IMG GE8320 product page](https://www.imaginationtech.com/product/ge8320) and [Khronos OpenGL ES conformant products](https://www.khronos.org/conformance/adopters/conformant-products/opengles) — GPU features and GLES 3.2 listing.
- [OpenGL ES on Android](https://developer.android.com/develop/ui/views/graphics/opengl/about-opengl) — version and feature rules.
- [Cardboard head tracker](https://developers.google.com/cardboard/reference/c/group/head-tracker) — accelerometer and gyroscope fusion.
- [Android media projection](https://developer.android.com/media/grow/media-projection) and [Android 14 app screen sharing](https://developer.android.com/about/versions/14/features/app-screen-sharing) — capture limits.
- [Android notification listener](https://developer.android.com/reference/android/service/notification/NotificationListenerService) and [Android 15 behavior changes](https://developer.android.com/about/versions/15/behavior-changes-all) — notification access and OTP redaction.

