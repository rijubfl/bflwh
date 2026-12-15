package com.bfl.bflwh.data.pallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PalletNumbersTest {

    @Test
    fun `first pallet of a container is 001`() {
        assertEquals("AEINT9140-488040/001", PalletNumbers.format("AEINT9140", "488040", PalletNumbers.nextSequence(emptyList())))
    }

    @Test
    fun `without PO the pallet is container slash seq`() {
        assertEquals("AEINT9140/001", PalletNumbers.format("aeint9140 ", "  ", 1))
    }

    @Test
    fun `sequence is shared by all POs of the container`() {
        val existing = listOf("AEINT9140-488040/001", "AEINT9140-488040/002")
        assertEquals("AEINT9140-488041/003", PalletNumbers.format("AEINT9140", "488041", PalletNumbers.nextSequence(existing)))
    }

    @Test
    fun `999 is followed by 1000, never cut to 3 digits`() {
        val next = PalletNumbers.nextSequence(listOf("AELOC2772/998", "AELOC2772/999"))
        assertEquals(1000, next)
        assertEquals("AELOC2772/1000", PalletNumbers.format("AELOC2772", "", next))
        // Legacy RIGHT(PalletNo, 3) would read "000" here and restart at 1.
        assertEquals(1001, PalletNumbers.nextSequence(listOf("AELOC2772/1000")))
    }

    @Test
    fun `suffix is read after the last slash`() {
        assertEquals(27, PalletNumbers.sequenceOf("AEINT9140-488040/027"))
        assertEquals(1000, PalletNumbers.sequenceOf("AELOC2772/1000"))
        assertEquals(5, PalletNumbers.sequenceOf("KNB5819/05"))       // legacy 2-digit pallets
        assertEquals(645, PalletNumbers.sequenceOf(" AELOC4647-371167/645 "))
    }

    @Test
    fun `legacy and malformed values are ignored`() {
        assertNull(PalletNumbers.sequenceOf("8524180314"))           // legacy number without '/'
        assertNull(PalletNumbers.sequenceOf("AEINT9140/"))
        assertNull(PalletNumbers.sequenceOf("AEINT9140/12A"))
        assertNull(PalletNumbers.sequenceOf("AEINT9140/-5"))
        assertNull(PalletNumbers.sequenceOf("AEINT9140/99999999999")) // does not fit an Int
        val next = PalletNumbers.nextSequence(listOf("8524180314", "AEINT9140/", "AEINT9140/12A", "AEINT9140-488040/004"))
        assertEquals(5, next)
    }

    @Test
    fun `container and PO must be letters and digits`() {
        assertNull(PalletNumbers.containerProblem("AEINT9140"))
        assertNotNull(PalletNumbers.containerProblem(""))
        assertNotNull(PalletNumbers.containerProblem("AEINT-9140"))
        assertNotNull(PalletNumbers.containerProblem("AEINT/9140"))
        assertNotNull(PalletNumbers.containerProblem("AEINT914012")) // 11 > UsaPallets.Contno varchar(10)
        assertNull(PalletNumbers.poProblem(""))
        assertNull(PalletNumbers.poProblem("488040"))
        assertNotNull(PalletNumbers.poProblem("4880/40"))
        assertNotNull(PalletNumbers.poProblem("4880-40"))
    }

    @Test
    fun `pallet must fit KNBBoxes palletno varchar 20`() {
        assertNull(PalletNumbers.palletProblem("AEINT9140-488040/999"))  // 20 characters
        assertNotNull(PalletNumbers.palletProblem("AEINT9140-488040/1000")) // 21: refused, never cut
    }

    @Test(expected = IllegalArgumentException::class)
    fun `sequence starts at 1`() {
        PalletNumbers.format("AEINT9140", "", 0)
    }
}
