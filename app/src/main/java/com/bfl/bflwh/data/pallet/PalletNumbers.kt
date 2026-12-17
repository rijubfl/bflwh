package com.bfl.bflwh.data.pallet

/**
 * Supplier Boxes pallet numbers, as the legacy WMS pallet screens build them:
 * `<ContainerNo>-<PONo>/<seq>` with a PO, `<ContainerNo>/<seq>` without. The sequence is per container and shared
 * by all its POs (…-488040/001, …-488040/002, …-488041/003); at least 3 digits, never cut (/999 then /1000).
 *
 * The suffix is read after the LAST '/', whatever its length. The legacy `RIGHT(PalletNo, 3)` breaks from /1000 on.
 */
object PalletNumbers {

    /** USA.dbo.UsaPallets.Contno is varchar(10). */
    const val MAX_CONTAINER_LENGTH = 10

    /** USA.dbo.KNBBoxes.palletno is varchar(20) (UsaPallets.PalletNo allows 30): the tighter limit applies. */
    const val MAX_PALLET_LENGTH = 20

    /** USA.dbo.KNBBoxes.Boxno is varchar(35). */
    const val MAX_BOX_LENGTH = 35

    /** USA.dbo.UsaPallets / KNBBoxes.Remarks are varchar(250). */
    const val MAX_REMARKS_LENGTH = 250

    /** Container and PO: letters and digits only, so the pallet number splits unambiguously on '-' and '/'. */
    private val CODE = Regex("^[A-Z0-9]+$")

    fun normalize(value: String): String = value.trim().uppercase()

    /** Why [containerNo] cannot be used in a pallet number, or null when it can. */
    fun containerProblem(containerNo: String): String? {
        val c = normalize(containerNo)
        return when {
            c.isEmpty() -> "Please enter Container No"
            !CODE.matches(c) -> "Container No $c may contain only letters and digits"
            c.length > MAX_CONTAINER_LENGTH ->
                "Container No $c is longer than $MAX_CONTAINER_LENGTH characters (USA Pallets limit)"
            else -> null
        }
    }

    /** Why [poNo] cannot be used in a pallet number, or null when it can (blank = pallet without PO). */
    fun poProblem(poNo: String): String? {
        val po = normalize(poNo)
        return if (po.isNotEmpty() && !CODE.matches(po)) "PO No $po may contain only letters and digits" else null
    }

    /** Pallet number for sequence [seq] (1, 2, …): AEINT9140-488040/001, AEINT9140/001, …/1000. */
    fun format(containerNo: String, poNo: String, seq: Int): String {
        require(seq >= 1) { "Pallet sequence must be 1 or more" }
        val c = normalize(containerNo)
        val po = normalize(poNo)
        val s = seq.toString().padStart(3, '0')
        return if (po.isEmpty()) "$c/$s" else "$c-$po/$s"
    }

    /**
     * Sequence of an existing pallet number: the digits after the last '/', or null when there is no '/' or the
     * part after it is not a plain number (legacy numbers like 8524180314, malformed values).
     */
    fun sequenceOf(palletNo: String): Int? {
        val p = palletNo.trim()
        val slash = p.lastIndexOf('/')
        if (slash < 0) return null
        val digits = p.substring(slash + 1)
        if (digits.isEmpty() || !digits.all { it in '0'..'9' }) return null
        return digits.trimStart('0').ifEmpty { "0" }.toIntOrNull()
    }

    /** Next sequence after the container's existing pallet numbers (from every pallet source). */
    fun nextSequence(existingPalletNos: Iterable<String>): Int =
        (existingPalletNos.mapNotNull(::sequenceOf).maxOrNull() ?: 0) + 1

    /**
     * Scanned pallet sticker = the generated [palletNo]: compared after trimming surrounding whitespace and upper-casing
     * (pallet numbers are upper-case letters, digits, '-' and '/'); every '-', '/' and zero must match.
     */
    fun matchesScan(scanned: String, palletNo: String): Boolean =
        palletNo.isNotBlank() && normalize(scanned) == normalize(palletNo)

    /**
     * Generated box number for sequence [seq] of [palletNo]: `<PalletNo>/<seq>`, at least 3 digits, never cut
     * (AEINT7859-523012/001/001, …/999, …/1000), as the legacy WMS box numbers in USA.dbo.KNBBoxes.
     */
    fun formatBox(palletNo: String, seq: Int): String {
        require(seq >= 1) { "Box sequence must be 1 or more" }
        return "${normalize(palletNo)}/${seq.toString().padStart(3, '0')}"
    }

    /**
     * Sequence of [boxNo] as a generated box of [palletNo]: the digits after `<PalletNo>/`, or null when the box is not
     * of that form (a supplier box number, a box of another pallet, extra '/' parts).
     */
    fun boxSequenceOf(palletNo: String, boxNo: String): Int? {
        val prefix = normalize(palletNo) + "/"
        val box = normalize(boxNo)
        if (prefix.length < 2 || !box.startsWith(prefix)) return null
        val digits = box.substring(prefix.length)
        if (digits.isEmpty() || !digits.all { it in '0'..'9' }) return null
        return digits.trimStart('0').ifEmpty { "0" }.toIntOrNull()
    }

    /** Next box sequence of [palletNo] after the box numbers that already use it (saved, scanned or generated). */
    fun nextBoxSequence(palletNo: String, existingBoxNos: Iterable<String>): Int =
        (existingBoxNos.mapNotNull { boxSequenceOf(palletNo, it) }.maxOrNull() ?: 0) + 1

    /** Why [palletNo] cannot be saved, or null when it fits every table it goes to. */
    fun palletProblem(palletNo: String): String? =
        if (palletNo.length > MAX_PALLET_LENGTH) {
            "Pallet No $palletNo has ${palletNo.length} characters; the most USA KNB Boxes can store is " +
                "$MAX_PALLET_LENGTH. Please Contact IT"
        } else null
}
