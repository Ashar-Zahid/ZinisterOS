# ZinisterOS Architecture

**Status:** Phase 0 approved with adjustments (2026-12-26). No application code exists yet. Nothing in this document has been tested on a device.
**Date:** 2026-12-26
**Related documents:** [Roadmap](ROADMAP.md) · [Hardware assessment](HARDWARE.md)

## 1. Decision in one page

ZinisterOS is an Android app that draws its own spatial environment. It is not a modified Android system and not a system launcher. It can look like an operating system while it runs. It cannot take over Android system UI or other apps without system privileges.

**Recommended stack**

| Layer | Choice | Reason |
|---|---|---|
| Language and app framework | Kotlin with the Android SDK. Standard Android Views for setup screens. | One codebase. Small APK. Good tooling on GitHub Actions. |
| 3D and 2D spatial rendering | Our own OpenGL ES 3.0+ renderer with EGL on a `SurfaceView`. | Direct control of stereo, glass, text and frame pacing. No native library at first. |
| Spatial logic | Pure Kotlin module. No `android.*` imports. | Easy unit tests on CI. Same logic for phone mode and VR mode. |
| Window text and controls | Draw Android `Canvas` content into a bitmap, upload it as a texture on change. | Sharp text. Low GPU cost. No WebView needed for normal panels. |
| VR head tracking | Android sensors with a gyroscope-capable phone. Cardboard SDK may be added for head tracking or lens profiles if the Phase 1 test shows it is better. | Head tracking needs a physical gyroscope. Desk sources list none for the Oppo A54, but regional variants can differ. Phase 1 verifies the actual unit with Android sensor APIs. |
| Video | AndroidX Media3 / ExoPlayer, added in Phase 6. | Hardware video decode into a texture. |
| YouTube | Official IFrame embed or handoff to the YouTube app. | No stream extraction. No invented API. |
| Build and delivery | GitHub Actions for debug APKs. Optional local Termux build. | Works from a phone. No desktop required. |

**Not chosen for v1:** Unity, Filament, Vulkan-first, or a WebView-first app. Section 2 gives the reasons.

**Product boundary**

- ZinisterOS can show its own panels, text, controls, local video, and supported web content in its spatial windows.
- ZinisterOS cannot put multiple installed third-party apps into separate live 3D windows on a stock Oppo A54. Android has no public API for that today. This is a platform limit, not a permanent design choice. We keep all legitimate integration paths open and implement the ones Android supports: app handoff, share, notification interactions, web content, and screen capture. Section 3.1 lists them.
- One user-consented single-app mirror window may be possible on newer Android 14+ devices. It is experimental and not available on the Oppo A54's Android 10/11 software.
- ZinisterOS cannot take over WhatsApp's call screen or call media. Notification actions are the only limited integration path.
- Head tracking needs a real gyroscope. Desk sources for the Oppo A54 and A54s list no gyroscope. Regional variants can differ, so Phase 1 reads `SensorManager` on the physical unit and classifies every gyroscope sensor as physical or vendor pseudo. Until then, A54 head tracking is unconfirmed. See [HARDWARE.md](HARDWARE.md).

## 2. Technology evaluation

The main limits are a 60 Hz 720p screen, a PowerVR GE8320 GPU, 4 GB RAM, and a workflow that must work from a phone. The renderer must be small, predictable, and easy to tune on device.

| Option | What it gives | Cost and risk | Verdict |
|---|---|---|---|
| **Kotlin + Android SDK + own OpenGL ES 3.0+ renderer** | Full control of stereo, draw order, glass shaders, text textures, and frame timing. No native code in early phases. Small APK. | We must write and test the renderer and sensor code. We must avoid allocations in the frame loop. | **Chosen for v1.** |
| Kotlin + Vulkan | Lower driver overhead is possible. Modern API. | Much more code: command buffers, pipelines, memory barriers. Driver quality on budget PowerVR devices varies. It does not remove the main cost: pixel fill and memory bandwidth. | Not for v1. Revisit only if profiling proves the GLES driver overhead is the limit. |
| Filament | Google's physically based renderer. Good lighting, materials, shadows, and glTF support. | Adds native libraries and build tools. It still does not give us stereo, lens distortion, or the window system. This scene is mostly flat glass panels and a simple background. | Not for v1. Revisit only if the product needs many complex 3D assets. |
| Unity | Mature VR tools and asset pipeline. | Needs a desktop editor and a Unity account. Large runtime and APK. Heavy for 4 GB RAM. Hard to build and debug from a phone. | Rejected. It conflicts with the phone-only rule and the low-end target. |
| Web / WebView / WebXR / Three.js | Fast UI work. Shared web skills. | WebView adds latency and memory. Immersive WebXR is not reliable in an Android WebView. Access to Android notifications, sensors, and screen capture is weak or missing. Stereo control is poor. | Rejected as the core. WebView may host optional web content later. |

**OpenGL ES version:** start with GLES 3.0 features. The Oppo A54 GPU reports GLES 3.2, but an app must not depend on optional extensions. Check features at runtime and use them only when present. GLES 3.0 is available on the target and gives us ETC2 textures, multiple render targets if needed, and a stable shader language.

