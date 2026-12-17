package com.bfl.bflwh.data.pallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun `pallet scan must match the generated number exactly`() {
        assertTrue(PalletNumbers.matchesScan("AEINT7859-523012/001", "AEINT7859-523012/001"))
        assertTrue(PalletNumbers.matchesScan("  aeint7859-523012/001\r\n", "AEINT7859-523012/001")) // scanner suffix
        assertFalse(PalletNumbers.matchesScan("AEINT7859-523012/01", "AEINT7859-523012/001"))      // zero dropped
        assertFalse(PalletNumbers.matchesScan("AEINT7859523012/001", "AEINT7859-523012/001"))      // hyphen dropped
        assertFalse(PalletNumbers.matchesScan("AEINT7859-523012/002", "AEINT7859-523012/001"))
        assertFalse(PalletNumbers.matchesScan("AEINT7859-523012/001/001", "AEINT7859-523012/001")) // a box label
        assertFalse(PalletNumbers.matchesScan("", ""))
    }

    @Test
    fun `generated box numbers are pallet slash seq`() {
        assertEquals("AEINT7859-523012/001/001", PalletNumbers.formatBox("AEINT7859-523012/001", 1))
        assertEquals("AEINT7859-523012/001/027", PalletNumbers.formatBox("AEINT7859-523012/001", 27))
        assertEquals("AEINT7859-523012/001/1000", PalletNumbers.formatBox("AEINT7859-523012/001", 1000))
    }

    @Test
    fun `box sequence counts only boxes of that pallet`() {
        val pallet = "AEINT9140-488040/027"
        assertEquals(8, PalletNumbers.boxSequenceOf(pallet, "AEINT9140-488040/027/008"))
        assertNull(PalletNumbers.boxSequenceOf(pallet, "AEINT9140-488040/027"))        // the pallet itself
        assertNull(PalletNumbers.boxSequenceOf(pallet, "AEINT9140-488040/028/008"))    // other pallet
        assertNull(PalletNumbers.boxSequenceOf(pallet, "AEINT9140-488040/0271/008"))   // other pallet, longer suffix
        assertNull(PalletNumbers.boxSequenceOf(pallet, "AEINT9140-488040/027/008/1"))  // extra part
        assertNull(PalletNumbers.boxSequenceOf(pallet, "12345"))                       // supplier box
        val existing = listOf("AEINT9140-488040/027/001", "AEINT9140-488040/027/009", "AEINT9140-488040/028/050", "77")
        assertEquals(10, PalletNumbers.nextBoxSequence(pallet, existing))
        assertEquals(1, PalletNumbers.nextBoxSequence(pallet, emptyList()))
        assertEquals(1000, PalletNumbers.nextBoxSequence(pallet, listOf("AEINT9140-488040/027/999")))
    }

    @Test
    fun `generated box fits KNBBoxes Boxno varchar 35`() {
        // Longest pallet (20) + "/1000" = 25 characters.
        assertTrue(PalletNumbers.formatBox("AEINT9140-488040/999", 1000).length <= PalletNumbers.MAX_BOX_LENGTH)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `sequence starts at 1`() {
        PalletNumbers.format("AEINT9140", "", 0)
    }
}
