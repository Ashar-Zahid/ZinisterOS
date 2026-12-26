package os.zinister.app

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import os.zinister.app.report.ReportData
import os.zinister.app.report.ReportWriter
import os.zinister.app.ui.Palette
import os.zinister.app.ui.SparklineView
import os.zinister.app.ui.actionButton
import os.zinister.app.ui.divider
import os.zinister.app.ui.dp
import os.zinister.app.ui.gap
import os.zinister.app.ui.glassPanel
import os.zinister.app.ui.insetBackground
import os.zinister.app.ui.kvRow
import os.zinister.app.ui.mono
import os.zinister.app.ui.overline
import os.zinister.app.ui.pill
import os.zinister.app.ui.pillBackground
import os.zinister.app.ui.sans
import os.zinister.app.ui.space
import os.zinister.app.ui.textView
import os.zinister.engine.gl.DiagGlView
import os.zinister.platform.device.DeviceInfo
import os.zinister.platform.device.DeviceProbe
import os.zinister.platform.power.RuntimeProbe
import os.zinister.platform.power.RuntimeSnapshot
import os.zinister.platform.sensors.GyroReport
import os.zinister.platform.sensors.LiveReading
import os.zinister.platform.sensors.LiveSensorSession
import os.zinister.platform.sensors.SensorProbe
import os.zinister.platform.sensors.SensorRow
import os.zinister.spatial.metrics.FrameStats
import os.zinister.spatial.tracking.GyroKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Phase 1 Diagnostics Lab screen. Builds the dark glass UI in code so the APK stays small
 * and the layout can change without resource churn.
 */
class DiagnosticsScreen(private val activity: Activity) {

    private val deviceInfo: DeviceInfo = DeviceProbe.collect(activity)
    private val sensorProbe = SensorProbe(activity)
    private val runtimeProbe = RuntimeProbe(activity)
    private val liveSensors = LiveSensorSession(activity)
    private val sensorRows: List<SensorRow> = sensorProbe.sensors()
    private val gyroReport: GyroReport = sensorProbe.gyroReport()
    private val uiHandler = Handler(Looper.getMainLooper())
    private val displayRefreshHz: Float = deviceInfo.refreshRateHz.coerceAtLeast(30f)

    private var glView: DiagGlView? = null
    private var glInfo: DiagGlView.GlInfo? = null
    private var liveStats: FrameStats = FrameStats.EMPTY
    private var vrResults: List<DiagGlView.SceneResult> = emptyList()
    private var vrEyeNote: String = ""
    private var vrRunning = false
    private var lastRuntime: RuntimeSnapshot? = null
    private var lastRuntimeUpdateMs = 0L
    private var lastReportPath: String? = null
    private var lastPngPath: String? = null
    private var pendingPngStamp: String? = null

    private lateinit var graph: SparklineView
    private lateinit var liveFps: TextView
    private lateinit var liveAvg: TextView
    private lateinit var liveP95: TextView
    private lateinit var liveDelayed: TextView
    private lateinit var renderSceneText: TextView
    private lateinit var glStatusPill: TextView
    private lateinit var glInfoContainer: LinearLayout
    private lateinit var glErrorText: TextView
    private lateinit var perfRuntimeText: TextView
    private lateinit var vrStatusPill: TextView
    private lateinit var vrEyeText: TextView
    private lateinit var vrResultContainer: LinearLayout
    private lateinit var vrGyroNote: TextView
    private lateinit var runButton: TextView
    private lateinit var liveAccelText: TextView
    private lateinit var liveMagText: TextView
    private lateinit var liveGyroText: TextView

    private val uiTick = object : Runnable {
        override fun run() {
            updateSensorReadouts()
            val now = System.currentTimeMillis()
            if (now - lastRuntimeUpdateMs >= 1000L) {
                lastRuntimeUpdateMs = now
                updateRuntimeUi()
            }
            uiHandler.postDelayed(this, 250L)
        }
    }

    val root: View = buildUi()

    fun onResume() {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        liveSensors.start()
        uiHandler.removeCallbacks(uiTick)
        uiHandler.post(uiTick)
        updateRuntimeUi()
    }