**Why not Filament, in one line:** Filament is built for realistic lighting of complex 3D models. ZinisterOS v1 needs a small, custom glass-and-text compositor. The native size and build complexity are not justified yet.

## 3. Android platform limits

This section separates what Android allows from what it does not allow. The classes below are used through the rest of the documents.

- **Class A — normal app:** works with normal install permissions and app-owned content.
- **Class B — user grant or consent:** works after the user enables a special access or approves a capture prompt.
- **Class C — role, privileged, or system:** needs a user-granted role, device-owner status, root, or a system signature. Not a normal sideloaded app.
- **Class D — impractical or unavailable on the Oppo A54:** the hardware or OS build cannot provide it.

| Capability | Class | What to know |
|---|---|---|
| Own 3D scene, glass windows, stereo rendering, local video | A | Fully under our control. Performance is the only question. |
| 3DoF head tracking (rotation only) | A on a phone with a real gyroscope; unconfirmed on the Oppo A54 until the Phase 1 sensor probe | Uses `SensorManager`. Needs a physical gyroscope and sensor fusion. Desk sources list none for the A54; verify the actual unit. |
| Gaze pointer and dwell selection | A only when head tracking works | A head ray plus a dwell timer. No eye tracking. |
| Eye tracking, hand tracking, 6DoF position tracking | D | No suitable sensors on the Oppo A54. No practical phone-only replacement. |
| Read notifications and show them in a spatial panel | B | Needs user-granted notification access for a `NotificationListenerService`. |
| Dismiss or trigger notification actions | B | Only actions the posting app exposes. Reply is best effort and depends on the app. |
| Multiple real installed apps in separate live windows | D on stock devices; C only with system access | No public API to embed other apps' task surfaces. Screen capture cannot provide several sessions. |
| One mirrored app window | B, experimental, Android 14 QPR2 or later | User chooses one app in the capture picker. Not available on the Oppo A54. |
| Replace the home screen | C (user-granted role) | Possible with the Home role, but it replaces the launcher only. It does not give system-level control. |
| Show carrier call UI as the default dialer | C (user-granted role) | Needs a full dialer app and `InCallService`. Covers calls routed through Android Telecom. |
| Control a WhatsApp call or show its call UI | D; notification action is B, best effort | No public API to capture or rebuild WhatsApp's call screen. |
| YouTube playback inside a 3D window | A for official embed or app handoff; spatial texture path unproven | Official IFrame embed needs a proper WebView setup. Rendering live WebView video into a GL texture needs a Phase 6 spike. |
| Change system UI or draw over other apps | C / B (`SYSTEM_ALERT_WINDOW` only for overlays) | An overlay is not an embedded spatial window. Not part of the core design. |
| App handoff, share, and deep links | A | Open an installed app or send content with standard intents. Reliable. ZinisterOS goes to the background during handoff. |
| App widget hosting | C, normally system launcher only | Needs a system grant. Not a path to live app windows. |
| Accessibility service reading other apps | B (user grant) | Can read screen text and click controls. No pixels, no window. High privacy risk. Not used. |

### 3.1 Real Android application integration: all legitimate paths

We do not permanently abandon real app integration. This section lists every legitimate path a normal Android app can use. Each path is classed and its real limit is stated. A path is implemented only after a device test passes.

