package com.bfl.bflwh.data.pallet

import java.time.LocalDateTime

/** What a box label shows; every value comes from the saved pallet and its saved box (never from the screen). */
data class BoxLabelData(
    val containerNo: String,
    /** The saved Box No, exactly as stored (USA.dbo.KNBBoxes.Boxno = OffloadingBoxDetail.BoxNo). */
    val boxNo: String,
    val palletNo: String,
    val poNo: String,
    val remarks: String,
    val userName: String,
    val buildTime: LocalDateTime,
    val company: String = "BRANDS FOR LESS",
    /** Caption of the [palletNo] line; a box built from a transfer shows its shop there. */
    val palletCaption: String = "Pallet no:"
)

/**
 * "Logistics Box" label in ZPL: the pallet sticker ([PalletLabel]) with the same size (799 x 799 dots), fonts,
 * Code 128 barcode and positions, for one box:
 *
 * ```
 *            BRANDS FOR LESS
 * AELOC7589          Logistics Box No
 *   [Code 128 of AELOC7589-507886/002/001]
 *        AELOC7589-507886/002/001
 * Pallet no: AELOC7589-507886/002   (value in larger text)
 * Remarks : ...
 * User : ...         PoNo : 507886
 * Build Date : 16/12/2026  10:46:45
 * ```
 *
 * The barcode encodes the complete Box No (not the Pallet No). The Pallet No line takes the place of the pallet
 * sticker's Group line.
 */
object BoxLabel {

    /**
     * Characters a Box No can be printed with: printable ASCII (Code 128 subset B) except the ZPL control characters
     * '^' and '~', the ^BC invocation character '>' and the ^FH escape '\'. Box numbers are scanned or typed, so
     * unlike pallet numbers they are not limited to letters, digits, '-' and '/'.
     */
    private val BARCODE_SAFE = Regex("^[\\x20-\\x7E&&[^\\^~>\\\\]]+$")

    /** Why [boxNo] cannot be printed as the label barcode, or null when it can. */
    fun boxProblem(boxNo: String): String? {
        val box = boxNo.trim()
        return when {
            box.isEmpty() -> "Box No is empty"
            !BARCODE_SAFE.matches(box) -> "Box No $box has characters that cannot be printed as a barcode"
            (PalletLabel.code128Modules(box) + 20) > PalletLabel.WIDTH -> "Box No $box is too long for the label barcode"
            else -> null
        }
    }

    fun zpl(d: BoxLabelData): String {
        val box = d.boxNo.trim()
        boxProblem(box)?.let { throw IllegalArgumentException(it) }
        val module = PalletLabel.barcodeModuleWidth(box)
        val barcodeWidth = PalletLabel.code128Modules(box) * module
        val barcodeX = (PalletLabel.WIDTH - barcodeWidth) / 2
        val width = PalletLabel.WIDTH
        val margin = PalletLabel.MARGIN
        val rightEdge = PalletLabel.RIGHT_EDGE

        return buildString {
            append("^XA\n^CI28\n^PW$width\n^LL${PalletLabel.HEIGHT}\n^LH0,0\n^LS0\n")
            // Header, centred.
            append("^FO0,46^A0N,62,74^FB$width,1,0,C^FH\\^FD${PalletLabel.escape(d.company.uppercase())}^FS\n")
            // Container No (left) and the "Logistics Box No" caption (right).
            val container = d.containerNo.trim().uppercase()
            append(PalletLabel.text(margin, 196, 62, PalletLabel.fitWidth(container, 390 - margin, 61, 40), container))
            append(PalletLabel.text(397, 191, 39, 38, "Logistics Box No"))
            // Barcode: the exact saved Box No, no interpretation line (the large text below is the readable one).
            append(
                "^BY$module,3,${PalletLabel.BARCODE_HEIGHT}^FO$barcodeX,${PalletLabel.BARCODE_TOP}" +
                    "^BCN,${PalletLabel.BARCODE_HEIGHT},N,N,N^FD$box^FS\n"
            )
            // Box No in large text, centred under the barcode.
            val boxWidth = PalletLabel.fitWidth(box, width - 2 * 24, 61, 30)
            append("^FO0,418^A0N,62,$boxWidth^FB$width,1,0,C^FH\\^FD${PalletLabel.escape(box)}^FS\n")
            // Pallet No right under the Box No: small caption, value in larger text (as the reference label).
            val pallet = d.palletNo.trim().uppercase()
            append(PalletLabel.text(margin, 548, 34, 32, d.palletCaption))
            val palletWidth = PalletLabel.fitWidth(pallet, rightEdge - 250, 50, 30)
            append(PalletLabel.text(250, 552, 50, palletWidth, PalletLabel.cut(pallet, rightEdge - 250, palletWidth)))
            // A gap, then Remarks / User / PoNo in small text and the Build Date.
            val remarks = d.remarks.trim().uppercase()
            if (remarks.isNotEmpty()) {
                append(PalletLabel.text(margin, 634, 34, 32, "Remarks :"))
                val remarksWidth = PalletLabel.fitWidth(remarks, rightEdge - 260, 32, 22)
                append(PalletLabel.text(260, 634, 34, remarksWidth, PalletLabel.cut(remarks, rightEdge - 260, remarksWidth)))
            }
            append(PalletLabel.text(margin, 680, 34, 32, "User :"))
            append(PalletLabel.text(200, 680, 34, 32, PalletLabel.cut(d.userName.trim().uppercase(), 420 - 200, 32)))
            val po = d.poNo.trim().uppercase()
            if (po.isNotEmpty()) {
                append(PalletLabel.text(440, 680, 34, 32, "PoNo :"))
                append(PalletLabel.text(560, 680, 34, 32, PalletLabel.cut(po, rightEdge - 560, 32)))
            }
            append(PalletLabel.text(margin, 734, 38, 36, "Build Date :"))
            append(PalletLabel.text(316, 734, 45, 53, d.buildTime.format(PalletLabel.DateTime)))
            append("^PQ1,0,1,Y\n^XZ\n")
        }
    }
}
