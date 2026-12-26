package os.zinister.app.report

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import os.zinister.engine.gl.DiagGlView
import os.zinister.platform.device.DeviceInfo
import os.zinister.platform.power.RuntimeSnapshot
import os.zinister.platform.sensors.GyroReport
import os.zinister.platform.sensors.SensorRow
import os.zinister.spatial.metrics.FrameStats
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/** Snapshot of everything measured on this phone for one report file. */
data class ReportData(
    val device: DeviceInfo,
    val sensors: List<SensorRow>,
    val gyro: GyroReport,
    val gl: DiagGlView.GlInfo?,
    val liveStats: FrameStats,
    val vrResults: List<DiagGlView.SceneResult>,
    val vrEyeNote: String,
    val runtime: RuntimeSnapshot?,
    val timestamp: String,
    val appVersion: String,
)

/**
 * Writes diagnostics only to app-specific external storage, in a folder per device.
 * No network access and no shared-storage permissions are used.
 */
object ReportWriter {

    fun deviceFolder(context: Context, device: DeviceInfo): File {
        val slug = "${device.manufacturer}-${device.model}"
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "device" }
        val root = File(context.getExternalFilesDir(null) ?: context.filesDir, "reports")
        return File(root, slug).apply { mkdirs() }
    }

    fun writeJson(context: Context, data: ReportData): File {
        val root = JSONObject()
        root.put("app", "ZinisterOS Diagnostics Lab")
        root.put("appVersion", data.appVersion)
        root.put("phase", 1)
        root.put("timestamp", data.timestamp)
        root.put("note", "Measured on this device in this run. No capabilities are hardcoded.")

        val deviceJson = JSONObject()
        with(data.device) {
            deviceJson.put("manufacturer", manufacturer)
            deviceJson.put("model", model)
            deviceJson.put("device", deviceName())
            deviceJson.put("androidRelease", androidRelease)
            deviceJson.put("sdkInt", sdkInt)
            deviceJson.put("securityPatch", securityPatch)
            deviceJson.put("soc", soc)
            deviceJson.put("supportedAbis", supportedAbis)
            deviceJson.put("cpuCores", cpuCores)
            deviceJson.put("cpuMaxFreqMhz", cpuMaxFreqMhz)
            deviceJson.put("cpuInfoModel", cpuInfoModel)
            deviceJson.put("totalRamMb", totalRamMb)
            deviceJson.put("availRamMb", availRamMb)
            deviceJson.put("appHeapLimitMb", appHeapLimitMb)
            deviceJson.put("displayWidthPx", displayWidthPx)
            deviceJson.put("displayHeightPx", displayHeightPx)
            deviceJson.put("refreshRateHz", refreshRateHz.toDouble())
            deviceJson.put("supportedDisplayModes", supportedDisplayModes)
            deviceJson.put("densityDpi", densityDpi)
            deviceJson.put("freeStorageMb", freeStorageMb)
            deviceJson.put("totalStorageMb", totalStorageMb)
        }
        root.put("device", deviceJson)

        val graphics = data.gl?.let { gl ->
            JSONObject().apply {
                put("contextVersion", gl.contextVersion)
                put("glVersion", gl.glVersion)
                put("glslVersion", gl.glslVersion)
                put("renderer", gl.renderer)
                put("vendor", gl.vendor)
                put("eglVendor", gl.eglVendor)
                put("eglVersion", gl.eglVersion)
                put("maxTextureSize", gl.maxTextureSize)
                put("extensions", JSONArray(gl.extensions))
            }
        }
        root.put("graphics", graphics ?: JSONObject.NULL)

        val gyro = JSONObject().apply {
            put("classification", data.gyro.kind.name)
            put("sensorName", data.gyro.name ?: JSONObject.NULL)
            put("sensorVendor", data.gyro.vendor ?: JSONObject.NULL)
            put("sensorVersion", data.gyro.version ?: JSONObject.NULL)
            put("stringType", data.gyro.stringType ?: JSONObject.NULL)
            put("allGyroscopeSensorNames", JSONArray(data.gyro.allGyroscopeSensorNames))
            put("vendorOrSoftwareNamedSensors", JSONArray(data.gyro.softwareNamedSensors))
            put("uncalibratedGyroPresent", data.gyro.uncalibratedPresent)
        }
        root.put("gyroscope", gyro)

        val sensors = JSONArray()
        data.sensors.forEach { sensor ->
            sensors.put(JSONObject().apply {
                put("type", sensor.typeLabel)
                put("stringType", sensor.stringType)
                put("typeInt", sensor.typeInt)
                put("name", sensor.name)
                put("vendor", sensor.vendor)
                put("version", sensor.version)
                put("maxRateHz", sensor.maxRateHz.toDouble())
                put("maxRange", sensor.maxRange.toDouble())
                put("resolution", sensor.resolution.toDouble())
                put("reportingMode", sensor.reportingMode)
                put("wakeUp", sensor.isWakeUp)
            })
        }
        root.put("sensors", sensors)

        root.put("liveFrameStats", frameStatsJson(data.liveStats))

        val vr = JSONArray()
        data.vrResults.forEach { result ->
            vr.put(JSONObject().apply {
                put("scene", result.scene)
                put("frames", result.frames)
                put("fps", result.fps)
                put("avgMs", result.avgMs)
                put("p95Ms", result.p95Ms)
                put("maxMs", result.maxMs)
                put("delayedFrames", result.delayedFrames)
                put("delayedPercent", result.delayedPercent)
                put("viewport", result.viewport)
            })
        }
        root.put("vrSuite", vr)
        root.put("vrEyeNote", data.vrEyeNote)
        root.put("headTrackingClaim", "Not verified. Head tracking is not implemented in Phase 1.")

        data.runtime?.let { runtime ->
            root.put("runtime", JSONObject().apply {
                put("pssMb", runtime.pssMb)
                put("graphicsMb", runtime.graphicsMb)
                put("javaHeapUsedMb", runtime.javaHeapUsedMb)
                put("javaHeapMaxMb", runtime.javaHeapMaxMb)
                put("nativeHeapMb", runtime.nativeHeapMb)
                put("thermalStatus", runtime.thermalStatus)
                put("thermalLabel", runtime.thermalLabel)
                put("batteryTempC", runtime.batteryTempC ?: JSONObject.NULL)
                put("charging", runtime.charging)
            })
        }

        val folder = deviceFolder(context, data.device)
        val file = File(folder, "diagnostics-${data.timestamp}.json")
        file.writeText(root.toString(2), Charsets.UTF_8)
        return file
    }

    fun writeText(context: Context, data: ReportData): File {
        val folder = deviceFolder(context, data.device)
        val file = File(folder, "diagnostics-${data.timestamp}.txt")
        file.writeText(summaryText(data), Charsets.UTF_8)
        return file
    }

    fun writePng(context: Context, device: DeviceInfo, bitmap: Bitmap, stamp: String): File {
        val folder = deviceFolder(context, device)
        val file = File(folder, "frame-$stamp.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file
    }

    fun summaryText(data: ReportData): String = buildString {
        val d = data.device
        appendLine("ZINISTER OS · DIAGNOSTICS LAB")
        appendLine("Phase 1 report · ${data.timestamp} · app ${data.appVersion}")
        appendLine("All values were measured on this phone in this run. Capabilities are not hardcoded.")
        appendLine()
        appendLine("DEVICE")
        appendLine("  ${d.manufacturer} ${d.model} (${d.deviceName()})")
        appendLine("  Android ${d.androidRelease} · API ${d.sdkInt} · patch ${d.securityPatch}")
        appendLine("  SoC: ${d.soc}")
        appendLine("  CPU: ${d.cpuCores} cores · ${d.cpuMaxFreqMhz} · ${d.cpuInfoModel}")
        appendLine("  ABI: ${d.supportedAbis}")
        appendLine("  RAM: ${d.totalRamMb} MB total · ${d.availRamMb} MB available · heap limit ${d.appHeapLimitMb} MB")
        appendLine("  Display: ${d.displayWidthPx}×${d.displayHeightPx} px · ${fmt(d.refreshRateHz)} Hz · ${d.densityDpi} dpi")
        appendLine("  Modes: ${d.supportedDisplayModes}")
        appendLine("  Storage: ${d.freeStorageMb} MB free of ${d.totalStorageMb} MB")
        appendLine()
        appendLine("GYROSCOPE")
        appendLine("  Classification: ${data.gyro.kind.name}")
        appendLine("  Sensor: ${data.gyro.name ?: "none"} · vendor ${data.gyro.vendor ?: "n/a"} · version ${data.gyro.version ?: "n/a"}")
        appendLine("  All gyroscope sensors: ${data.gyro.allGyroscopeSensorNames.joinToString("; ").ifBlank { "none" }}")
        appendLine("  Vendor/software-named sensors: ${data.gyro.softwareNamedSensors.joinToString("; ").ifBlank { "none" }}")
        appendLine("  Head tracking: not implemented in Phase 1 and not verified.")
        appendLine()
        appendLine("SENSORS (${data.sensors.size})")
        data.sensors.forEach { s ->
            appendLine("  ${s.typeLabel}: ${s.name} · ${s.vendor} · v${s.version} · max ${fmtRate(s.maxRateHz)} · range ${fmt(s.maxRange)} · res ${fmt(s.resolution)} · ${s.reportingMode}${if (s.isWakeUp) " · wake-up" else ""}")
        }
        appendLine()
        appendLine("GRAPHICS")
        val gl = data.gl
        if (gl == null) {
            appendLine("  Not collected yet (GL preview had not started).")
        } else {
            appendLine("  OpenGL ES context requested: ${gl.contextVersion}")
            appendLine("  GL version: ${gl.glVersion}")
            appendLine("  GLSL version: ${gl.glslVersion}")
            appendLine("  GPU renderer: ${gl.renderer}")
            appendLine("  GPU vendor: ${gl.vendor}")
            appendLine("  EGL vendor/version: ${gl.eglVendor} · ${gl.eglVersion}")
            appendLine("  Max texture size: ${gl.maxTextureSize} px")
            appendLine("  Extensions (${gl.extensions.size}): ${gl.extensions.joinToString(" ")}")
        }
        appendLine()
        appendLine("LIVE FRAME STATS (last window while preview ran)")
        appendLine("  ${frameStatsLine(data.liveStats)}")
        data.runtime?.let { r ->
            appendLine()
            appendLine("RUNTIME")
            appendLine("  PSS ${fmt(r.pssMb)} MB · graphics ${fmt(r.graphicsMb)} MB · Java heap ${fmt(r.javaHeapUsedMb)} / ${fmt(r.javaHeapMaxMb)} MB · native ${fmt(r.nativeHeapMb)} MB")
            appendLine("  Thermal: ${r.thermalLabel} (${r.thermalStatus}) · battery ${r.batteryTempC?.let { fmt(it) + " °C" } ?: "not reported"} · ${if (r.charging) "charging" else "not charging"}")
        }
        appendLine()
        appendLine("VR STEREO SUITE")
        if (data.vrResults.isEmpty()) {
            appendLine("  Not run yet.")
        } else {
            data.vrResults.forEach { result ->
                appendLine("  ${result.scene}: ${frameStatsLine(resultStats(result))}")
                appendLine("    viewport: ${result.viewport}")
            }
            if (data.vrEyeNote.isNotBlank()) appendLine("  Eye targets: ${data.vrEyeNote}")
            val mono = data.vrResults.firstOrNull { it.scene == "Mono quad" }
            val split = data.vrResults.firstOrNull { it.scene == "Stereo split" }
            val lens = data.vrResults.firstOrNull { it.scene == "Stereo + lens" }
            if (mono != null && split != null) {
                appendLine("  Stereo split cost vs mono: ${signed(split.avgMs - mono.avgMs)} ms avg, ${signed(split.fps - mono.fps)} FPS")
            }
            if (mono != null && lens != null) {
                appendLine("  Stereo + lens cost vs mono: ${signed(lens.avgMs - mono.avgMs)} ms avg, ${signed(lens.fps - mono.fps)} FPS")
            }
        }
        appendLine()
        appendLine("Files are saved per device under Android/data/os.zinister.app/files/reports/.")
    }

    private fun DeviceInfo.deviceName(): String = device

    private fun frameStatsLine(stats: FrameStats): String {
        if (stats.frames == 0) return "no frames measured"
        return "FPS ${fmt(stats.fps)} · avg ${fmt(stats.avgMs)} ms · P95 ${fmt(stats.p95Ms)} ms · max ${fmt(stats.maxMs)} ms · delayed ${stats.delayedFrames}/${stats.frames} (${fmt(stats.delayedPercent)}%) · frames ${stats.frames}"
    }

    private fun resultStats(result: DiagGlView.SceneResult): FrameStats = FrameStats(
        frames = result.frames,
        durationMs = 0.0,
        fps = result.fps,
        avgMs = result.avgMs,
        p95Ms = result.p95Ms,
        maxMs = result.maxMs,
        delayedFrames = result.delayedFrames,
        delayedPercent = result.delayedPercent,
    )

    private fun frameStatsJson(stats: FrameStats): JSONObject = JSONObject().apply {
        put("frames", stats.frames)
        put("durationMs", stats.durationMs)
        put("fps", stats.fps)
        put("avgMs", stats.avgMs)
        put("p95Ms", stats.p95Ms)
        put("maxMs", stats.maxMs)
        put("delayedFrames", stats.delayedFrames)
        put("delayedPercent", stats.delayedPercent)
    }

    private fun fmt(value: Double): String = String.format(Locale.US, "%.2f", value)

    private fun fmt(value: Float): String = String.format(Locale.US, "%.2f", value)

    private fun fmtRate(value: Float): String =
        if (value > 0f) String.format(Locale.US, "%.0f Hz", value) else "not declared"

    private fun signed(value: Double): String =
        (if (value >= 0.0) "+" else "-") + String.format(Locale.US, "%.2f", kotlin.math.abs(value))
}
