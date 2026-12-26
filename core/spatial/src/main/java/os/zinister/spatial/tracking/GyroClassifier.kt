package os.zinister.spatial.tracking

/**
 * Heuristic classification of a gyroscope sensor reported by Android.
 *
 * Android has no public API that proves a sensor is physical hardware.
 * A gyroscope that names itself as pseudo, virtual, software, fused, and so on
 * is rejected. Any other gyroscope is reported as "not marked pseudo" and must
 * still be checked with live readings on the phone.
 */
enum class GyroKind {
    /** No gyroscope sensor is exposed at all. */
    NONE,

    /** A gyroscope is reported, but its name or vendor marks it as software or pseudo. */
    VENDOR_PSEUDO,

    /** A gyroscope is reported and not marked as pseudo. Live rotation still needs a manual check. */
    REPORTED_NOT_PSEUDO,
}

data class GyroDescriptor(
    val name: String,
    val vendor: String,
    val stringType: String,
    val version: Int,
)

object GyroClassifier {
    private val pseudoTokens = listOf(
        "pseudo",
        "virtual",
        "software",
        "fusion",
        "synthetic",
        "simulated",
        "emulated",
        "fake",
        "mock",
    )

    fun classify(sensor: GyroDescriptor?): GyroKind {
        if (sensor == null) return GyroKind.NONE
        val haystack = "${sensor.name} ${sensor.vendor} ${sensor.stringType}".lowercase()
        return if (pseudoTokens.any { it in haystack }) {
            GyroKind.VENDOR_PSEUDO
        } else {
            GyroKind.REPORTED_NOT_PSEUDO
        }
    }
}
