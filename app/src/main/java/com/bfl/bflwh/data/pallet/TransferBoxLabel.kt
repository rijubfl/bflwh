package com.bfl.bflwh.data.pallet

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** What the sticker of a box built from a transfer shows; read from the saved box (USA.dbo.UPCBoxHead / UPCBoxDet). */
data class TransferBoxLabelData(
    val boxNo: String,
    /** Sum of the saved box lines. */
    val quantity: Long,
    /** PalletType/FPalletType of the box, e.g. R1/R1. */
    val boxType: String,
    val preparedBy: String,
    val remarks: String,
    /** Saved date and time of the box, so a reprint shows the same as the first print. */
    val createdAt: LocalDateTime
)

/**
 * Box sticker of Warehouse > Build Box from Transfer only, in ZPL. No other module prints it.
 *
 * Size, positions, fonts and barcode are those of the warehouse's "BRANDS FOR LESS" box sticker (BFLWMS
 * frmPhotoCheckingV2.Zebra_BuildBox: 799 x 799 dots = 100 x 100 mm at 203 dpi, Code 128 with 2-dot bars, 202 dots high).
 * Its pallet type and ContNo lines are one Box Type line here:
 *
 * ```
 *       BRANDS FOR LESS
 * [Code 128 of the Box No]
 * Qty:    42
 * Box No:    U26/331391           (bold)
 * Box Type :R1/R1
 * Prepared By: 11242
 * Remarks : KSA transfer AutoBox-Create
 * 30/12/2026   10:06:54     ***   (bold)
 * ```
 *
 * Changes from the original: long values are condensed, then cut, to stay on the label; free text is escaped; printer
 * setup commands are left out so the printer keeps its own media settings; one copy, as all stickers of this app.
 */
object TransferBoxLabel {

    private const val LEFT = 20
    private const val RIGHT = PalletLabel.WIDTH - 20
    private const val BARCODE_HEIGHT = 202
    private const val QUIET_MODULES = 10

    private val Date = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val Time = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun zpl(d: TransferBoxLabelData): String {
        val box = d.boxNo.trim()
        BoxLabel.boxProblem(box)?.let { throw IllegalArgumentException(it) }
        val module = moduleWidth(box)

        return buildString {
            append("^XA\n^CI28\n^PW${PalletLabel.WIDTH}\n^LL${PalletLabel.HEIGHT}\n^LH0,0\n^LS0\n")
            append(PalletLabel.text(90, 119, 62, 74, "BRANDS FOR LESS"))
            append("^BY$module,3,$BARCODE_HEIGHT^FT$LEFT,362^BCN,$BARCODE_HEIGHT,N,N,N^FD$box^FS\n")
            append(regular(LEFT, 401, 37, 36, "Qty:"))
            append(regular(130, 401, 37, 36, d.quantity.toString()))
            append(PalletLabel.text(LEFT, 464, 48, 48, "Box No:"))
            append(PalletLabel.text(250, 464, 48, PalletLabel.fitWidth(box, RIGHT - 250, 48, 24), box))
            append(regular(LEFT, 540, 39, 38, "Box Type :${d.boxType.trim()}"))
            append(regular(LEFT, 630, 34, 34, "Prepared By: ${d.preparedBy.trim()}"))
            append(regular(LEFT, 690, 34, 34, "Remarks : ${d.remarks.trim()}"))
            append(PalletLabel.text(LEFT, 753, 45, 53, d.createdAt.format(Date)))
            append(PalletLabel.text(332, 753, 45, 53, d.createdAt.format(Time)))
            append(PalletLabel.text(663, 753, 45, 53, "***"))
            append("^PQ1,0,1,Y\n^XZ\n")
        }
    }

    /** 2-dot bars as the original sticker; 1 dot only for a Box No too long for the label otherwise. */
    internal fun moduleWidth(box: String): Int =
        if (LEFT + (PalletLabel.code128Modules(box) + QUIET_MODULES) * 2 <= PalletLabel.WIDTH) 2 else 1

    /**
     * A line in the original's regular-weight font, stored in Zebra printers. ^CF makes a printer without it use the
     * built-in font 0 at the same size (instead of its smallest font).
     */
    private fun regular(x: Int, baseline: Int, height: Int, width: Int, value: String): String {
        val available = RIGHT - x
        val fit = (available / regularEms(value)).toInt().coerceIn(width * 6 / 10, width)
        var shown = value
        while (regularEms(shown) * fit > available) shown = shown.removeSuffix("..").dropLast(1) + ".."
        return "^CF0,$height,$fit^FT$x,$baseline^A@N,$height,$fit,TT0003M_^FH\\^FD${PalletLabel.escape(shown)}^FS\n"
    }

    /** Text length in font widths, on the safe side (Swiss 721 / Helvetica character widths, rounded up). */
    internal fun regularEms(text: String): Double = text.sumOf { ch ->
        when (ch) {
            'W', 'M', 'm', '@', '%' -> 0.95
            in 'A'..'Z' -> 0.75
            in 'a'..'z', in '0'..'9' -> 0.57
            ' ', '.', ',', ':', ';', '-', '/', '\'', '(', ')' -> 0.35
            else -> 0.95
        }
    }
}
