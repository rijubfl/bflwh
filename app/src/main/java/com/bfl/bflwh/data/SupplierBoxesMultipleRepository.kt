package com.bfl.bflwh.data

import com.bfl.bflwh.BuildConfig
import com.bfl.bflwh.data.db.DbSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.SQLException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Robo > Supplier Boxes Multiple: boxes unloaded from an inbound container, on the logged-in warehouse server.
 * Expected boxes: USA..USAOrgFile (ContNo, ORAPONo = PO, BOL = box no).
 * Saved to the same tables as Supplier Boxes: BFLDATA.dbo.OffloadingBoxHeader / OffloadingBoxDetail (see sql/OffloadingBoxes.sql).
 */
object SupplierBoxesMultipleRepository {

    enum class BoxType(val code: String, val label: String) {
        /** Shown as "Matched" (box is under the selected PO); saved as NORMAL. */
        NORMAL("NORMAL", "Matched"),
        EXCESS("EXCESS", "Excess")
    }

    /** One scanned box. Excess boxes keep who added them and the optional reason (audit). */
    data class ScannedBox(
        val boxNo: String,
        val scannedAt: LocalDateTime,
        val type: BoxType = BoxType.NORMAL,
        val excessReason: String = "",
        val excessBy: String = ""
    )

    /**
     * The container's POs and the box numbers expected under each one, from USA..USAOrgFile
     * (PO -> box keys, see [boxKey]), or null when the container is not found.
     * One query per container (ContNo is indexed); box scans are then checked without the server.
     */
    suspend fun containerBoxes(containerNo: String): Map<String, Set<String>>? = withContext(Dispatchers.IO) {
        DbSession.connect().use { conn ->
            conn.prepareStatement(
                "select distinct PO = ltrim(rtrim(isnull(ORAPONo, ''))), BoxNo = ltrim(rtrim(isnull(BOL, ''))) " +
                    "from USA..USAOrgFile where ContNo = ?"
            ).use { st ->
                st.setString(1, containerNo)
                st.executeQuery().use { rs ->
                    val byPo = sortedMapOf<String, MutableSet<String>>()
                    var found = false
                    while (rs.next()) {
                        found = true
                        val po = rs.getString("PO").orEmpty()
                        val box = rs.getString("BoxNo").orEmpty()
                        val boxes = byPo.getOrPut(po) { mutableSetOf() }
                        if (box.isNotEmpty()) boxes += boxKey(box, containerNo)
                    }
                    if (found) byPo else null
                }
            }
        }
    }

    /**
     * Key a box number is compared on (duplicates and PO check): upper case, and for numeric box numbers
     * (USAOrgFile BOL is 1, 2, 3...) leading zeros and a "<container>-" / "<container>" prefix are ignored,
     * so "10", "0010" and "AEINT9516-0010" are the same box.
     */
    fun boxKey(boxNo: String, containerNo: String): String {
        val box = boxNo.trim().uppercase()
        val cont = containerNo.trim().uppercase()
        val rest = if (cont.isNotEmpty() && box.startsWith(cont)) box.removePrefix(cont).removePrefix("-") else box
        return if (rest.isNotEmpty() && rest.all(Char::isDigit)) rest.trimStart('0').ifEmpty { "0" } else box
    }

    /**
     * Saves the transaction (header + one detail row per box) in a single database transaction.
     * Returns the new OffloadId. Throws with a message for the user on failure; nothing is saved then.
     */
    suspend fun save(
        containerNo: String,
        poNo: String,
        entryDate: LocalDate,
        containerFound: Boolean,
        boxes: List<ScannedBox>
    ): Int = withContext(Dispatchers.IO) {
        require(boxes.isNotEmpty()) { "No boxes to save" }
        val user = DbSession.user ?: throw IllegalStateException("Not logged in")
        val excessCount = boxes.count { it.type == BoxType.EXCESS }

        DbSession.connect().use { conn ->
            conn.autoCommit = false
            try {
                val id = conn.prepareStatement(
                    """
                    insert into BFLDATA.dbo.OffloadingBoxHeader
                        (ContNo, PONo, EntryDate, ContFound, BoxCount, NormalCount, ExcessCount,
                         UserId, UserName, Warehouse, DeviceId, AppVersion)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
                    select OffloadId = cast(scope_identity() as int);
                    """.trimIndent()
                ).use { st ->
                    st.setString(1, containerNo)
                    st.setString(2, poNo)
                    st.setDate(3, java.sql.Date.valueOf(entryDate.toString()))
                    st.setString(4, if (containerFound) "Y" else "N")
                    st.setInt(5, boxes.size)
                    st.setInt(6, boxes.size - excessCount)
                    st.setInt(7, excessCount)
                    st.setInt(8, user.userId)
                    st.setString(9, user.username)
                    st.setString(10, DbSession.control.warehouseCode)
                    st.setString(11, DbSession.deviceId)
                    st.setString(12, BuildConfig.VERSION_NAME)
                    // The insert's update count comes first; move on to the select's result.
                    var hasResult = st.execute()
                    while (!hasResult && st.updateCount != -1) hasResult = st.moreResults
                    st.resultSet.use { rs ->
                        if (!rs.next()) throw IllegalStateException("No OffloadId returned")
                        rs.getInt(1)
                    }
                }

                conn.prepareStatement(
                    "insert into BFLDATA.dbo.OffloadingBoxDetail " +
                        "(OffloadId, SeqNo, BoxNo, ScanTime, BoxType, IsExcess, ExcessReason, ExcessBy) " +
                        "values (?, ?, ?, ?, ?, ?, ?, ?)"
                ).use { st ->
                    boxes.forEachIndexed { i, box ->
                        val excess = box.type == BoxType.EXCESS
                        st.setInt(1, id)
                        st.setInt(2, i + 1)
                        st.setString(3, box.boxNo)
                        // Android's java.sql.Timestamp has no LocalDateTime overload: go through epoch millis.
                        st.setTimestamp(4, java.sql.Timestamp(box.scannedAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()))
                        st.setString(5, box.type.code)
                        st.setBoolean(6, excess)
                        if (excess && box.excessReason.isNotBlank()) st.setString(7, box.excessReason.trim().take(500))
                        else st.setNull(7, java.sql.Types.VARCHAR)
                        if (excess) st.setString(8, box.excessBy) else st.setNull(8, java.sql.Types.VARCHAR)
                        st.addBatch()
                    }
                    st.executeBatch()
                }

                conn.commit()
                id
            } catch (e: Exception) {
                runCatching { conn.rollback() }
                val msg = e.message.orEmpty()
                throw when {
                    e is SQLException && msg.contains("Invalid object name", ignoreCase = true) ->
                        IllegalStateException("Supplier Boxes tables are not set up, Please Contact IT", e)
                    e is SQLException && msg.contains("Invalid column name", ignoreCase = true) ->
                        IllegalStateException("Supplier Boxes tables need the Excess Box update, Please Contact IT", e)
                    else -> e
                }
            }
        }
    }
}
