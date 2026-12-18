package com.bfl.bflwh.data.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrinterHostStatusTest {

    private val stx = '\u0002'
    private val etx = '\u0003'

    /** A ~HS answer: string 1 (paper out = b, pause = c), string 2 (head up = o, ribbon out = p, thermal transfer = q). */
    private fun answer(paperOut: Int = 0, pause: Int = 0, headUp: Int = 0, ribbonOut: Int = 0, thermalTransfer: Int = 0) =
        "${stx}030,$paperOut,$pause,1245,000,0,0,0,000,0,0,0$etx\r\n" +
            "${stx}001,0,$headUp,$ribbonOut,$thermalTransfer,2,4,0,00000000,1,000$etx\r\n" +
            "${stx}1234,0$etx\r\n"

    @Test
    fun `ready printer has no problem`() {
        val s = PrinterHostStatus.parse(answer())!!
        assertEquals(PrinterHostStatus.READY, s.code)
        assertNull(s.problem)
    }

    @Test
    fun `out of labels is reported`() {
        val s = PrinterHostStatus.parse(answer(paperOut = 1))!!
        assertEquals(PrinterHostStatus.PAPER_OUT, s.code)
        assertEquals("Printer is out of labels. Please reload labels.", s.problem)
    }

    @Test
    fun `paused is reported`() {
        val s = PrinterHostStatus.parse(answer(pause = 1))!!
        assertEquals(PrinterHostStatus.PAUSED, s.code)
        assertEquals("Printer is paused. Please check the printer.", s.problem)
    }

    @Test
    fun `open head wins over paper out and pause`() {
        assertEquals(PrinterHostStatus.HEAD_OPEN, PrinterHostStatus.parse(answer(paperOut = 1, pause = 1, headUp = 1))!!.code)
    }

    @Test
    fun `ribbon out counts only in thermal transfer mode`() {
        assertEquals(PrinterHostStatus.READY, PrinterHostStatus.parse(answer(ribbonOut = 1))!!.code)
        assertEquals(PrinterHostStatus.RIBBON_OUT, PrinterHostStatus.parse(answer(ribbonOut = 1, thermalTransfer = 1))!!.code)
    }

    @Test
    fun `answer arriving in pieces is complete only with two strings`() {
        val full = answer(paperOut = 1)
        val firstOnly = full.substring(0, full.indexOf(etx) + 1)
        assertFalse(PrinterHostStatus.isComplete(firstOnly))
        assertNull(PrinterHostStatus.parse(firstOnly))
        assertTrue(PrinterHostStatus.isComplete(full))
    }

    @Test
    fun `no answer or garbage is unknown, never ready`() {
        assertNull(PrinterHostStatus.parse(""))
        assertNull(PrinterHostStatus.parse("OK\r\n"))
        assertNull(PrinterHostStatus.parse("${stx}a,b${etx}${stx}c,d${etx}"))
    }

    @Test
    fun `query is the ZPL host status command`() {
        assertEquals("~HS", PrinterHostStatus.QUERY.trim())
    }
}
