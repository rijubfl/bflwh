package com.bfl.bflwh.data.pallet

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** What the pallet sticker shows; every value comes from the saved pallet (never from the screen). */
data class PalletLabelData(
    val containerNo: String,
    val palletNo: String,
    val poNo: String,
    val groupName: String,
    val remarks: String,
    val userName: String,
    val buildTime: LocalDateTime,
    /** Header line, from the legacy template. */
    val company: String = "BRANDS FOR LESS"
)

/**
 * "Logistics Pallet" sticker in ZPL. Layout, fonts and positions follow the legacy WMS template
 * (BFLWMS frmUsapalletsProcess.ZebraPalletPrint: 799 x 799 dots = 100 x 100 mm at 203 dpi, Code 128):
 * company header, Container No with the "Logistics Pallet No" caption, barcode, Pallet No in large text,
 * then Group, Remarks, User (and PO No, added on the User line), Build Date. Two copies when there is a Group,
 * one otherwise, as the legacy template.
 *
 * Changes from the legacy code: the barcode bar width is chosen so the whole code and its quiet zones fit the label
 * (the legacy fixed width 4 runs off the label for 20-character pallet numbers), long texts are condensed or cut to
 * stay on the label, free text is escaped, and printer setup commands (^MTT, ^JUS, ~SD) are left out so the
 * printer's own media settings are kept.
 */
object PalletLabel {

    const val WIDTH = 799
    const val HEIGHT = 799
    private const val MARGIN = 89
    private const val RIGHT_EDGE = WIDTH - 16

    /** Barcode height in dots (legacy: 202 = 25 mm) and top position. */
    private const val BARCODE_HEIGHT = 202
    private const val BARCODE_TOP = 208

    /** Code 128 quiet zone: 10 modules on each side. */
    private const val QUIET_MODULES = 10

    /** Width of an average character of font 0 (condensed) relative to the font width; on the safe side. */
    private const val CHAR_FACTOR = 0.52

    private val DateTime = DateTimeFormatter.ofPattern("dd/MM/yyyy  HH:mm:ss")

    /**
     * Characters a pallet number has (letters, digits, '-', '/'): all in Code 128 subset B, and none of them is
     * a ZPL control character ('^', '~') or the ^BC subset switch ('>').
     */
    private val BARCODE_SAFE = Regex("^[A-Z0-9/-]+$")

    fun zpl(d: PalletLabelData): String {
        val pallet = d.palletNo.trim().uppercase()
        require(pallet.isNotEmpty()) { "Pallet No is empty" }
        require(BARCODE_SAFE.matches(pallet)) { "Pallet No $pallet cannot be printed as a barcode" }
        val group = d.groupName.trim().uppercase()
        val remarks = d.remarks.trim().uppercase()
        val module = barcodeModuleWidth(pallet)
        val barcodeWidth = code128Modules(pallet) * module
        val barcodeX = (WIDTH - barcodeWidth) / 2

        return buildString {
            append("^XA\n^CI28\n^PW$WIDTH\n^LL$HEIGHT\n^LH0,0\n^LS0\n")
            // Header, centred.
            append("^FO0,46^A0N,62,74^FB$WIDTH,1,0,C^FH\\^FD${escape(d.company.uppercase())}^FS\n")
            // Container No (left) and the "Logistics Pallet No" caption (right), as the legacy label.
            val container = d.containerNo.trim().uppercase()
            append(text(MARGIN, 196, 62, fitWidth(container, 390 - MARGIN, 61, 40), container))
            append(text(397, 191, 39, 38, "Logistics Pallet No"))
            // Barcode: the exact saved Pallet No, no interpretation line (the large text below is the readable one).
            append("^BY$module,3,$BARCODE_HEIGHT^FO$barcodeX,$BARCODE_TOP^BCN,$BARCODE_HEIGHT,N,N,N^FD$pallet^FS\n")
            // Pallet No in large text, centred under the barcode.
            val palletWidth = fitWidth(pallet, WIDTH - 2 * 24, 61, 36)
            append("^FO0,418^A0N,62,$palletWidth^FB$WIDTH,1,0,C^FH\\^FD${escape(pallet)}^FS\n")
            if (group.isNotEmpty()) {
                append(text(MARGIN, 554, 39, 38, "Group:"))
                append(fitted(226, 554, group))
            }
            if (remarks.isNotEmpty()) {
                append(text(MARGIN, 608, 39, 38, "Remarks:"))
                append(fitted(268, 608, remarks))
            }
            append(text(MARGIN, 662, 39, 38, "User:"))
            append(text(201, 662, 39, 38, cut(d.userName.trim().uppercase(), 200, 38)))
            val po = d.poNo.trim().uppercase()
            if (po.isNotEmpty()) {
                append(text(430, 662, 39, 38, "PO:"))
                append(text(500, 662, 39, 38, cut(po, RIGHT_EDGE - 500, 38)))
            }
            append(text(MARGIN, 728, 45, 46, "Build Date:"))
            append(text(316, 728, 45, 53, d.buildTime.format(DateTime)))
            append("^PQ${copies(d)},0,1,Y\n^XZ\n")
        }
    }

