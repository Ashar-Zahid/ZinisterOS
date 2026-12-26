package os.zinister.spatial.tracking

import org.junit.Assert.assertEquals
import org.junit.Test

class GyroClassifierTest {

    @Test
    fun nullSensorIsNone() {
        assertEquals(GyroKind.NONE, GyroClassifier.classify(null))
    }

    @Test
    fun oemPseudoGyroIsNotPhysical() {
        val sensor = GyroDescriptor(
            name = "oem-pseudo-gyro",
            vendor = "OEM",
            stringType = "android.sensor.gyroscope",
            version = 1,
        )
        assertEquals(GyroKind.VENDOR_PSEUDO, GyroClassifier.classify(sensor))
    }

    @Test
    fun virtualOrSoftwareGyroIsPseudo() {
        val virtual = GyroDescriptor("Virtual Gyroscope", "Google", "android.sensor.gyroscope", 3)
        val software = GyroDescriptor("Gyroscope", "Software Fusion", "android.sensor.gyroscope", 1)
        assertEquals(GyroKind.VENDOR_PSEUDO, GyroClassifier.classify(virtual))
        assertEquals(GyroKind.VENDOR_PSEUDO, GyroClassifier.classify(software))
    }

    @Test
    fun typicalHardwareNameIsReportedNotPseudo() {
        val sensor = GyroDescriptor(
            name = "BMI160 Gyroscope",
            vendor = "Bosch",
            stringType = "android.sensor.gyroscope",
            version = 1,
        )
        assertEquals(GyroKind.REPORTED_NOT_PSEUDO, GyroClassifier.classify(sensor))
    }
}