| Approach | Class | What it gives | Implement in ZinisterOS | Real limits |
|---|---|---|---|---|
| App handoff (explicit intent, launch intent, deep link) | A | Opens an installed app in full screen. | Planned for Phase 4. Dock items and launcher entries open the real app through standard Android intents. Stage state is saved and restored on return. | ZinisterOS leaves the foreground. The other app's UI is not inside the spatial scene. |
| Share and content handoff (`ACTION_SEND`, `ACTION_VIEW`, system share sheet) | A | Sends text, links, or files to another app, or receives them. | Planned. Share a link, note, or media item from a ZinisterOS window to an installed app. Accept shared text or media into a ZinisterOS panel. | One-way handoff. No live surface. |
| Document picker (`ACTION_OPEN_DOCUMENT`, `ACTION_CREATE_DOCUMENT`) | A | Lets the user pick local files with a temporary grant. | Planned for Phase 6. | Access lasts for the grant only. No broad storage permission. |
| Web content inside ZinisterOS (`WebView`, AndroidX Custom Tabs) | A | Web apps, web pages, and official embeds such as the YouTube IFrame player. | Planned for Phase 6. WebView panel in phone mode and a 2D overlay path. Live WebView-to-texture is a timed spike. | Only web content, not native app UIs. Some sites block embedding. |
| Notification interaction (`NotificationListenerService`) | B, user grant | Read active notifications, dismiss them, fire exposed actions, reply where the app offers `RemoteInput`. | Planned for Phase 5. Spatial notification panel with best-effort actions. | Only actions the posting app exposes. Reply depends on the app. Android 15+ redacts one-time codes for untrusted listeners. Not a call UI. |
| Whole-display screen capture (`MediaProjection`) | B, fresh consent each session | Live stream of the display into a texture. | Supported path, but not useful as a live third-party window on the same screen. | One virtual display per session. While ZinisterOS is on screen, capture shows ZinisterOS. |
| Single-app screen capture (Android 14 QPR2+ app picker) | B, OS-dependent | The user picks one app. That app's window streams while ZinisterOS stays in the foreground. | Experimental spike in Phase 7, off by default, Android 14 QPR2+ test phone only. | Not available on the Oppo A54's Android 10/11 software. One app per session. Requires fresh consent. |
| System overlay (`SYSTEM_ALERT_WINDOW`) | B, user grant | Draws our own content over other apps. | Not planned. | Draws our content over other apps. It does not embed their windows in ZinisterOS, and it is not a spatial surface. |
| Home-screen role (default launcher) | C, user-granted role | Replaces the home screen and can host app widgets and shortcuts. | Not planned. | Changes only the launcher. No system control, no task embedding. Widget hosting needs a system grant not available to a normal non-launcher app. |
| Default dialer role (`InCallService`) | C, user-granted role | Shows and controls calls routed through Android Telecom. | Not planned. | Needs a full dialer app. Does not cover apps that do not use Telecom. Not a path to WhatsApp's call UI. |
| Accessibility service | B, user grant in settings | Reads on-screen text and clicks controls in other apps. | Not used in v1. | No pixels, no live window. High privacy risk and fragile across app updates. |
| Embedded task surfaces (hidden task-view APIs, private displays) | C, system or root | Could host another app's task surface inside our process. | Not allowed. | Hidden APIs. Breaks the normal-APK rule. Also breaks the phone-only, free workflow. |
| Device-owner or privileged system build | C | Broad control, private displays, policy. | Not designed around. | Not a normal sideloaded app. Would be a separate project. |
| Our own picture-in-picture or split screen | A | User can watch our app in a small system window. | Optional later. | Does not place another app inside ZinisterOS. |

**Answer for multiple real apps:** not possible for several apps on a stock device, and not available at all on the Oppo A54. Android lets an app draw its own views and surfaces. It does not let an ordinary app take another app's live task window and draw it as a texture inside its own 3D scene. The hidden APIs that might do this need system-level access. A normal APK cannot use them.

**Consequences of the capture rules:**

- Starting with apps that target Android 14, the app must declare a foreground service with the `mediaProjection` type and the `FOREGROUND_SERVICE_MEDIA_PROJECTION` permission.
- The user must approve each capture session. The app cannot reuse one consent intent for later sessions.
- One `MediaProjection` can create only one virtual display. A new capture session stops an earlier one.
- Android 14 QPR2 introduced the app picker for sharing one app window instead of the whole display. It is not available on every Android 14 build, and it is absent on the Oppo A54's Android 10/11 software.

**What each phone can do:**

1. **Oppo A54:** only whole-display capture is available. While ZinisterOS runs, the display contains ZinisterOS. Capturing it would show ZinisterOS again, not a live window of another app. If the user switches to another app, ZinisterOS is no longer visible. App handoff, share, notification actions, and web content are the real integration paths here.
2. **Newer Android 14+ phones:** one user-selected app may be shared. A single mirror window is a reasonable research spike. It is not a core feature. Multiple real app windows are not supported.
3. **Privileged builds:** root or a system-signed app might host tasks on a private display. That would break the normal-APK rule and the phone-only, free workflow. Do not design around it.

**What we implement now, and what stays open**

- App-owned spatial windows. These contain our own Canvas UI, controls, and text.
- In-app web content where it makes sense. A browser-like window can use our own `WebView` inside a supported container, but live WebView video into a 3D texture is not yet proven.
- App handoff and share. A dock item opens the real installed app with an Android intent. ZinisterOS pauses or leaves the foreground. This is honest and reliable.
- Notification cards with actions. This covers quick replies and some call actions, where the posting app allows it.
- Optional single-app mirror on Android 14+ only, behind an experimental flag and a device test.
- The other rows in the table stay documented and open. If a future Android version adds a supported API, we can add it then.

We will not show fake app windows, static screenshots labeled as live apps, or mock call screens that pretend to be WhatsApp.

### 3.2 Notifications

`NotificationListenerService` is the supported API. The user grants notification access in system settings; the app cannot show a normal runtime permission dialog for it.

After the grant, the service can read active notifications, titles, text, and exposed actions. It can dismiss notifications, snooze them, and send an exposed action's `PendingIntent`. Sending a reply needs a `RemoteInput` result, and the posting app may reject or ignore it. Test every target app.

Limits to record in the UI and product promises:

- The user can revoke access at any time. The panel must handle an empty or disconnected state.
- System UI still shows its own notifications. ZinisterOS adds a spatial view; it does not replace the notification shade.
- Android 15 and later redact one-time-code content from untrusted listeners. Other sensitive notifications can also be limited.
- Sideloaded apps may need "Allow restricted settings" in App info before the notification-access switch can be turned on.
- On an Android 10 device, notification listeners cannot get access on low-RAM devices. The 4 GB Oppo A54 is not low-RAM, but the probe must still verify the service binds.

