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
 * Robo > Offloading Boxes: boxes unloaded from an inbound container, on the logged-in warehouse server.
 * Tables: BFLDATA.dbo.OffloadingBoxHeader / OffloadingBoxDetail (see sql/OffloadingBoxes.sql).
 */
object OffloadingRepository {

    /**
     * PO numbers of a container from USA..USAORGFILE (trimmed, blanks and duplicates removed),
     * or null when the container is not found. A container with rows but no PO gives an empty list.
     */
    suspend fun containerPOs(containerNo: String): List<String>? = withContext(Dispatchers.IO) {
        DbSession.connect().use { conn ->
            conn.prepareStatement(
                "select distinct contno, Orapono from USA..USAORGFILE where CONTNO = ?"
            ).use { st ->
                st.setString(1, containerNo)
                st.executeQuery().use { rs ->
                    var found = false
                    val pos = linkedSetOf<String>()
                    while (rs.next()) {
                        found = true
                        rs.getString("Orapono")?.trim()?.takeIf { it.isNotEmpty() }?.let(pos::add)
                    }
                    if (found) pos.toList() else null
                }
            }
        }
    }

    /** One scanned box: its number and when it was scanned on the PDA. */
    data class ScannedBox(val boxNo: String, val scannedAt: LocalDateTime)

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

        DbSession.connect().use { conn ->
            conn.autoCommit = false
            try {
                val id = conn.prepareStatement(
                    """
                    insert into BFLDATA.dbo.OffloadingBoxHeader
                        (ContNo, PONo, EntryDate, ContFound, BoxCount, UserId, UserName, Warehouse, DeviceId, AppVersion)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
                    select OffloadId = cast(scope_identity() as int);
                    """.trimIndent()
                ).use { st ->
                    st.setString(1, containerNo)
                    st.setString(2, poNo)
                    st.setDate(3, java.sql.Date.valueOf(entryDate.toString()))
                    st.setString(4, if (containerFound) "Y" else "N")
                    st.setInt(5, boxes.size)
                    st.setInt(6, user.userId)
                    st.setString(7, user.username)
                    st.setString(8, DbSession.control.warehouseCode)
                    st.setString(9, DbSession.deviceId)
                    st.setString(10, BuildConfig.VERSION_NAME)
                    // The insert's update count comes first; move on to the select's result.
                    var hasResult = st.execute()
                    while (!hasResult && st.updateCount != -1) hasResult = st.moreResults
                    st.resultSet.use { rs ->
                        if (!rs.next()) throw IllegalStateException("No OffloadId returned")
                        rs.getInt(1)
                    }
                }

                conn.prepareStatement(
                    "insert into BFLDATA.dbo.OffloadingBoxDetail (OffloadId, SeqNo, BoxNo, ScanTime) values (?, ?, ?, ?)"
                ).use { st ->
                    boxes.forEachIndexed { i, box ->
                        st.setInt(1, id)
                        st.setInt(2, i + 1)
                        st.setString(3, box.boxNo)
                        // Android's java.sql.Timestamp has no LocalDateTime overload: go through epoch millis.
                        st.setTimestamp(4, java.sql.Timestamp(box.scannedAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()))
                        st.addBatch()
                    }
                    st.executeBatch()
                }

                conn.commit()
                id
            } catch (e: Exception) {
                runCatching { conn.rollback() }
                throw if (e is SQLException && e.message.orEmpty().contains("Invalid object name", ignoreCase = true)) {
                    IllegalStateException("Offloading tables are not set up, Please Contact IT", e)
                } else e
            }
        }
    }
}