    fun onPause() {
        uiHandler.removeCallbacks(uiTick)
        liveSensors.stop()
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ---- UI helpers bound to this Activity ----

    private fun textView(text: String, sizeSp: Float, color: Int, typeface: Typeface = activity.sans()): TextView =
        activity.textView(text, sizeSp, color, typeface)

    private fun overline(text: String): TextView = activity.overline(text)

    private fun kvRow(key: String, value: String, monoValue: Boolean = true): LinearLayout =
        activity.kvRow(key, value, monoValue)

    private fun pill(text: String, color: Int): TextView = activity.pill(text, color)

    private fun divider(): View = activity.divider()

    private fun gap(heightDp: Int): View = activity.gap(heightDp)

    private fun space(widthDp: Int): View = activity.space(widthDp)

    private fun actionButton(text: String, primary: Boolean = false): TextView = activity.actionButton(text, primary)

    private fun readout(initial: String): TextView = textView(initial, 12f, Palette.TEXT, activity.mono()).apply {
        setPadding(activity.dp(10), activity.dp(9), activity.dp(10), activity.dp(9))
        background = activity.insetBackground()
        setLineSpacing(0f, 1.25f)
        setTextIsSelectable(true)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = activity.dp(6) }
    }

    private fun toast(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    }

    // ---- Screen construction ----