### 3.3 Calls and WhatsApp

Android Telecom has supported call APIs, but they do not give ZinisterOS control of WhatsApp:

- A default dialer app can use `InCallService` to show and control calls that Telecom routes to it. It must become the user's chosen dialer and implement a full dialing and in-call UI.
- A calling app such as WhatsApp must register its calls through `ConnectionService` or the newer Telecom APIs for them to appear in Telecom. ZinisterOS cannot force another app to do that.
- Android has a companion `InCallService` path for wearable companion apps. It needs an associated wearable device and is not a general way to read calls on the same phone.
- Notification access can see a WhatsApp call notification and may let us trigger an "Answer" or "Decline" action if WhatsApp exposes it. Answering usually opens WhatsApp's call screen. That can push ZinisterOS to the background. Audio may continue through the speaker or a Bluetooth headset, but the spatial call UI is gone.

**Promise:** we will test notification actions for the WhatsApp version installed on the phone. We will not claim a spatial call experience, call recording, call overlay, or control of WhatsApp's call media.

### 3.4 Head tracking and input

A phone without external hardware can provide **3DoF orientation** at best: pitch, yaw, and roll. A gyroscope gives fast rotation. An accelerometer gives gravity and corrects tilt. A magnetometer can help yaw, but it is slow and easy to disturb. Sensor fusion combines them with prediction and drift correction.

- **No 6DoF position tracking.** Accelerometer double integration drifts too fast to track head movement. Without cameras or external base stations, the view is rotation-only.
- **No eye tracking.** The phone has no eye-tracking camera or infrared lights. The front camera faces the face at very short range and cannot give reliable gaze.
- **No hand tracking.** The rear cameras face away from the user inside a headset. There is no depth sensor.
- **Head tracking needs a real gyroscope.** A vendor "pseudo-gyroscope" is not a substitute. Desk sources list no gyroscope for the Oppo A54 and A54s, but regional variants can differ. Phase 1 checks `SensorManager` on the physical phone and records each sensor's name, vendor, version, and live data, and whether `TYPE_GYROSCOPE` is a physical or vendor pseudo sensor. Until that report exists, treat A54 head tracking as unconfirmed, not settled. See [HARDWARE.md](HARDWARE.md).
- **Recenter** resets the forward direction. It cannot remove long-term drift fully. A periodic recenter action is required.
- **Input on the Oppo A54:** touch in phone-in-hand mode, or a Bluetooth gamepad/headset button in stereo mode. True gaze-and-dwell needs a gyro-capable phone.

## 4. Proposed architecture

### 4.1 System context

```text
                         +-----------------------------+
                         |  :app                       |
  Touch / gamepad  --->  |  Home, windows, settings,   |  ---> Setup screens (Android Views)
  Sensor events    --->  |  notifications, media       |
                         +--------------+--------------+
                                        | builds a frame snapshot
                                        v
  :platform  ------------------->  :engine:gl  ------------------->  SurfaceView / display
  sensors, power, notifications,    EGL, GLES passes, texture pool,
  projection, media bridges         stereo, lens distortion
                                        ^
                                        | math, scene and window models
                                   :core:spatial
```

`:app` is the only module that knows about all features. `:engine:gl` knows how to draw. `:platform` knows Android system services. `:core:spatial` contains pure logic and has no Android imports.

### 4.2 Modules

| Module | Type | Responsibility | Allowed dependencies |
|---|---|---|---|
| `:app` | Android app | Entry activity, composition root, features, permissions, navigation between 2D setup and spatial mode. | `:engine:gl`, `:platform`, `:core:spatial`, AndroidX Core/Activity, Media3 later. |
| `:core:spatial` | Kotlin JVM library | Vector and quaternion math, scene nodes, window layout, ray hit tests, dwell state, quality state. | Kotlin stdlib only. |
| `:engine:gl` | Android library | EGL surface host, render thread, shaders, glass pass, content textures, stereo and lens pass, frame statistics. | `:core:spatial`, Android SDK graphics APIs. |
| `:platform` | Android library | Sensor probe and head tracker, thermal monitor, notification listener, projection session, media surface bridge. | `:core:spatial`, Android SDK. No GL calls. |

Feature code starts as packages inside `:app` (`feature/home`, `feature/windows`, and so on). Do not create empty Gradle modules. Split a feature into its own module only when build time or team ownership makes it useful. A 4 GB phone should not compile ten tiny modules.

Use manual dependency injection through one `AppGraph` object. Do not add Hilt, Dagger, Room, or a remote image library in the first phases. Use `SharedPreferences` for the few settings. Add a dependency only with a recorded reason.

### 4.3 Frame and data flow

