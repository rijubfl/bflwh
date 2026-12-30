package com.bfl.bflwh.data

import com.bfl.bflwh.data.pallet.BoxLabel
import com.bfl.bflwh.data.pallet.BoxLabelData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class BoxFromTransferNumberTest {

    private fun next(prefix: String, year: Int, last: String?) = BoxFromTransferRepository.nextBoxNo(prefix, year, last)

    @Test
    fun `first box of a year`() {
        assertEquals("U26/000001", next("U", 2026, null))
        assertEquals("U27/000001", next("U", 2027, null))
    }

    @Test
    fun `continues after the last number, with the warehouse prefix`() {
        assertEquals("U26/331375", next("U", 2026, "U26/331374"))
        assertEquals("S26/418091", next("S", 2026, "S26/418090"))
        assertEquals("U26/000001", next(" ", 2026, null))
    }

    @Test
    fun `numbers used up`() {
        assertEquals("U26/999999", next("U", 2026, "U26/999998"))
        assertThrows(IllegalStateException::class.java) { next("U", 2026, "U26/999999") }
    }

    @Test
    fun `sticker shows the transfer and shop, barcode is the box number`() {
        val zpl = BoxLabel.zpl(
            BoxLabelData(
                containerNo = "FH0810106", boxNo = "S26/418090", palletNo = "BFLKSAR1", palletCaption = "Shop :", poNo = "",
                remarks = BoxFromTransferRepository.REMARKS, userName = "11242", buildTime = LocalDateTime.of(2026, 12, 30, 10, 31, 36)
            )
        )
        listOf("^BCN,202,N,N,N^FDS26/418090^FS", "FH0810106", "Shop :", "BFLKSAR1", "30/12/2026  10:31:36")
            .forEach { assertTrue("missing $it", zpl.contains(it)) }
        assertFalse(zpl.contains("Pallet no:"))
    }
}
