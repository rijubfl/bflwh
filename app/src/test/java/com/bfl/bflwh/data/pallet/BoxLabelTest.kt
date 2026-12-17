package com.bfl.bflwh.data.pallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class BoxLabelTest {

    private fun data(
        box: String = "AELOC7589-507886/002/001",
        remarks: String = "DRYU9885914",
        po: String = "507886"
    ) = BoxLabelData(
        containerNo = "AELOC7589",
        boxNo = box,
        palletNo = "AELOC7589-507886/002",
        poNo = po,
        remarks = remarks,
        userName = "3725",
        buildTime = LocalDateTime.of(2026, 12, 16, 10, 46, 45)
    )

    /** The ^FD data of the ^BC (Code 128) field. */
    private fun barcodeData(zpl: String): String =
        Regex("""\^BCN[^\^]*\^FD([^\^]*)\^FS""").find(zpl)!!.groupValues[1]

    @Test
    fun `barcode encodes the complete box number, not the pallet number`() {
        val zpl = BoxLabel.zpl(data())
        assertEquals("AELOC7589-507886/002/001", barcodeData(zpl))
        assertEquals(1, Regex("""\^BC""").findAll(zpl).count())
        assertTrue(zpl.startsWith("^XA"))
        assertTrue(zpl.trimEnd().endsWith("^XZ"))
    }

    @Test
    fun `longest generated box number prints whole in the barcode`() {
        // 20-character pallet (KNBBoxes.palletno limit) + "/1000".
        val box = PalletNumbers.formatBox("AEINT9140-488040/999", 1000)
        assertNull(BoxLabel.boxProblem(box))
        assertEquals("AEINT9140-488040/999/1000", barcodeData(BoxLabel.zpl(data(box = box))))
    }

    @Test
    fun `label fields follow the reference layout`() {
        val zpl = BoxLabel.zpl(data())
        listOf(
            "BRANDS FOR LESS", "AELOC7589", "Logistics Box No",
            "^FDAELOC7589-507886/002/001^FS", "Pallet no:", "AELOC7589-507886/002",
            "Remarks :", "DRYU9885914", "User :", "3725", "PoNo :", "507886",
            "Build Date :", "16/12/2026  10:46:45"
        ).forEach { assertTrue("missing $it", zpl.contains(it)) }
        assertFalse(zpl.contains("Logistics Pallet No"))
        assertFalse(zpl.contains("Group:"))
        // Box No (large, y 418) above the Pallet No line (y 548).
        assertTrue(zpl.indexOf("^FO0,418") < zpl.indexOf("Pallet no:"))
    }

    @Test
    fun `same label size, barcode height and one copy as the pallet sticker`() {
        val zpl = BoxLabel.zpl(data())
        assertTrue(zpl.contains("^PW799\n^LL799"))
        assertTrue(zpl.contains("^BY2,3,202^FO"))
        assertTrue(zpl.contains("^PQ1,0,1,Y"))
    }

    @Test
    fun `no PO, no remarks`() {
        val zpl = BoxLabel.zpl(data(box = "AELOC7589/002/001", remarks = "", po = ""))
        assertEquals("AELOC7589/002/001", barcodeData(zpl))
        assertFalse(zpl.contains("PoNo :"))
        assertFalse(zpl.contains("Remarks :"))
    }

    @Test
    fun `scanned supplier box numbers print as they are`() {
        listOf("10", "AEINT9516-0010", "AELOC7589-507886/002/001").forEach { box ->
            assertNull(BoxLabel.boxProblem(box))
            assertEquals(box, barcodeData(BoxLabel.zpl(data(box = box))))
        }
        // 35 characters (KNBBoxes.Boxno limit) still fits with 1-dot bars.
        assertNull(BoxLabel.boxProblem("X".repeat(35)))
    }

    @Test
    fun `free text cannot inject printer commands`() {
        val zpl = BoxLabel.zpl(data(remarks = "A^XZ~JR\\B"))
        assertTrue(zpl.contains("A\\5EXZ\\7EJR\\5CB"))
        assertEquals(1, Regex("""\^XZ""").findAll(zpl).count())
    }

    @Test
    fun `box numbers with control characters are refused`() {
        listOf("AB^XZ", "AB~JR", "AB>5", "AB\\C", "").forEach { assertNotNull(it, BoxLabel.boxProblem(it)) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zpl refuses a box number that cannot be a barcode`() {
        BoxLabel.zpl(data(box = "AB>5"))
    }
}