1. The activity starts. A small setup screen checks the device and permissions.
2. In spatial mode, a `SurfaceView` hosts a dedicated render thread with an EGL context.
3. The main thread and feature controllers keep the app state: head pose, selected window, window list, quality profile.
4. Before drawing, the app publishes an immutable `FrameState` snapshot. The render thread reads only that snapshot. It does not touch UI objects.
5. Content producers render panel content to offscreen bitmaps. They mark a texture dirty only when content changes. A clock updates once per second, not every frame.
6. The render thread draws the background, then glass windows and their content, back to front. In stereo mode it draws each eye, then runs the lens pass.
7. Frame statistics go to the quality controller. It changes render scale, effects, or frame cap for the next snapshot.

**Threading rules**

- No object allocation or bitmap creation inside the per-frame draw loop. Reuse matrices, float arrays, buffers, and texture slots.
- Bitmap drawing happens outside the GL thread. Uploads happen on the GL thread from a small double buffer.
- One owner per mutable object. Use a command queue for input, resize, and texture updates.
- Stop sensors and release EGL when the surface is destroyed or the activity stops.

### 4.4 Spatial model and windows

- World units are metres. The coordinate system is right-handed, Y is up, and the viewer looks down negative Z.
- The head is at the origin for 3DoF. Only orientation changes. There is no positional tracking.
- The viewer sets the field of view and interpupillary distance (IPD, the distance between the eyes). Start with a 60–64 mm IPD range and adjustable viewer settings.
- Windows are flat, rounded panels in world space. A new window opens about 2 m in front of the viewer. Depth is adjustable in the viewer settings.
- A 1.2 m by 0.8 m panel at 2 m fills about 33° by 23° of view. Start with that size. A window texture starts at 512 px on the short edge and can grow to 1024 px when focused.
- Windows stay fixed in the world. Only the pointer reticle and small comfort elements are head-locked. The dock may follow the viewer slowly with a dead zone so it stays reachable.
- Recenter resets the forward direction and moves the home stage back to a comfortable pose. It does not move individual windows unless the user chooses "reset layout".
- Limits on the Oppo A54: up to three live panels in the Performance profile, with two as the safe default.

### 4.5 Window content adapters

Every spatial window uses one content adapter. The window manager does not care how the pixels are made.

| Adapter | Phase | Method | Status |
|---|---|---|---|
| Canvas UI | 2+ | Android `Canvas` and `StaticLayout` into a reusable bitmap; upload as a normal texture. | Planned. Low cost. |
| Local video | 6 | Media3 decodes to a `SurfaceTexture`; sample it as an external texture. | Planned; needs device test. |
| Web content | 6 | `WebView` in a 2D overlay or handoff. Live WebView-to-texture is a timed spike. | Not proven. |
| App mirror | 7 | `MediaProjection` to a `VirtualDisplay` and external texture. One session only. | Experimental on Android 14 QPR2+ only. Not on the Oppo A54. |
| Remote or network feed | Not planned | Would add latency, battery use, and privacy risk. | Out of scope. |

A content adapter reports its pixel size and an optional dirty rectangle. It never owns the GL context. The engine owns all textures and pools.

### 4.6 Rendering design

**Pass order (mono or per eye)**

1. Background environment: a small gradient dome or textured sky, built at load time. This is one full-screen fill.
2. Opaque scene elements: a few low-poly shapes or gradients. No shadow maps. No complex PBR lighting.
3. Glass windows, back to front. Each panel uses two triangles and a rounded-rectangle signed-distance-field (SDF) fragment shader. The SDF gives smooth rounded corners, a soft edge, and an inner border without geometry.
4. Window content texture inside the glass. Text and controls stay crisp. Content is dimmed only slightly so the glass effect does not hurt reading.
5. Optional final lens pass in stereo mode: lens distortion and eye upscaling from the offscreen eye texture to the screen.

**Premium glass without a blur pass**

The visual identity is a requirement, not a luxury. ZinisterOS must look like layered glass in depth and light, not like flat grey rectangles. Performance work changes how we compute the look, not whether we keep it.

Real screen-space blur needs extra full-screen passes and many texture samples. The GE8320 cannot spare that fill rate. Instead, the glass shader builds the look from parts:

- An alpha-blended dark navy tint and a slight vertical gradient for depth.
- A Fresnel term (brighter at glancing angles) using the view direction and panel normal.
- A baked reflection: a small pre-generated highlight strip or gradient sampled once per pixel. No dynamic reflections. The sampling cost stays low, so the reflection stays on every profile.
- A fixed grain or frost noise texture repeated at low cost.
- A bright rim and a soft outer glow at the panel edge, plus a soft contact shadow that seats the panel in the scene.
- One consistent key-light direction for the whole scene, so glass edges, rim light, and background shapes agree.

**Lighting, depth, and motion**

- Lighting is simple but deliberate: one key direction, a gradient sky, and soft ambient light. No shadow maps. Depth comes from panel distance, scale, contact shadows, and light background fog.
- Panels open, close, focus, and move with smooth eased motion, not cuts. Keep one animation clock on the render thread and drive it from the frame snapshot. Start with 150–250 ms eases and tune on the device.
- Textures that can change are pooled. Static content is drawn once. Motion is applied in the vertex or shader path, so animation adds little extra CPU work.
- During Phase 2, compare the result against a small set of original reference images (sky, glass panel at rest, focused panel, panel opening). Tune the shader against those images. If time is tight, reduce sampling cost and background detail first. Do not remove the tint, rim, depth, or motion that define the look.

