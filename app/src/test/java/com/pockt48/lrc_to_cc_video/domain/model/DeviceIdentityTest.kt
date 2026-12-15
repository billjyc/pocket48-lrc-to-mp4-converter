package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** DeviceIdentity 的字段相等性与设备区分。 */
class DeviceIdentityTest {

    @Test
    fun sameFieldsProduceTheSameDeviceIdentity() {
        val device = DeviceIdentity(manufacturer = "HUAWEI", model = "NOH-AN00", androidApi = 31)

        assertEquals("HUAWEI", device.manufacturer)
        assertEquals("NOH-AN00", device.model)
        assertEquals(31, device.androidApi)
        assertEquals(device, DeviceIdentity("HUAWEI", "NOH-AN00", 31))
    }

    @Test
    fun differentDevicesAreDistinguished() {
        val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)

        assertNotEquals(device, DeviceIdentity("HUAWEI", "NOH-AN00", 32))
        assertNotEquals(device, DeviceIdentity("HUAWEI", "PGFM10", 31))
        assertNotEquals(device, DeviceIdentity("Google", "NOH-AN00", 31))
    }
}
