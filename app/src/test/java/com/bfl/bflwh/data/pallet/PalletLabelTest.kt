package com.bfl.bflwh.data.pallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class PalletLabelTest {

    private fun data(
        pallet: String = "AEINT9140-488040/027",
        group: String = "SCOTCH & SODA - MEN - MENS BACKPACKS",
        remarks: String = "DRYU9885914"
    ) = PalletLabelData(
        containerNo = "AEINT9140",
        palletNo = pallet,
        poNo = "488040",
        groupName = group,
        remarks = remarks,
        userName = "3725",
        buildTime = LocalDateTime.of(2026, 12, 7, 11, 10, 2)
    )

    /** The ^FD data of the ^BC (Code 128) field. */
    private fun barcodeData(zpl: String): String =
        Regex("""\^BCN[^\^]*\^FD([^\^]*)\^FS""").find(zpl)!!.groupValues[1]

    @Test
    fun `barcode encodes the exact pallet number`() {
        val zpl = PalletLabel.zpl(data())
        assertEquals("AEINT9140-488040/027", barcodeData(zpl))
        assertTrue(zpl.startsWith("^XA"))
        assertTrue(zpl.trimEnd().endsWith("^XZ"))
        // Human-readable pallet number under the barcode, same text.
        assertTrue(zpl.contains("^FDAEINT9140-488040/027^FS"))
    }

    @Test
    fun `label fields come from the data`() {
        val zpl = PalletLabel.zpl(data())
        listOf("BRANDS FOR LESS", "AEINT9140", "Logistics Pallet No", "Group:", "Remarks:", "DRYU9885914",
            "User:", "3725", "PO:", "488040", "Build Date:", "07/12/2026  11:10:02").forEach {
            assertTrue("missing $it", zpl.contains(it))
        }
    }

    @Test
    fun `two copies with a group, one without (legacy rule)`() {
        assertTrue(PalletLabel.zpl(data()).contains("^PQ2,0,1,Y"))
        val noGroup = PalletLabel.zpl(data(group = ""))
        assertTrue(noGroup.contains("^PQ1,0,1,Y"))
        assertFalse(noGroup.contains("Group:"))
    }

    @Test
    fun `barcode and quiet zones fit the 799 dot label`() {
        listOf("AEINT9140/001", "AELOC2772/1000", "AEINT9140-488040/999", "AEINT9140-488040/027").forEach { p ->
            val m = PalletLabel.barcodeModuleWidth(p)
            assertTrue("$p module $m", m in 2..4)
            assertTrue("$p does not fit", (PalletLabel.code128Modules(p) + 20) * m <= PalletLabel.WIDTH)
        }
        // Short numbers keep the legacy bar width 4.
        assertEquals(4, PalletLabel.barcodeModuleWidth("AEINT9140/001"))
        // 20 characters: 255 modules, width 4 (legacy) would be 1020 dots wide.
        assertEquals(2, PalletLabel.barcodeModuleWidth("AEINT9140-488040/027"))
    }

    @Test
    fun `free text cannot inject printer commands`() {
        val zpl = PalletLabel.zpl(data(remarks = "A^XZ~JR\\B"))
        assertTrue(zpl.contains("A\\5EXZ\\7EJR\\5CB"))
        // Only the label's own start / end commands.
        assertEquals(1, Regex("""\^XZ""").findAll(zpl).count())
    }

    @Test
    fun `long group is condensed or cut to stay on the label`() {
        val long = "X".repeat(100)
        val zpl = PalletLabel.zpl(data(group = long))
        val groupField = Regex("""\^FT226,554\^A0N,39,(\d+)\^FH\\\^FD([^\^]*)\^FS""").find(zpl)!!
        val width = groupField.groupValues[1].toInt()
        val text = groupField.groupValues[2]
        assertTrue(text.length < long.length)
        assertTrue(PalletLabel.estimatedWidth(text, width) <= PalletLabel.WIDTH - 16 - 226)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pallet number with other characters is refused`() {
        PalletLabel.zpl(data(pallet = "AEINT9140>5/001"))
    }
}