**Stereo path**

- Landscape split screen. On the 1600×720 display, each eye viewport is 800×720.
- Render the world into one offscreen texture per eye at a scaled resolution. For the Performance profile, start at 60% per eye (480×432). The lens pass writes to the full 800×720 eye area.
- Draw each eye with the correct eye offset and projection matrix. Two draw passes are enough. Multiview is not assumed on this GPU.
- Lens distortion is a single pass with optional simple barrel distortion. Do not enable chromatic aberration correction on the Performance profile unless profiling shows spare time.
- The render scale, lens strength, and eye settings are viewer-profile values. The user can change them in calibration.

**Typography and identity**

Use an original visual identity: deep charcoal and navy environments, cool glass tint, one restrained accent colour, large type, generous spacing, and few controls. Use a bundled open-licence font with its licence file. Do not use Apple logos, icons, artwork, sounds, or copied layouts. The design tokens live in one place so the glass shader and Canvas UI share them.

### 4.7 Input and interaction

Input is converted to a small set of actions: focus, activate, drag, resize, recenter, back, and home. The spatial window manager handles these actions. Android Views never receive touches inside the GL scene.

| Mode | Pointer | Drag or resize | Notes |
|---|---|---|---|
| Phone in hand | Touch and drag to look around; tap to select. | On-screen handles or a small control strip. | The main mode on the Oppo A54. Works in mono. |
| Stereo on a gyro phone | Head ray with a centre reticle; dwell to select. | Gaze at a window handle, hold, then turn the head; dwell again to drop. | Dwell time starts at 900 ms. Show a ring. Cancel when the target changes. |
| Stereo on the Oppo A54 | No gaze pointer. A Bluetooth gamepad or headset button moves a fixed pointer or cycles focus. | Same control-strip handles. | Limited fallback. Not comfortable for long use. |

Add a small visual and haptic response when selection changes. Haptics use `Vibrator` only if the device has one. Do not rely on sound for critical feedback.

### 4.8 State, lifecycle, and background work

- Spatial mode runs in one foreground activity with the screen kept on. A foreground service is not needed for normal rendering.
- A foreground service with type `mediaProjection` is needed only for the experimental mirror feature. Start it only after the user approves capture.
- Save window layout, quality profile, viewer profile, and calibration in local settings. Do not save notification text or call details.
- On stop, unregister sensors, stop frame timers, release EGL, and recycle bitmaps. On rotation, recreate the surface instead of rendering while the surface is invalid.
- Do not poll. Use listeners for sensor, notification, thermal, and lifecycle events.
- Keep a bounded in-memory notification list. Drop older items first. Never send notifications off the device.

### 4.9 Quality controller

Three profiles are proposed. Values are starting points to tune in Phase 1 and 2. They are not measured targets yet.

| Setting | Performance (Oppo A54 default) | Balanced | Quality |
|---|---|---|---|
| Per-eye render scale in stereo | 0.55–0.65 | 0.70–0.80 | 1.0 |
| Mono render scale | 0.75–1.0 | 1.0 | 1.0 |
| Max live panels | 2 default, 3 hard cap | 3 | 4 |
| Glass | Full identity: tint, SDF edge, rim, Fresnel, grain, contact shadow, and baked reflection strip sampled once. One noise sample. | Adds a small environment reflection sample and soft glow | Full glass shader: reflection strip, subtle parallax highlight, full glow |
| Lens pass | Simple distortion, no chromatic correction | Chromatic correction if time allows | Full lens profile |
| Frame cap | 60 target, 30 fallback | 60 | 60 |
| Environment | Gradient sky, depth fog, few shapes, same key light | More shapes | More detail, still no shadow maps |
| Motion | Same eased panel animation; background drift may stop | Same | Same, plus subtle idle motion |

All three profiles keep the same visual identity: navy glass, rim light, depth, original typography, and smooth panel motion. A profile lowers sampling cost and background detail. It never replaces glass with a flat fill.

The controller watches frame time over a short window. If the 95th percentile is over budget for 2 seconds, it lowers render scale by 10%. If that does not help, it cuts sampling cost and background detail, then caps at 30 FPS. It keeps the glass identity and motion in every profile. It waits at least 5 seconds before a change, and it does not step back up unless there is clear headroom and no thermal pressure. It also reads `PowerManager.getCurrentThermalStatus()` on Android 10+.

Thermal response:

- **None or light:** run the selected profile.
- **Moderate:** drop to the Performance profile and lower render scale.
- **Severe:** cap at 30 FPS, reduce panels, show a short warning.
- **Critical or worse:** stop the frame loop, release the GPU, and show a cool-down screen.

Budgets and measurement method are in [HARDWARE.md](HARDWARE.md). We will record real device results before promising 60 FPS.

### 4.10 Permissions and privacy

