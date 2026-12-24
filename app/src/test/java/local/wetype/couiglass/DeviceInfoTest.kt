package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceInfoTest {
    @Test fun publicReleaseTakesPriorityOverCompatibilityAndFirmware() {
        val props = mapOf("ro.build.version.oplusrom.display" to "17.0.2", "ro.build.version.oplusrom" to "V17.0.0")
        assertEquals("17.0.2", DeviceInfo.colorOS("MODEL123_17.0.1.100(CN01)") { props[it].orEmpty() })
    }

    @Test fun onlyRecognizedFirmwareCanFillInMissingDisplayVersion() {
        fun read(build: String, base: String) = DeviceInfo.colorOS(build) { if (it.endsWith(".oplusrom")) base else "" }
        assertEquals("17.0.2", read("MODEL123_17.0.2.301(CN01)", "V17.0.0"))
        assertEquals("", read("other_17.0.2.301(CN01)", ""))
        assertEquals("16.0.0", read("phone_17.0.2.301(CN01)", "V16.0.0"))
        assertEquals("13.1", DeviceInfo.colorOS("") { if (it.endsWith(".opporom")) "V13.1" else "" })
    }

    @Test fun modelUsesSystemIdentityAndDoesNotDuplicateBrand() {
        assertEquals("Brand MODEL123", DeviceInfo.modelName("Brand", "MODEL123"))
        assertEquals("OPPO Find", DeviceInfo.modelName("OPPO", "OPPO Find"))
        assertEquals("", DeviceInfo.modelName("Brand", "unknown"))
    }
}
