package com.bfl.bflwh.data.pallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class TransferBoxLabelTest {

    private val data = TransferBoxLabelData(
        boxNo = "U26/331391", quantity = 42, boxType = "R1/R1", preparedBy = "11242",
        remarks = "KSA transfer AutoBox-Create", createdAt = LocalDateTime.of(2026, 12, 30, 10, 6, 54)
    )

    @Test
    fun `size, positions, fonts and barcode of the warehouse box sticker`() {
        val zpl = TransferBoxLabel.zpl(data)
        System.getenv("BFLWH_ZPL_OUT")?.let { java.io.File(it).writeText(zpl + TransferBoxLabel.zpl(longest)) }
        listOf(
            "^PW799\n^LL799\n",
            "^FT90,119^A0N,62,74^FH\\^FDBRANDS FOR LESS^FS",
            "^BY2,3,202^FT20,362^BCN,202,N,N,N^FDU26/331391^FS",
            "^FT20,401^A@N,37,36,TT0003M_^FH\\^FDQty:^FS",
            "^FT130,401^A@N,37,36,TT0003M_^FH\\^FD42^FS",
            "^FT20,464^A0N,48,48^FH\\^FDBox No:^FS",
            "^FT250,464^A0N,48,48^FH\\^FDU26/331391^FS",
            "^FT20,540^A@N,39,38,TT0003M_^FH\\^FDBox Type :R1/R1^FS",
            "^FT20,630^A@N,34,34,TT0003M_^FH\\^FDPrepared By: 11242^FS",
            "^FT20,690^A@N,34,34,TT0003M_^FH\\^FDRemarks : KSA transfer AutoBox-Create^FS",
            "^FT20,753^A0N,45,53^FH\\^FD30/12/2026^FS",
            "^FT332,753^A0N,45,53^FH\\^FD10:06:54^FS",
            "^FT663,753^A0N,45,53^FH\\^FD***^FS",
            "^PQ1,0,1,Y\n^XZ\n"
        ).forEach { assertTrue("missing $it in\n$zpl", zpl.contains(it)) }
        listOf("ContNo", "Transfer No", "Shop Name").forEach { assertFalse(it, zpl.contains(it)) }
    }

    private val longest = data.copy(
        boxNo = "W".repeat(25), quantity = 9_999_999, boxType = "W".repeat(50),
        preparedBy = "MARIA CHRISTINA CONCEPCION VILLANUEVA-FERNANDEZ DELA CRUZ", remarks = "M".repeat(250)
    )

    @Test
    fun `the longest saved values stay on the label`() {
        val zpl = TransferBoxLabel.zpl(longest)
        val lines = Regex("\\^FT(\\d+),\\d+\\^A@N,\\d+,(\\d+),TT0003M_\\^FH\\\\\\^FD(.*?)\\^FS").findAll(zpl).toList()
        assertEquals(5, lines.size)
        lines.forEach { m ->
            val (x, width, text) = m.destructured
            assertTrue(text, x.toInt() + TransferBoxLabel.regularEms(text) * width.toInt() <= PalletLabel.WIDTH - 20)
        }
        assertTrue(zpl.contains("^FD${"W".repeat(25)}^FS"))
        assertTrue(20 + PalletLabel.code128Modules(longest.boxNo) * TransferBoxLabel.moduleWidth(longest.boxNo) < PalletLabel.WIDTH)
    }

    @Test
    fun `free text cannot start a printer command`() {
        val zpl = TransferBoxLabel.zpl(data.copy(remarks = "a^XZ~JA\\b"))
        assertTrue(zpl.contains("Remarks : a\\5EXZ\\7EJA\\5Cb^FS"))
        assertEquals(1, Regex("\\^XZ").findAll(zpl).count())
    }

    @Test
    fun `a box number that cannot be a barcode is refused`() {
        listOf("", "U26^1").forEach { no -> assertThrows(IllegalArgumentException::class.java) { TransferBoxLabel.zpl(data.copy(boxNo = no)) } }
    }
}
