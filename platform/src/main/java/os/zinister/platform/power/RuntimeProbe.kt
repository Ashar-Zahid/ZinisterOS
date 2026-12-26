package os.zinister.platform.power

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import android.os.PowerManager

data class RuntimeSnapshot(
    val pssMb: Double,
    val graphicsMb: Double,
    val javaHeapUsedMb: Double,
    val javaHeapMaxMb: Double,
    val nativeHeapMb: Double,
    val thermalStatus: Int,
    val thermalLabel: String,
    val batteryTempC: Double?,
    val charging: Boolean,
)

class RuntimeProbe(private val context: Context) {
    private val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val runtime = Runtime.getRuntime()
    private val mb = 1024.0 * 1024.0

    fun snapshot(): RuntimeSnapshot {
        val memoryInfo = Debug.MemoryInfo()
        runCatching { Debug.getMemoryInfo(memoryInfo) }
        val pssMb = memoryInfo.totalPss / 1024.0
        val graphicsMb = (memoryInfo.getMemoryStat("summary.graphics")?.toLongOrNull() ?: 0L) / 1024.0
        val javaUsed = (runtime.totalMemory() - runtime.freeMemory()) / mb
        val javaMax = runtime.maxMemory() / mb
        val nativeHeap = Debug.getNativeHeapAllocatedSize() / mb
        val thermal = power.currentThermalStatus
        var batteryTempC: Double? = null
        var charging = false
        runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (intent != null) {
                val tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                if (tenths != Int.MIN_VALUE) batteryTempC = tenths / 10.0
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
            }
        }
        return RuntimeSnapshot(
            pssMb = pssMb,
            graphicsMb = graphicsMb,
            javaHeapUsedMb = javaUsed,
            javaHeapMaxMb = javaMax,
            nativeHeapMb = nativeHeap,
            thermalStatus = thermal,
            thermalLabel = thermalLabel(thermal),
            batteryTempC = batteryTempC,
            charging = charging,
        )
    }

    fun thermalLabel(status: Int): String = when (status) {
        PowerManager.THERMAL_STATUS_NONE -> "None"
        PowerManager.THERMAL_STATUS_LIGHT -> "Light"
        PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
        PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
        PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
        else -> "Unknown ($status)"
    }
}
