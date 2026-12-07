package com.bfl.bflwh.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceInfoTest {

    @Test
    fun `honeywell mac property is formatted with colons`() {
        assertEquals("0C:23:69:70:C0:21", DeviceInfo.formatMac("0c236970c021"))
    }

    @Test
    fun `already formatted mac is normalised`() {
        assertEquals("0C:23:69:70:C0:21", DeviceInfo.formatMac("0c:23:69:70:c0:21"))
    }

    @Test
    fun `empty, all-zero or malformed values become empty`() {
        assertEquals("", DeviceInfo.formatMac(null))
        assertEquals("", DeviceInfo.formatMac(""))
        assertEquals("", DeviceInfo.formatMac("000000000000"))
        assertEquals("", DeviceInfo.formatMac("0c2369"))
    }
}
