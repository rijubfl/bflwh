package com.bfl.bflwh.data

import com.bfl.bflwh.data.OffloadingRepository.PalletReservation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** Reprint counting of a reserved pallet's sticker: the first print is not a reprint; only sent prints count. */
class ReprintLimitTest {

    private fun reservation(printCount: Int, maxReprints: Int = OffloadingRepository.DEFAULT_MAX_REPRINTS) = PalletReservation(
        palletNo = "AEINT7475-487827/039",
        containerNo = "AEINT7475",
        poNo = "487827",
        groupName = "",
        remarks = "testing123",
        labelUser = "user",
        reservedOn = LocalDateTime.of(2026, 12, 17, 10, 0),
        sessionKey = "key",
        status = "OPEN",
        printCount = printCount,
        verified = false,
        boxes = emptyList(),
        maxReprints = maxReprints
    )

    @Test
    fun `default limit is four reprints`() {
        assertEquals(4, OffloadingRepository.DEFAULT_MAX_REPRINTS)
    }

    @Test
    fun `not printed yet and first print use no reprints`() {
        assertEquals(0, reservation(0).reprintsUsed)
        assertEquals(0, reservation(1).reprintsUsed)
        assertFalse(reservation(1).reprintLimitReached)
    }

    @Test
    fun `first print plus four reprints reaches the limit`() {
        assertEquals(3, reservation(4).reprintsUsed)
        assertFalse(reservation(4).reprintLimitReached) // one reprint left
        assertEquals(4, reservation(5).reprintsUsed)
        assertTrue(reservation(5).reprintLimitReached)
    }

    @Test
    fun `limit follows the warehouse setting`() {
        assertTrue(reservation(3, maxReprints = 2).reprintLimitReached)
        assertFalse(reservation(2, maxReprints = 2).reprintLimitReached)
        assertTrue(reservation(1, maxReprints = 0).reprintLimitReached) // reprinting switched off
    }

    @Test
    fun `limit message is the agreed text`() {
        assertEquals("Maximum reprint limit reached. Contact your supervisor.", OffloadingRepository.ReprintLimitException().message)
    }
}