    /** Labels per print: 2 when the pallet has a Group, else 1 (legacy template rule). */
    fun copies(d: PalletLabelData): Int = if (d.groupName.isNotBlank()) 2 else 1

    /** Modules of a Code 128 subset B symbol: start 11 + 11 per character + check 11 + stop 13. */
    fun code128Modules(data: String): Int = 11 * data.length + 35

    /**
     * Widest bar (module) width, 4 dots down to 1, at which the barcode and its quiet zones fit the label.
     * 4 dots (legacy) for short numbers, 3 or 2 for 14 to 20 characters.
     */
    fun barcodeModuleWidth(data: String): Int {
        val modules = code128Modules(data) + 2 * QUIET_MODULES
        return (4 downTo 1).firstOrNull { modules * it <= WIDTH }
            ?: throw IllegalArgumentException("Pallet No $data is too long for the sticker barcode")
    }

    /**
     * Text for a ^FH\ field: '\', '^' and '~' are sent as hex so free text (Remarks, Group) cannot end the field
     * or start a printer command.
     */
    fun escape(text: String): String = buildString {
        text.forEach { ch ->
            when (ch) {
                '\\' -> append("\\5C")
                '^' -> append("\\5E")
                '~' -> append("\\7E")
                '\n', '\r', '\t' -> append(' ')
                else -> append(ch)
            }
        }
    }

    /** Estimated printed width (dots) of [text] in font 0 at font width [fontWidth]. */
    fun estimatedWidth(text: String, fontWidth: Int): Int = (text.length * fontWidth * CHAR_FACTOR).toInt()

    /** Font width (from [max] down to [min]) at which [text] fits [available] dots. */
    private fun fitWidth(text: String, available: Int, max: Int, min: Int): Int {
        if (text.isEmpty()) return max
        val fit = (available / (text.length * CHAR_FACTOR)).toInt()
        return fit.coerceIn(min, max)
    }

    /** [text] cut (with "..") to what fits [available] dots at [fontWidth]. */
    private fun cut(text: String, available: Int, fontWidth: Int): String {
        if (estimatedWidth(text, fontWidth) <= available) return text
        val chars = (available / (fontWidth * CHAR_FACTOR)).toInt() - 2
        return text.take(chars.coerceAtLeast(1)) + ".."
    }

    /** Value field from [x] to the right edge: condensed down to width 22, then cut. */
    private fun fitted(x: Int, y: Int, value: String): String {
        val available = RIGHT_EDGE - x
        val width = fitWidth(value, available, 38, 22)
        return text(x, y, 39, width, cut(value, available, width))
    }

    private fun text(x: Int, baseline: Int, height: Int, width: Int, value: String) =
        "^FT$x,$baseline^A0N,$height,$width^FH\\^FD${escape(value)}^FS\n"
}
