package os.zinister.platform.device

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import java.io.File

data class DeviceInfo(
    val manufacturer: String,
    val model: String,
    val device: String,
    val androidRelease: String,
    val sdkInt: Int,
    val securityPatch: String,
    val soc: String,
    val supportedAbis: String,
    val cpuCores: Int,
    val cpuMaxFreqMhz: String,
    val cpuInfoModel: String,
    val totalRamMb: Long,
    val availRamMb: Long,
    val appHeapLimitMb: Long,
    val displayWidthPx: Int,
    val displayHeightPx: Int,
    val refreshRateHz: Float,
    val supportedDisplayModes: String,
    val densityDpi: Int,
    val freeStorageMb: Long,
    val totalStorageMb: Long,
)

object DeviceProbe {
    fun collect(context: Context): DeviceInfo {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        val runtime = Runtime.getRuntime()
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        val display: Display = windowManager.defaultDisplay
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(metrics)
        val mode = display.mode
        val modes = display.supportedModes.joinToString(", ") {
            "${it.physicalWidth}×${it.physicalHeight} @ ${"%.1f".format(it.refreshRate)} Hz"
        }
        val stat = StatFs(context.filesDir.absolutePath)
        val totalStorage = stat.blockCountLong * stat.blockSizeLong
        val freeStorage = stat.availableBlocksLong * stat.blockSizeLong
        val cpuInfo = runCatching { File("/proc/cpuinfo").readText() }.getOrDefault("")
        val cpuModel = Regex("Hardware\\s*:\\s*(.+)").find(cpuInfo)?.groupValues?.getOrNull(1)?.trim()
            ?: Regex("model name\\s*:\\s*(.+)").find(cpuInfo)?.groupValues?.getOrNull(1)?.trim()
            ?: "not exposed"
        val coreCount = Runtime.getRuntime().availableProcessors()
        val freqs = (0 until coreCount).mapNotNull { index ->
            runCatching {
                File("/sys/devices/system/cpu/cpu$index/cpufreq/cpuinfo_max_freq").readText().trim().toLong() / 1000L
            }.getOrNull()
        }
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim().ifBlank { "not exposed" }
        } else {
            "not exposed before Android 12"
        }
        return DeviceInfo(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            device = Build.DEVICE,
            androidRelease = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH,
            soc = soc,
            supportedAbis = Build.SUPPORTED_ABIS.joinToString(", "),
            cpuCores = coreCount,
            cpuMaxFreqMhz = if (freqs.isEmpty()) "not accessible" else "${freqs.max()} MHz (max core)",
            cpuInfoModel = cpuModel,
            totalRamMb = memoryInfo.totalMem / (1024L * 1024L),
            availRamMb = memoryInfo.availMem / (1024L * 1024L),
            appHeapLimitMb = runtime.maxMemory() / (1024L * 1024L),
            displayWidthPx = metrics.widthPixels,
            displayHeightPx = metrics.heightPixels,
            refreshRateHz = if (mode != null) mode.refreshRate else display.refreshRate,
            supportedDisplayModes = modes,
            densityDpi = metrics.densityDpi,
            freeStorageMb = freeStorage / (1024L * 1024L),
            totalStorageMb = totalStorage / (1024L * 1024L),
        )
    }
}
