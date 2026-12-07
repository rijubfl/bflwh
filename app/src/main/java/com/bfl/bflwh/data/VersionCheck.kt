package com.bfl.bflwh.data

/**
 * App version control against the cloud BFLDATA.dbo.appversion table (one row per app):
 *  - no row for the app          -> no control, login allowed
 *  - Active <> 'Y'               -> control switched off, login allowed
 *  - Active = 'Y'                -> installed version must be >= the row's version
 * Versions are dotted numbers compared part by part: 1.10 > 1.9, 1.2 = 1.2.0.
 */
object VersionCheck {

    /** app value of BFLWH's row in appversion. */
    const val APP_NAME = "BFLWH"

    sealed interface Result {
        data object Allowed : Result
        /** Installed [installed] is older than the minimum [required]. */
        data class UpdateRequired(val installed: String, val required: String) : Result
        /** The table's version is not a dotted number, so it can't be compared. */
        data class InvalidSetup(val value: String) : Result
    }

    /** [active] / [required] from the appversion row; both null when there is no row. */
    fun evaluate(installed: String, active: String?, required: String?): Result {
        if (active?.trim()?.equals("Y", ignoreCase = true) != true) return Result.Allowed
        val min = parse(required) ?: return Result.InvalidSetup(required.orEmpty())
        val current = parse(installed) ?: return Result.UpdateRequired(installed, required!!.trim())
        return if (compare(current, min) >= 0) Result.Allowed
        else Result.UpdateRequired(installed, required!!.trim())
    }

    /** "13.80" -> [13, 80]; null when empty or any part is not a number. */
    fun parse(version: String?): List<Int>? {
        val parts = version?.trim()?.takeIf { it.isNotEmpty() }?.split('.') ?: return null
        return parts.map { it.trim().toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
    }

    /** Part-by-part comparison; missing parts count as 0. */
    fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }
}
