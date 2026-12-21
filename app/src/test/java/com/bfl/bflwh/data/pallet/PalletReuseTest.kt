package com.bfl.bflwh.data.pallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PalletReuseTest {

    /** A cancelled reservation made by app 1.13+ that was never printed: reusable unless a test changes that. */
    private fun cancelled(palletNo: String, seq: Int = PalletNumbers.sequenceOf(palletNo)!!) = PalletReuse.Reservation(
        palletNo = palletNo, seq = seq, status = "CANCELLED", printTracked = true, printRequested = false,
        printCount = 0, printed = false, verified = false, saved = false, hasBoxLabels = false, hasPrintLog = false
    )

    private fun open(palletNo: String) = cancelled(palletNo).copy(status = "OPEN")

    @Test
    fun specExample_reusesCancelledNeverPrinted() {
        val saved = listOf("AEINT7475-487827/001")
        val reservations = listOf(
            cancelled("AEINT7475-487827/002"),
            cancelled("AEINT7475-487827/003").copy(printRequested = true, printCount = 1, printed = true, hasPrintLog = true),
            open("AEINT7475-487827/004")
        )
        val r = PalletReuse.reusable(saved, reservations)
        assertEquals(2, r?.seq)
        // Formatted with the PO selected now: the sequence is shared by every PO of the container.
        assertEquals("AEINT7475-487828/002", PalletNumbers.format("AEINT7475", "487828", r!!.seq))
    }

    @Test
    fun cancelledWithoutPrint_isReused_lowestFirst() {
        val r = PalletReuse.reusable(emptyList(), listOf(cancelled("C1-P/005"), cancelled("C1-P/002"), cancelled("C1-P/003")))
        assertEquals(2, r?.seq)
    }

    @Test
    fun printSubmitted_neverReused() {
        val sent = cancelled("C1-P/002").copy(printRequested = true, printCount = 1, printed = true, hasPrintLog = true)
        assertNull(PalletReuse.reusable(emptyList(), listOf(sent)))
    }

    @Test
    fun printOutcomeUnknown_neverReused() {
        // Requested but nothing logged (reply lost, log failed): the sticker may exist.
        assertNull(PalletReuse.reusable(emptyList(), listOf(cancelled("C1-P/002").copy(printRequested = true))))
        // Only a failed attempt was logged: still not proof that nothing printed.
        assertNull(PalletReuse.reusable(emptyList(), listOf(cancelled("C1-P/002").copy(hasPrintLog = true))))
        // Made by an older app: its print requests were never recorded.
        assertNull(PalletReuse.reusable(emptyList(), listOf(cancelled("C1-P/002").copy(printTracked = false))))
    }

    @Test
    fun anyTraceOfPrinting_neverReused() {
        listOf(
            cancelled("C1-P/002").copy(printCount = 1),
            cancelled("C1-P/002").copy(printed = true),
            cancelled("C1-P/002").copy(verified = true),
            cancelled("C1-P/002").copy(hasBoxLabels = true)
        ).forEach { assertNull(it.toString(), PalletReuse.reusable(emptyList(), listOf(it))) }
    }

    @Test
    fun savedPallet_neverReused() {
        assertNull(PalletReuse.reusable(emptyList(), listOf(cancelled("C1-P/002").copy(saved = true))))
        assertNull(PalletReuse.reusable(emptyList(), listOf(cancelled("C1-P/002").copy(status = "SAVED"))))
    }

    @Test
    fun sequenceInUsaPallets_rejected_evenUnderAnotherPo() {
        // UsaPallets has /002 under PO 999: the cancelled /002 of PO 487827 must not be given out again.
        assertNull(PalletReuse.reusable(listOf("C1-999/002"), listOf(cancelled("C1-487827/002"))))
        // And /0002 is the same sequence as /002.
        assertNull(PalletReuse.reusable(listOf("C1/0002"), listOf(cancelled("C1-487827/002"))))
    }

    @Test
    fun sequenceHeldByAnotherReservation_rejected() {
        val reservations = listOf(cancelled("C1-A/002"), open("C1-B/002"))
        assertNull(PalletReuse.reusable(emptyList(), reservations))
        // A row whose Seq column disagrees with its Pallet No holds both and is never reused itself.
        val odd = cancelled("C1-A/004", seq = 2)
        assertNull(PalletReuse.reusable(emptyList(), listOf(odd)))
        assertNull(PalletReuse.reusable(emptyList(), listOf(odd, cancelled("C1-A/002"))))
    }

    @Test
    fun onlyCancelledStatus_isReused() {
        listOf("OPEN", "SAVED", "EXPIRED").forEach { status ->
            assertNull(status, PalletReuse.reusable(emptyList(), listOf(cancelled("C1-P/002").copy(status = status))))
        }
    }

    @Test
    fun noReusable_nextSequenceAfterEverything() {
        val saved = listOf("C1-A/001", "C1-B/007")
        val reservations = listOf(
            cancelled("C1-A/009").copy(printRequested = true),
            open("C1-A/008")
        )
        assertNull(PalletReuse.reusable(saved, reservations))
        assertEquals(10, PalletReuse.nextSequence(saved, reservations))
        assertEquals(1, PalletReuse.nextSequence(emptyList(), emptyList()))
    }

    @Test
    fun sequences999And1000_parsedAndAllocated() {
        val saved = (1..998).map { "C1-P/" + it.toString().padStart(3, '0') }
        val reservations = listOf(cancelled("C1-P/999").copy(printRequested = true), cancelled("C1-P/1000"))
        val r = PalletReuse.reusable(saved, reservations)
        assertEquals(1000, r?.seq)
        assertEquals("C1-P/1000", PalletNumbers.format("C1", "P", r!!.seq))
        assertEquals(1001, PalletReuse.nextSequence(saved, reservations))
        assertEquals(1001, PalletReuse.nextSequence(saved + "C1-P/1000", emptyList()))
    }

    @Test
    fun neverPrinted_flag() {
        assertTrue(cancelled("C1-P/002").neverPrinted)
        assertFalse(cancelled("C1-P/002").copy(printTracked = false).neverPrinted)
    }
}
