package com.bfl.bflwh.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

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
}
