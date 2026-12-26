package os.zinister.platform.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import os.zinister.spatial.tracking.GyroClassifier
import os.zinister.spatial.tracking.GyroDescriptor
import os.zinister.spatial.tracking.GyroKind

data class SensorRow(
    val typeInt: Int,
    val typeLabel: String,
    val stringType: String,
    val name: String,
    val vendor: String,
    val version: Int,
    val maxRateHz: Float,
    val maxRange: Float,
    val resolution: Float,
    val reportingMode: String,
    val isWakeUp: Boolean,
)

data class GyroReport(
    val kind: GyroKind,
    val name: String?,
    val vendor: String?,
    val version: Int?,
    val stringType: String?,
    val allGyroscopeSensorNames: List<String>,
    val softwareNamedSensors: List<String>,
    val uncalibratedPresent: Boolean,
)

data class LiveReading(
    val x: Float,
    val y: Float,
    val z: Float,
    val available: Boolean,
    val updatedAtMs: Long,
)

class LiveSensorSession(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accel = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val mag = manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val gyro = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    @Volatile
    var accelReading = LiveReading(0f, 0f, 0f, false, 0L)
        private set

    @Volatile
    var magReading = LiveReading(0f, 0f, 0f, false, 0L)
        private set

    @Volatile
    var gyroReading = LiveReading(0f, 0f, 0f, false, 0L)
        private set

    val hasAccelerometer: Boolean get() = accel != null
    val hasMagnetometer: Boolean get() = mag != null
    val hasGyroscope: Boolean get() = gyro != null

    fun start() {
        accel?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        mag?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        gyro?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stop() {
        manager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        val reading = LiveReading(
            x = v.getOrElse(0) { 0f },
            y = v.getOrElse(1) { 0f },
            z = v.getOrElse(2) { 0f },
            available = true,
            updatedAtMs = System.currentTimeMillis(),
        )
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> accelReading = reading
            Sensor.TYPE_MAGNETIC_FIELD -> magReading = reading
            Sensor.TYPE_GYROSCOPE -> gyroReading = reading
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

class SensorProbe(context: Context) {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    fun sensors(): List<SensorRow> = manager.getSensorList(Sensor.TYPE_ALL).map { sensor ->
        SensorRow(
            typeInt = sensor.type,
            typeLabel = shortType(sensor),
            stringType = sensor.stringType,
            name = sensor.name,
            vendor = sensor.vendor,
            version = sensor.version,
            maxRateHz = if (sensor.maxDelay > 0) 1_000_000f / sensor.maxDelay else 0f,
            maxRange = sensor.maximumRange,
            resolution = sensor.resolution,
            reportingMode = reportingModeLabel(sensor.reportingMode),
            isWakeUp = sensor.isWakeUpSensor,
        )
    }.sortedWith(compareBy({ it.typeInt }, { it.name }))

    fun gyroReport(): GyroReport {
        val gyro = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        val all = manager.getSensorList(Sensor.TYPE_ALL)
        val gyroSensors = all.filter {
            it.type == Sensor.TYPE_GYROSCOPE || it.stringType.contains("gyroscope", ignoreCase = true)
        }
        val descriptor = gyro?.let { GyroDescriptor(it.name, it.vendor, it.stringType, it.version) }
        val softwareTokens = listOf("pseudo", "virtual", "software", "fusion", "synthetic", "simulated", "emulated")
        val softwareNamed = all.filter { sensor ->
            val haystack = "${sensor.name} ${sensor.vendor}".lowercase()
            softwareTokens.any { it in haystack }
        }.map { "${shortType(it)}: ${it.name} (${it.vendor})" }
        return GyroReport(
            kind = GyroClassifier.classify(descriptor),
            name = gyro?.name,
            vendor = gyro?.vendor,
            version = gyro?.version,
            stringType = gyro?.stringType,
            allGyroscopeSensorNames = gyroSensors.map { it.name },
            softwareNamedSensors = softwareNamed,
            uncalibratedPresent = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE_UNCALIBRATED) != null,
        )
    }

    private fun shortType(sensor: Sensor): String =
        sensor.stringType.removePrefix("android.sensor.").ifBlank { "type_${sensor.type}" }

    private fun reportingModeLabel(mode: Int): String = when (mode) {
        Sensor.REPORTING_MODE_CONTINUOUS -> "continuous"
        Sensor.REPORTING_MODE_ON_CHANGE -> "on-change"
        Sensor.REPORTING_MODE_ONE_SHOT -> "one-shot"
        Sensor.REPORTING_MODE_SPECIAL_TRIGGER -> "special-trigger"
        else -> "unknown($mode)"
    }
}