    private fun buildUi(): View {
        val scroll = ScrollView(activity).apply {
            setBackgroundColor(Palette.BG)
            isFillViewport = true
            clipToPadding = false
            setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
                insets
            }
        }
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(16), activity.dp(20), activity.dp(16), activity.dp(28))
        }
        scroll.addView(column)

        column.addView(overline("ZINISTER OS"))
        column.addView(textView("Diagnostics Lab", 30f, Palette.TEXT, activity.sans(true)).apply {
            setPadding(0, activity.dp(4), 0, 0)
        })
        column.addView(textView("Phase 1 · measures, never guesses", 13f, Palette.MUTED).apply {
            setPadding(0, activity.dp(4), 0, 0)
        })

        val deviceRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, activity.dp(12), 0, 0)
        }
        deviceRow.addView(pill("${deviceInfo.manufacturer} ${deviceInfo.model}", Palette.ACCENT))
        deviceRow.addView(space(8))
        deviceRow.addView(pill("Android ${deviceInfo.androidRelease} · API ${deviceInfo.sdkInt}", Palette.MUTED))
        column.addView(deviceRow)

        val actions = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, activity.dp(16), 0, activity.dp(2))
        }
        runButton = actionButton("Run VR test · 30 s", primary = true).apply {
            setOnClickListener { startVrSuite() }
        }
        actions.addView(runButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = activity.dp(6)
        })
        actions.addView(actionButton("Save report").apply { setOnClickListener { saveReport(share = false) } },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = activity.dp(6)
            })
        actions.addView(actionButton("Share").apply { setOnClickListener { saveReport(share = true) } },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        column.addView(actions)
        column.addView(gap(12))

        buildDeviceCard(column)
        buildSensorCard(column)
        buildGraphicsCard(column)
        buildPerformanceCard(column)
        buildVrCard(column)

        column.addView(textView(
            "No benchmark values are hardcoded. Every value comes from this phone and this run. " +
                "Phase 1 does not implement head tracking or the spatial home.",
            11f, Palette.MUTED,
        ).apply { setPadding(activity.dp(4), activity.dp(8), activity.dp(4), 0) })
        return scroll
    }

    private fun sectionCard(column: LinearLayout, kicker: String, title: String, pillView: TextView? = null): LinearLayout {
        val card = activity.glassPanel()
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(overline(kicker))
        titles.addView(textView(title, 19f, Palette.TEXT, activity.sans(true)).apply {
            setPadding(0, activity.dp(2), 0, 0)
        })
        header.addView(titles, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (pillView != null) header.addView(pillView)
        card.addView(header)
        card.addView(divider())
        column.addView(card)
        return card
    }

    private fun buildDeviceCard(column: LinearLayout) {
        val d = deviceInfo
        val card = sectionCard(column, "DEVICE", "Device information", pill("on-device", Palette.OK))
        card.addView(kvRow("Manufacturer", d.manufacturer, false))
        card.addView(kvRow("Model", d.model, false))
        card.addView(kvRow("Device code", d.device, false))
        card.addView(kvRow("Android", "${d.androidRelease} (API ${d.sdkInt})"))
        card.addView(kvRow("Security patch", d.securityPatch))
        card.addView(kvRow("SoC", d.soc, false))
        card.addView(kvRow("CPU", "${d.cpuCores} cores · ${d.cpuMaxFreqMhz}", false))
        card.addView(kvRow("CPU model", d.cpuInfoModel, false))
        card.addView(kvRow("ABIs", d.supportedAbis))
        card.addView(kvRow("RAM total / available", "${d.totalRamMb} MB / ${d.availRamMb} MB"))
        card.addView(kvRow("App heap limit", "${d.appHeapLimitMb} MB"))
        card.addView(kvRow(
            "Display",
            "${d.displayWidthPx}×${d.displayHeightPx} px · ${String.format(Locale.US, "%.1f", d.refreshRateHz)} Hz · ${d.densityDpi} dpi",
            false,
        ))
        card.addView(kvRow("Display modes", d.supportedDisplayModes, false))
        card.addView(kvRow("Storage free / total", "${d.freeStorageMb} MB / ${d.totalStorageMb} MB"))
    }

    private fun buildSensorCard(column: LinearLayout) {
        val gyro = gyroReport
        val statusText: String
        val statusColor: Int
        when (gyro.kind) {
            GyroKind.NONE -> {
                statusText = "no gyroscope"
                statusColor = Palette.BAD
            }
            GyroKind.VENDOR_PSEUDO -> {
                statusText = "pseudo only"
                statusColor = Palette.WARN
            }
            GyroKind.REPORTED_NOT_PSEUDO -> {
                statusText = "gyro reported"
                statusColor = Palette.ACCENT
            }
        }
        val card = sectionCard(column, "SENSORS", "Sensor diagnostics", pill(statusText, statusColor))
        val summary = when (gyro.kind) {
            GyroKind.NONE -> "No gyroscope sensor is exposed by Android on this phone."
            GyroKind.VENDOR_PSEUDO -> "Only a vendor pseudo-gyroscope is exposed. ZinisterOS does not treat it as a physical gyroscope. Head tracking is not verified."
            GyroKind.REPORTED_NOT_PSEUDO -> "A gyroscope sensor is reported and its name is not marked as pseudo. Turn the phone to check that the live reading changes. Head tracking is still not verified by this test."
        }
        card.addView(textView(summary, 13f, Palette.TEXT).apply { setPadding(0, activity.dp(10), 0, activity.dp(4)) })
        gyro.name?.let { card.addView(kvRow("Gyro sensor", it, false)) }
        gyro.vendor?.let { card.addView(kvRow("Gyro vendor", "$it · version ${gyro.version ?: "?"}", false)) }
        gyro.stringType?.let { card.addView(kvRow("Gyro string type", it)) }
        card.addView(kvRow("Gyroscope sensors found", gyro.allGyroscopeSensorNames.size.toString()))
        if (gyro.allGyroscopeSensorNames.isNotEmpty()) {
            card.addView(kvRow("Gyro sensor names", gyro.allGyroscopeSensorNames.joinToString("; "), false))
        }
        card.addView(kvRow("Uncalibrated gyro", if (gyro.uncalibratedPresent) "present (separate sensor)" else "absent", false))
        if (gyro.softwareNamedSensors.isNotEmpty()) {
            card.addView(kvRow("Vendor/software-named sensors", gyro.softwareNamedSensors.joinToString("; "), false))
        }
        card.addView(divider())
        card.addView(overline("LIVE READINGS"))
        liveAccelText = readout("Accelerometer: waiting for samples…")
        liveMagText = readout("Magnetometer: waiting for samples…")
        liveGyroText = readout("Gyroscope: waiting for samples…")
        card.addView(liveAccelText)
        card.addView(liveMagText)
        card.addView(liveGyroText)
        card.addView(textView(
            "Units: accelerometer m/s², magnetometer µT, gyroscope rad/s. The list below comes from this phone. " +
                "The declared max rate is the sensor's own limit, not a measured rate.",
            11f, Palette.MUTED,
        ).apply { setPadding(0, activity.dp(8), 0, 0) })
        card.addView(divider())
        card.addView(overline("ALL SENSORS (${sensorRows.size})"))
        val list = sensorRows.joinToString("\n") { s ->
            val rate = if (s.maxRateHz > 0f) String.format(Locale.US, "%.0f Hz", s.maxRateHz) else "not declared"
            val range = String.format(Locale.US, "%.2f", s.maxRange)
            val resolution = String.format(Locale.US, "%.5f", s.resolution)
            "${s.typeLabel} · ${s.name}\n  ${s.vendor} · v${s.version} · max $rate · range $range · res $resolution · ${s.reportingMode}" +
                (if (s.isWakeUp) " · wake-up" else "")
        }
        card.addView(textView(list, 11f, Palette.TEXT, activity.mono()).apply {
            setPadding(0, activity.dp(8), 0, 0)
            setLineSpacing(0f, 1.25f)
            setTextIsSelectable(true)
        })
    }

    private fun buildGraphicsCard(column: LinearLayout) {
        glStatusPill = pill("starting…", Palette.ACCENT)
        val card = sectionCard(column, "GRAPHICS", "OpenGL ES", glStatusPill)
        card.addView(textView(
            "The preview below is drawn by ZinisterOS's own EGL renderer on this phone. " +
                "If you see an animated panel, basic GL rendering works here.",
            13f, Palette.MUTED,
        ).apply { setPadding(0, activity.dp(10), 0, 0) })

        val wrap = FrameLayout(activity).apply {
            background = GradientDrawable().apply {
                cornerRadius = activity.dp(18).toFloat()
                setColor(0xFF03060A.toInt())
                setStroke(activity.dp(1), Palette.STROKE)
            }
            setPadding(activity.dp(4), activity.dp(4), activity.dp(4), activity.dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                activity.dp(170),
            ).apply {
                topMargin = activity.dp(10)
                bottomMargin = activity.dp(8)
            }
        }
        val view = DiagGlView(activity)
        view.listener = glListener
        view.delayedThresholdMs = delayedThresholdMs()
        glView = view
        wrap.addView(view, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        ))
        card.addView(wrap)

        renderSceneText = textView("Preview: waiting for GL context", 11f, Palette.MUTED, activity.mono())
        card.addView(renderSceneText)
        glErrorText = textView("", 12f, Palette.BAD).apply {
            visibility = View.GONE
            setPadding(0, activity.dp(6), 0, 0)
        }
        card.addView(glErrorText)
        glInfoContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, activity.dp(6), 0, 0)
        }
        card.addView(glInfoContainer)
        glInfoContainer.addView(textView("Reading GL context…", 12f, Palette.MUTED))
    }

    private fun buildPerformanceCard(column: LinearLayout) {
        val card = sectionCard(column, "PERFORMANCE", "Frame timing and runtime", pill("live", Palette.OK))
        card.addView(textView(
            "Measured on the render thread while the preview runs. A frame above 1.5× the display refresh interval counts as delayed.",
            13f, Palette.MUTED,
        ).apply { setPadding(0, activity.dp(10), 0, 0) })
        val statsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, activity.dp(12), 0, 0)
        }
        liveFps = statTile(statsRow, "FPS", "—")
        liveAvg = statTile(statsRow, "AVG ms", "—")
        liveP95 = statTile(statsRow, "P95 ms", "—")
        liveDelayed = statTile(statsRow, "DELAYED", "—")
        card.addView(statsRow)
        graph = SparklineView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                activity.dp(112),
            ).apply { topMargin = activity.dp(12) }
            background = activity.insetBackground()
            setPadding(activity.dp(4), activity.dp(4), activity.dp(4), activity.dp(4))
        }
        card.addView(graph)
        card.addView(textView(
            "Refresh ${String.format(Locale.US, "%.1f", deviceInfo.refreshRateHz)} Hz · " +
                "delayed threshold ${String.format(Locale.US, "%.1f", delayedThresholdMs())} ms",
            10f, Palette.MUTED, activity.mono(),
        ).apply { setPadding(0, activity.dp(8), 0, 0) })
        perfRuntimeText = readout("Reading runtime state…")
        card.addView(perfRuntimeText)
    }

    private fun statTile(parent: LinearLayout, label: String, initial: String): TextView {
        val cell = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        cell.addView(textView(label, 10f, Palette.MUTED).apply { letterSpacing = 0.08f })
        val value = textView(initial, 20f, Palette.TEXT, activity.sans(true)).apply {
            setPadding(0, activity.dp(2), 0, 0)
        }
        cell.addView(value)
        parent.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return value
    }

    private fun buildVrCard(column: LinearLayout) {
        vrStatusPill = pill("not run", Palette.MUTED)
        val card = sectionCard(column, "VR FEASIBILITY", "Stereo render test", vrStatusPill)
        card.addView(textView(
            "Tap Run VR test. The app plays three 10-second scenes in a row: mono quad, two independent stereo eye viewports, " +
                "then stereo with 60% per-eye offscreen targets and a lens pass. Frame pacing is measured for each scene.",
            13f, Palette.MUTED,
        ).apply { setPadding(0, activity.dp(10), 0, 0) })
        vrEyeText = readout("Eye targets: waiting for GL context.")
        card.addView(vrEyeText)
        vrResultContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, activity.dp(8), 0, 0)
        }
        card.addView(vrResultContainer)
        vrGyroNote = textView(gyroNoteText(), 12f, Palette.MUTED).apply {
            setPadding(0, activity.dp(10), 0, 0)
        }
        card.addView(vrGyroNote)
    }

    private fun gyroNoteText(): String {
        val gyroPhrase = when (gyroReport.kind) {
            GyroKind.NONE -> "no gyroscope sensor is exposed"
            GyroKind.VENDOR_PSEUDO -> "only a vendor pseudo-gyroscope is exposed, which is not physical"
            GyroKind.REPORTED_NOT_PSEUDO -> "a gyroscope sensor is reported and not marked pseudo; live rotation still needs a manual check"
        }
        return "Head tracking: not implemented in Phase 1 and not verified. For this phone, $gyroPhrase. " +
            "The stereo scenes measure rendering cost only."
    }

    // ---- Actions ----

    private fun startVrSuite() {
        if (vrRunning) return
        val view = glView
        if (view == null) {
            toast("GL preview is not ready.")
            return
        }
        vrRunning = true
        runButton.isEnabled = false
        runButton.alpha = 0.5f
        vrStatusPill.text = "running…"
        vrStatusPill.setTextColor(Palette.ACCENT)
        vrStatusPill.background = activity.pillBackground(Palette.ACCENT)
        vrResultContainer.removeAllViews()
        vrResults = emptyList()
        vrEyeNote = ""
        view.runVrSuite()
    }

    private fun saveReport(share: Boolean) {
        try {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val runtime = runtimeProbe.snapshot().also { lastRuntime = it }
            val data = ReportData(
                device = deviceInfo,
                sensors = sensorRows,
                gyro = gyroReport,
                gl = glInfo,
                liveStats = liveStats,
                vrResults = vrResults,
                vrEyeNote = vrEyeNote,
                runtime = runtime,
                timestamp = stamp,
                appVersion = appVersion(),
            )
            val jsonFile = ReportWriter.writeJson(activity, data)
            ReportWriter.writeText(activity, data)
            lastReportPath = jsonFile.absolutePath
            val text = ReportWriter.summaryText(data) + "\n\nSaved: " + jsonFile.absolutePath
            if (share) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "ZinisterOS diagnostics: ${deviceInfo.manufacturer} ${deviceInfo.model}")
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                activity.startActivity(Intent.createChooser(intent, "Share diagnostics report"))
            } else {
                toast("Saved on this phone:\n${jsonFile.absolutePath}")
            }
            pendingPngStamp = stamp
            glView?.captureFrame()
        } catch (t: Throwable) {
            toast("Could not save report: ${t.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun appVersion(): String = try {
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "unknown"
    } catch (_: Throwable) {
        "unknown"
    }

    // ---- Live updates ----

    private fun delayedThresholdMs(): Double = 1500.0 / displayRefreshHz

    private fun updateRuntimeUi() {
        val s = runtimeProbe.snapshot()
        lastRuntime = s
        val temp = s.batteryTempC?.let { String.format(Locale.US, "%.1f °C", it) } ?: "not reported"
        val charge = if (s.charging) "charging" else "not charging"
        perfRuntimeText.text = buildString {
            append("MEMORY & THERMAL\n")
            append("PSS ${String.format(Locale.US, "%.1f", s.pssMb)} MB · graphics ${String.format(Locale.US, "%.1f", s.graphicsMb)} MB\n")
            append("Java heap ${String.format(Locale.US, "%.1f", s.javaHeapUsedMb)} / ${String.format(Locale.US, "%.0f", s.javaHeapMaxMb)} MB · native ${String.format(Locale.US, "%.1f", s.nativeHeapMb)} MB\n")
            append("Thermal ${s.thermalLabel} · battery $temp · $charge")
        }
    }

    private fun updateSensorReadouts() {
        liveAccelText.text = readingLine("Accelerometer", liveSensors.accelReading, "m/s²", liveSensors.hasAccelerometer)
        liveMagText.text = readingLine("Magnetometer", liveSensors.magReading, "µT", liveSensors.hasMagnetometer)
        val gyroLabel = if (gyroReport.kind == GyroKind.VENDOR_PSEUDO) {
            "Gyroscope (vendor pseudo, not for tracking)"
        } else {
            "Gyroscope"
        }
        liveGyroText.text = readingLine(gyroLabel, liveSensors.gyroReading, "rad/s", liveSensors.hasGyroscope)
    }

    private fun readingLine(label: String, reading: LiveReading, unit: String, present: Boolean): String {
        if (!present) return "$label: no sensor exposed on this phone"
        if (!reading.available) return "$label: waiting for samples…"
        return "$label: x ${fmtSigned(reading.x)}  y ${fmtSigned(reading.y)}  z ${fmtSigned(reading.z)} $unit"
    }

    private fun fmtSigned(value: Float): String = String.format(Locale.US, "%+.3f", value)

    private fun updateGlInfoUi(info: DiagGlView.GlInfo) {
        glStatusPill.text = "rendering"
        glStatusPill.setTextColor(Palette.OK)
        glStatusPill.background = activity.pillBackground(Palette.OK)
        glErrorText.visibility = View.GONE
        glInfoContainer.removeAllViews()
        glInfoContainer.addView(kvRow("Context requested", "OpenGL ES ${info.contextVersion}"))
        glInfoContainer.addView(kvRow("GL version", info.glVersion))
        glInfoContainer.addView(kvRow("GLSL version", info.glslVersion))
        glInfoContainer.addView(kvRow("GPU renderer", info.renderer, false))
        glInfoContainer.addView(kvRow("GPU vendor", info.vendor, false))
        glInfoContainer.addView(kvRow("EGL vendor", info.eglVendor, false))
        glInfoContainer.addView(kvRow("EGL version", info.eglVersion))
        glInfoContainer.addView(kvRow("Max texture size", "${info.maxTextureSize} px", false))
        glInfoContainer.addView(kvRow("Extensions", info.extensions.size.toString()))
        glInfoContainer.addView(textView(info.extensions.joinToString(" "), 10f, Palette.MUTED, activity.mono()).apply {
            setPadding(0, activity.dp(6), 0, 0)
            setLineSpacing(0f, 1.2f)
            setTextIsSelectable(true)
        })
        if (::vrEyeText.isInitialized) {
            vrEyeText.text = "GL context ready: OpenGL ES ${info.contextVersion} · max texture ${info.maxTextureSize} px. " +
                "Tap Run VR test to measure the three stereo scenes."
        }
    }

    private fun renderVrResults(results: List<DiagGlView.SceneResult>) {
        vrResultContainer.removeAllViews()
        vrResultContainer.addView(textView("SCENE RESULTS", 10f, Palette.MUTED).apply { letterSpacing = 0.12f })
        results.forEach { result ->
            vrResultContainer.addView(textView(result.scene.uppercase(Locale.US), 12f, Palette.ACCENT, activity.sans(true)).apply {
                setPadding(0, activity.dp(10), 0, 0)
            })
            vrResultContainer.addView(textView(
                "FPS ${fmtFps(result.fps)} · avg ${fmtMs(result.avgMs)} ms · P95 ${fmtMs(result.p95Ms)} ms · max ${fmtMs(result.maxMs)} ms\n" +
                    "delayed ${result.delayedFrames} of ${result.frames} frames (${fmtPct(result.delayedPercent)}%)",
                12f, Palette.TEXT, activity.mono(),
            ).apply {
                setPadding(0, activity.dp(3), 0, 0)
                setLineSpacing(0f, 1.25f)
            })
            vrResultContainer.addView(textView(result.viewport, 11f, Palette.MUTED).apply {
                setPadding(0, activity.dp(2), 0, 0)
            })
        }
        val mono = results.firstOrNull { it.scene == "Mono quad" }
        val split = results.firstOrNull { it.scene == "Stereo split" }
        val lens = results.firstOrNull { it.scene == "Stereo + lens" }
        if (mono != null && split != null) {
            val costMs = split.avgMs - mono.avgMs
            val costFps = mono.fps - split.fps
            vrResultContainer.addView(textView(
                "Stereo split cost vs mono: ${sign(costMs)}${fmtMs(kotlin.math.abs(costMs))} ms avg, ${sign(costFps)}${fmtFps(kotlin.math.abs(costFps))} FPS",
                12f, Palette.TEXT,
            ).apply { setPadding(0, activity.dp(10), 0, 0) })
        }
        if (mono != null && lens != null) {
            val costMs = lens.avgMs - mono.avgMs
            val costFps = mono.fps - lens.fps
            vrResultContainer.addView(textView(
                "Stereo + lens cost vs mono: ${sign(costMs)}${fmtMs(kotlin.math.abs(costMs))} ms avg, ${sign(costFps)}${fmtFps(kotlin.math.abs(costFps))} FPS",
                12f, Palette.TEXT,
            ).apply { setPadding(0, activity.dp(4), 0, 0) })
        }
    }

    private fun fmtFps(value: Double): String = String.format(Locale.US, "%.1f", value)
    private fun fmtMs(value: Double): String = String.format(Locale.US, "%.2f", value)
    private fun fmtPct(value: Double): String = String.format(Locale.US, "%.1f", value)
    private fun sign(value: Double): String = if (value >= 0.0) "+" else "-"

    // ---- GL listener (always called on the main thread) ----

    private val glListener = object : DiagGlView.Listener {
        override fun onGlInfo(info: DiagGlView.GlInfo) {
            glInfo = info
            updateGlInfoUi(info)
        }

        override fun onLiveStats(stats: FrameStats, sceneName: String) {
            if (stats.frames == 0) return
            liveStats = stats
            liveFps.text = fmtFps(stats.fps)
            liveAvg.text = fmtMs(stats.avgMs)
            liveP95.text = fmtMs(stats.p95Ms)
            liveDelayed.text = "${stats.delayedFrames} (${fmtPct(stats.delayedPercent)}%)"
            if (stats.fps.isFinite() && stats.fps > 0.0) graph.addSample(stats.fps.toFloat())
            renderSceneText.text = "Rendering scene: ${sceneName.lowercase(Locale.US)}"
        }

        override fun onVrSuiteFinished(results: List<DiagGlView.SceneResult>, note: String, error: String?) {
            vrRunning = false
            runButton.isEnabled = true
            runButton.alpha = 1f
            if (error != null) {
                vrStatusPill.text = "stopped"
                vrStatusPill.setTextColor(Palette.BAD)
                vrStatusPill.background = activity.pillBackground(Palette.BAD)
                vrResultContainer.removeAllViews()
                vrResultContainer.addView(textView("Test did not finish: $error", 12f, Palette.BAD))
                return
            }
            vrStatusPill.text = "done"
            vrStatusPill.setTextColor(Palette.OK)
            vrStatusPill.background = activity.pillBackground(Palette.OK)
            vrResults = results
            vrEyeNote = note
            vrEyeText.text = "Eye targets: $note"
            renderVrResults(results)
        }

        override fun onGlError(message: String) {
            glStatusPill.text = "error"
            glStatusPill.setTextColor(Palette.BAD)
            glStatusPill.background = activity.pillBackground(Palette.BAD)
            glErrorText.visibility = View.VISIBLE
            glErrorText.text = message
        }

        override fun onScreenshot(bitmap: Bitmap?) {
            if (bitmap == null) {
                toast("Frame image could not be captured.")
                return
            }
            val stamp = pendingPngStamp ?: SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            try {
                val file = ReportWriter.writePng(activity, deviceInfo, bitmap, stamp)
                lastPngPath = file.absolutePath
            } catch (t: Throwable) {
                toast("Frame image not saved: ${t.message}")
            }
        }
    }
}
