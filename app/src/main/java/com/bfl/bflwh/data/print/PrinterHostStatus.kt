package com.bfl.bflwh.data.print

/**
 * Printer state from the ZPL host status query `~HS` (Zebra ZPL II; also answered by printers in ZPL emulation).
 * The printer answers three strings, each between STX (0x02) and ETX (0x03):
 * - 1: `aaa,b,c,dddd,eee,f,g,h,iii,j,k,l`: b = paper out, c = pause, ...
 * - 2: `mmm,n,o,p,q,r,s,t,uuuuuuuu,v,www`: o = head up (open), p = ribbon out, q = thermal transfer mode, ...
 * - 3: `xxxx,y`: password, static RAM.
 *
 * Only what the printer reports is used. A printer that does not answer is "status unknown", never "ready".
 */
data class PrinterHostStatus(
    val paperOut: Boolean,
    val paused: Boolean,
    val headOpen: Boolean,
    /** Ribbon out, only meaningful in thermal transfer mode (a direct thermal printer has no ribbon). */
    val ribbonOut: Boolean
) {
    /** Short status code for the print log. */
    val code: String
        get() = when {
            headOpen -> HEAD_OPEN
            paperOut -> PAPER_OUT
            ribbonOut -> RIBBON_OUT
            paused -> PAUSED
            else -> READY
        }

    /** What the user must do before printing, or null when the printer reports no problem. */
    val problem: String?
        get() = when (code) {
            HEAD_OPEN -> "Printer head is open. Close the printhead and retry."
            PAPER_OUT -> "Printer is out of labels. Please reload labels."
            RIBBON_OUT -> "Printer ribbon is out. Please replace the ribbon."
            PAUSED -> "Printer is paused. Please check the printer."
            else -> null
        }

    companion object {
        const val READY = "READY"
        const val HEAD_OPEN = "HEAD_OPEN"
        const val PAPER_OUT = "PAPER_OUT"
        const val RIBBON_OUT = "RIBBON_OUT"
        const val PAUSED = "PAUSED"

        /** The `~HS` command (tilde commands run at once, even while a format is in the buffer). */
        const val QUERY = "~HS\r\n"

        private const val STX = '\u0002'
        private const val ETX = '\u0003'

        /** True when [text] holds the two status strings needed (the answer may arrive in pieces). */
        fun isComplete(text: String): Boolean = frames(text).size >= 2

        /** The status from a `~HS` answer, or null when [text] is not a (complete) answer. */
        fun parse(text: String): PrinterHostStatus? {
            val frames = frames(text)
            if (frames.size < 2) return null
            val first = frames[0].split(',').map { it.trim() }
            val second = frames[1].split(',').map { it.trim() }
            if (first.size < 3 || second.size < 5) return null
            fun flag(fields: List<String>, index: Int): Boolean? = when (fields[index]) {
                "0" -> false
                "1" -> true
                else -> null
            }
            val paperOut = flag(first, 1) ?: return null
            val paused = flag(first, 2) ?: return null
            val headOpen = flag(second, 2) ?: return null
            val ribbonOut = flag(second, 3) ?: return null
            val thermalTransfer = flag(second, 4) ?: false
            return PrinterHostStatus(paperOut, paused, headOpen, ribbonOut && thermalTransfer)
        }

        /** The text between each STX and the next ETX. */
        private fun frames(text: String): List<String> {
            val frames = mutableListOf<String>()
            var start = -1
            text.forEachIndexed { i, c ->
                when (c) {
                    STX -> start = i + 1
                    ETX -> if (start >= 0) {
                        frames += text.substring(start, i)
                        start = -1
                    }
                }
            }
            return frames
        }
    }
}