| Permission or access | When it is needed | Notes |
|---|---|---|
| `INTERNET` | Only when a web or YouTube window is used | The base spatial app works offline. Do not add network code to notification handling. |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Notification panel | Declared on the service. The user grants notification access in system settings. |
| `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PROJECTION` | Experimental mirror only | Service type `mediaProjection`. Start only after capture consent. Android 14+ rule. |
| `POST_NOTIFICATIONS` | Only if ZinisterOS needs its own notice | Needed on Android 13+ for a foreground-service notice. Not needed for reading others' notifications. |
| `HIGH_SAMPLING_RATE_SENSORS` | Only if the probe shows a need above 200 Hz | Normal install permission on Android 12+. Add only after measuring. |
| `VIBRATE` | Haptic feedback | Optional. Skip if it costs battery or adds no value. |

Do not request `CAMERA`, `RECORD_AUDIO`, `CALL_PHONE`, `READ_CONTACTS`, location, or accessibility access. ZinisterOS does not need them for its core features. The notification panel stores text in memory and does not log it.

## 5. Proposed folder structure

```text
ZinisterOS/
├── docs/
│   ├── ARCHITECTURE.md
│   ├── HARDWARE.md
│   ├── ROADMAP.md
│   └── decisions/                  # short decision records, added when a decision changes
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/os/zinister/app/
│       │   ├── ZinisterApplication.kt
│       │   ├── MainActivity.kt
│       │   ├── AppGraph.kt         # manual dependency wiring
│       │   ├── feature/
│       │   │   ├── home/           # environment, dock, launcher
│       │   │   ├── windows/        # window manager and controls
│       │   │   ├── notifications/  # spatial notification panel
│       │   │   ├── media/          # local cinema and YouTube entry points
│       │   │   ├── settings/       # quality, viewer, calibration
│       │   │   ├── diagnostics/    # sensor, GPU, frame and crash reports
│       │   │   └── vrsetup/        # viewer profile and permission onboarding
│       │   └── ui/                 # 2D setup screens and shared theme
│       └── res/
├── core/
│   └── spatial/
│       └── src/main/java/os/zinister/spatial/
│           ├── math/               # Vec3, Quat, Mat4, Ray
│           ├── scene/              # SpatialNode, SpatialWindow
│           ├── layout/             # WindowLayout, DockLayout
│           ├── input/              # hit test, dwell state
│           └── quality/            # QualityProfile, QualityState
├── engine/
│   └── gl/
│       └── src/main/java/os/zinister/engine/gl/
│           ├── EglCore.kt, GlSurfaceHost.kt
│           ├── Renderer.kt
│           ├── pass/               # BackgroundPass, GlassPass, LensPass
│           ├── texture/            # UiTexture, TexturePool
│           ├── shader/             # GLSL sources
│           └── metrics/            # FrameStats
├── platform/
│   └── src/main/java/os/zinister/platform/
│       ├── sensors/                # SensorProbe, HeadTracker
│       ├── notifications/          # listener, repository, action dispatcher
│       ├── projection/             # experimental MediaProjection session
│       ├── power/                  # ThermalMonitor
│       ├── media/                  # Media3 surface bridge
│       └── diagnostics/            # DeviceReport
├── .github/workflows/android.yml   # added in Phase 1
├── gradle/libs.versions.toml
├── settings.gradle.kts
└── build.gradle.kts
```

Rules: `:core:spatial` has no Android imports. `:engine:gl` makes no Android system-service calls except graphics and display APIs. `:platform` makes no GL calls. Features talk through interfaces owned by the feature or core layer, not through each other's internals.

## 6. Risks that can force an architecture change

| Risk | Early signal | Trigger for change | Mitigation |
|---|---|---|---|
| No physical gyroscope found on the Oppo A54 unit | Phase 1 sensor report shows only `oem-pseudo-gyro` or no gyroscope | No reliable yaw tracking on the main device | Verify the actual unit in Phase 1. Keep the Oppo A54 as the rendering and phone-mode floor. Use a gyro-capable phone for stereo and tracking work, or stay touch-first if no gyro phone is available. |
| Frame rate too low on the GE8320 | Phase 1 or 2 misses the frame budget at 60% render scale | Simple home scene cannot hold the 30 FPS fallback | Cut sampling cost, overdraw, and background detail first. Keep the glass tint, rim, depth, typography, and eased motion. If still too slow, step to 30 FPS and re-evaluate the engine or the minimum phone class. Do not add Filament or a game engine by default. |
| Real-app windowing cannot meet the product promise | User expects WhatsApp or YouTube as live floating apps | Product cannot ship without multiple third-party app windows | Implement every supported path from Section 3.1: app handoff, share, notifications, web content. Keep single-app mirror as research on Android 14 QPR2+. Do not promise multiple live third-party windows. A system-modified build would be a separate project. |
| Capture or notification rules differ on ColorOS | Phase 5 or 7 tests fail or the service is killed | Mirror or notifications are not dependable | Ship notification display with clear limits. Keep mirror experimental. Add OEM-specific guidance instead of hidden API tricks. |
| WebView or YouTube cannot render into a texture | Phase 6 spike shows black frames or stalls | No live embedded YouTube window | Use a flat WebView overlay while in phone mode, or hand off to the official YouTube app. Do not extract stream URLs. |
| Optics and viewer fit are poor | Text is unreadable or eyes hurt in Phase 3 | The 6.5-inch 20:9 phone does not fit the viewer well | Expose IPD, FOV, render scale, and lens profiles. Require a viewer that fits the phone. Reduce small UI. |
| Phone-only CI or debugging becomes a blocker | Slow feedback, missing logs, or signing conflicts | Cannot verify changes in reasonable time | Use in-app diagnostics and clean debug builds. Add persistent signing only when update-in-place installs are needed. Add a local Termux build only as a fallback. |
| Android target rules change | CI warning or permission failure after an SDK bump | New foreground, capture, or notification limits | Keep system access behind `:platform` adapters and test on each new target SDK. |
| Brand or trade-dress problem | Similarity to Apple's UI becomes too close | Legal or community concern | Use original names, icons, colour tokens, layouts, and artwork. Keep the inspiration at the level of glass and depth, not copied designs. |

