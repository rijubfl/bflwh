package com.bfl.bflwh.data.pallet

/**
 * Which pallet sequence Generate Pallet gives out for a container (app 1.13+).
 *
 * The sequence is per container and shared by all its POs, so everything is compared by the numeric suffix
 * ([PalletNumbers.sequenceOf], any length: /999, /1000), never by the full Pallet No text.
 *
 * A cancelled reservation's sequence is given out again only when it is proven that no sticker of it can exist:
 * the reservation recorded every print request ([Reservation.printTracked], app 1.13+), none was made, nothing was
 * sent or logged, it has no generated box labels, and the sequence is not saved anywhere (USA.dbo.UsaPallets or the
 * Supplier Boxes scan record) nor held by another reservation. Anything else (printed, print outcome unknown, saved,
 * reserved) keeps its number for good. Otherwise the next sequence after every known one is used.
 */
object PalletReuse {

    const val CANCELLED = "CANCELLED"

    /** One OffloadingPalletReservation row of the container, with what is known about its prints. */
    data class Reservation(
        val palletNo: String,
        /** The row's Seq column. */
        val seq: Int,
        val status: String,
        /** Every print request of this row sets [printRequested] before anything is sent (rows made by app 1.13+). */
        val printTracked: Boolean,
        /** A print was requested (PrintRequestedOn): the sticker may exist even if no print was logged. */
        val printRequested: Boolean,
        val printCount: Int,
        /** LastPrintedOn is set. */
        val printed: Boolean,
        /** VerifiedOn is set: the sticker was scanned back, so it exists. */
        val verified: Boolean,
        /** OffloadId is set: the pallet was saved. */
        val saved: Boolean,
        /** It has generated box labels (OffloadingBoxReservation rows, any status). */
        val hasBoxLabels: Boolean,
        /** OffloadingLabelPrintLog has a row for it (any label, any status, sent or not). */
        val hasPrintLog: Boolean
    ) {
        /** Every sequence this row stands for: its Seq column and the suffix of its Pallet No. */
        val sequences: Set<Int> get() = setOfNotNull(seq.takeIf { it >= 1 }, PalletNumbers.sequenceOf(palletNo))

        /**
         * Proven never printed: print requests are tracked for it and there was none, no print was sent or logged,
         * it was never verified or saved, and it has no box labels. An untracked row (older app) is never proven.
         */
        val neverPrinted: Boolean
            get() = printTracked && !printRequested && printCount == 0 && !printed && !verified && !saved &&
                !hasBoxLabels && !hasPrintLog
    }

    /**
     * The cancelled reservation whose sequence may be given out again, the lowest sequence first, or null.
     * [savedPalletNos]: the container's pallet numbers in USA.dbo.UsaPallets and the Supplier Boxes scan record.
     */
    fun reusable(savedPalletNos: Iterable<String>, reservations: List<Reservation>): Reservation? {
        val saved = savedPalletNos.mapNotNull(PalletNumbers::sequenceOf).toSet()
        // How many reservation rows stand for each sequence: one that another row also holds is not free.
        val holders = reservations.flatMap { it.sequences }.groupingBy { it }.eachCount()
        return reservations
            .filter { r ->
                val suffix = PalletNumbers.sequenceOf(r.palletNo)
                r.status.trim().equals(CANCELLED, ignoreCase = true) &&
                    r.neverPrinted &&
                    r.seq >= 1 && suffix == r.seq &&
                    r.seq !in saved &&
                    holders[r.seq] == 1
            }
            .minByOrNull { it.seq }
    }

    /** The next sequence after every known one: saved pallets and every reservation, whatever its status. */
    fun nextSequence(savedPalletNos: Iterable<String>, reservations: List<Reservation>): Int =
        PalletNumbers.nextSequence(savedPalletNos + reservations.map { it.palletNo }).let { next ->
            maxOf(next, (reservations.maxOfOrNull { it.seq } ?: 0) + 1)
        }
}