## 7. Phone-only delivery

The full workflow is in [ROADMAP.md](ROADMAP.md#5-phone-only-development-and-apk-workflow). In short: edit in GitHub or on the phone, let GitHub Actions build and upload a debug APK, download it on the phone, install it, then export an in-app diagnostics report. A local Termux build is possible but not the main path. Do not store signing credentials now and do not create a release-signing setup yet. The first pipeline uses only the debug key that the CI runner creates. Persistent debug signing comes later, only when update-in-place installs are needed.

## 8. Decisions and approval status

**Approved in Phase 0 review (2026-12-26):**

- Kotlin with the Android SDK, our own OpenGL ES 3.0+ renderer, and no Unity or WebView-first architecture.
- Modular project structure, with features as packages inside `:app` until a split is justified.
- Diagnostics Lab before the full spatial environment.
- Oppo A54 as the low-end performance target and phone-mode test device.
- 30 FPS fallback when stable 60 FPS cannot be achieved.

**Adjustments accepted and applied in this revision:**

1. **Real app integration stays open.** All legitimate Android paths are documented in Section 3.1: app handoff, share, web content, notification interactions, screen capture, and the role or privileged paths. Each path states what it can and cannot do. App handoff, share, notifications, and web content are the implemented paths. Single-app mirror stays an Android 14 QPR2+ research spike.
2. **Gyroscope status is verified on the physical phone.** Desk evidence is a signal, not a verdict. Phase 1 reads Android sensor APIs on the actual unit. Regional variants may differ.
3. **Premium visual identity is preserved.** Every quality profile keeps glass, rim light, depth, and smooth motion. Optimization lowers sampling cost and background detail, not the look.
4. **No signing credentials yet.** Phase 1 builds a debug APK with the runner's debug key. Do not add release signing or stored keys. Configure persistent signing later, when update-in-place installs are needed.

**Still to confirm at the start of Phase 1:**

- The exact Oppo A54 or A54s model, chipset, and sensor list on the physical unit.
- Which phone has a physical gyroscope for stereo and head-tracking tests, and whether it is available. The Redmi Note 13 Pro is a likely candidate.
- When persistent debug signing is needed. Until then, expect an uninstall between CI installs.

**Standing product decisions:** call scope is notification actions as best effort only; no rebuilt WhatsApp call UI. All names, icons, glass colours, layouts, and assets must be original. No Apple assets or copied interface designs.

## 9. References

Android platform rules:

- [Media projection overview](https://developer.android.com/media/grow/media-projection) and [Android 14 behavior changes](https://developer.android.com/about/versions/14/behavior-changes-14)
- [App screen sharing on Android 14 QPR2](https://developer.android.com/about/versions/14/features/app-screen-sharing)
- [MediaProjectionManager reference](https://developer.android.com/reference/android/media/projection/MediaProjectionManager)
- [NotificationListenerService reference](https://developer.android.com/reference/android/service/notification/NotificationListenerService) and [Android 15 behavior changes for all apps](https://developer.android.com/about/versions/15/behavior-changes-all)
- [InCallService reference](https://developer.android.com/reference/android/telecom/InCallService), [ConnectionService reference](https://developer.android.com/reference/android/telecom/ConnectionService), and [Telecom overview](https://developer.android.com/develop/connectivity/telecom)

Graphics and devices:

- [OpenGL ES on Android](https://developer.android.com/develop/ui/views/graphics/opengl/about-opengl)
- [Cardboard head tracker](https://developers.google.com/cardboard/reference/c/group/head-tracker) and [Cardboard SDK releases](https://github.com/googlevr/cardboard/releases)
- [Filament releases](https://github.com/google/filament/releases) and [Filament download and libraries](https://github.com/google/filament)
- [YouTube IFrame Player API](https://developers.google.com/youtube/iframe_api_reference) and [YouTube required minimum functionality](https://developers.google.com/youtube/terms/required-minimum-functionality)

Device evidence is listed in [HARDWARE.md](HARDWARE.md#13-references).

