package com.bfl.bflwh.data

import com.bfl.bflwh.data.db.DbSession
import com.bfl.bflwh.data.pallet.BoxLabelData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.time.LocalDateTime

/**
 * Warehouse > Build Box from Transfer: one box (USA.dbo.UPCBoxHead + UPCBoxDet) per shop transfer
 * (TransferHeader + TransferDetail in the shop's database), on the logged-in warehouse server.
 *
 * The header is written as the existing 'KSA transfer AutoBox-Create' boxes on the KSA server are: FPreparedBy =
 * Transfer No, ToteID = TransferHeader.StoreIssue, Gender blank.
 *
 * One Transfer No = one box. UPCBoxHead has no shop column, so a transfer is "already boxed" when any box has its
 * number in FPreparedBy, whatever the shop.
 *
 * Text parameters compared with indexed varchar columns are cast to varchar: jTDS sends them as nvarchar, which would
 * scan (and, under holdlock, lock) the whole table.
 */
object BoxFromTransferRepository {

    /** PdaMenuMaster / PdaMenuAccess id (sql/BuildBoxFromTransfer.sql). */
    const val MENU_ID = "nav_build_box_transfer"
    const val REMARKS = "KSA transfer AutoBox-Create"

    private const val NO_ACCESS = "You have no access to Build Box from Transfer"
    private const val LOCK_RESOURCE = "BFLWH.BoxFromTransfer"
    private const val LOCK_TIMEOUT_MS = 15_000

    /** New number taken when another application used ours first, or the server picked us as deadlock victim. */
    private const val SAVE_ATTEMPTS = 5

    /** The shops offered, and the only databases a transfer is ever read from. */
    private const val SHOP_FILTER = "(FCCode = 'AED' or ExportActive = 'Y') and Dataname <> 'ONLINE'"

    /** A shop and the database its transfers are in (several shops can share one). */
    data class Shop(val name: String, val dataName: String)

    /** A transfer that can be boxed. [items] = different item codes. */
    data class Transfer(val shop: Shop, val transferNo: String, val items: Int, val quantity: Long)

    /** The transfer already has [boxNo]. */
    class AlreadyBoxedException(val transferNo: String, val boxNo: String) :
        IllegalStateException("Transfer $transferNo is already used in Box $boxNo")

    suspend fun shops(): List<Shop> = withContext(Dispatchers.IO) {
        withAccess { conn, _ -> shops(conn) }
    }

    /** Checks a scanned transfer: it exists in the shop's database, has valid lines and has no box yet. */
    suspend fun findTransfer(shop: Shop, transferNo: String): Transfer = withContext(Dispatchers.IO) {
        withAccess { conn, _ -> findTransfer(conn, shop, transferNo) }
    }

    /**
     * Creates the transfer's box and returns its Box No; nothing is saved on any error.
     * [retry]: an earlier Save of this transfer ended without an answer (e.g. Wi-Fi lost). It may have been saved, so
     * a box this user made from the transfer is then taken as the result.
     */
    suspend fun save(transfer: Transfer, retry: Boolean): String = withContext(Dispatchers.IO) {
        withAccess { conn, user ->
            saveBox(conn, transfer, user, DbSession.control.warehouseCode, DbSession.control.boxPrefix, retry)
        }
    }

    /** Sticker data of a saved box, read from UPCBoxHead. Reads only: printing never creates a box. */
    suspend fun boxLabel(boxNo: String, transferNo: String, shopName: String): BoxLabelData = withContext(Dispatchers.IO) {
        withAccess { conn, _ -> boxLabel(conn, boxNo, transferNo, shopName) }
    }

    /** Menu access is checked on the server for every call, not only by the hidden menu. */
    private suspend fun <T> withAccess(block: (Connection, User) -> T): T {
        val user = DbSession.user ?: throw IllegalStateException("Not logged in")
        return DbSession.connect().use { conn ->
            requireAccess(conn, user)
            block(conn, user)
        }
    }

    internal fun requireAccess(conn: Connection, user: User) {
        val allowed = conn.prepareStatement(
            "select count(*) from BFLDATA.dbo.PdaMenuAccess a where a.UserId = ? and a.MenuId = ? and a.Access = 'Y' " +
                "and exists (select 1 from BFLDATA.dbo.PdaMenuMaster m where m.MenuId = a.MenuId and m.Access = 'Y')"
        ).use { st ->
            st.setInt(1, user.userId)
            st.setString(2, MENU_ID)
            st.executeQuery().use { rs -> rs.next() && rs.getInt(1) > 0 }
        }
        if (!allowed) throw IllegalStateException(NO_ACCESS)
    }

    internal fun shops(conn: Connection): List<Shop> = conn.createStatement().use { st ->
        st.executeQuery(
            "select ShopName = ltrim(rtrim(ShopName)), Dataname = ltrim(rtrim(Dataname)) from BFLDATA.dbo.DataSettings " +
                "where $SHOP_FILTER order by ShopName"
        ).use { rs ->
            buildList {
                while (rs.next()) {
                    val name = rs.getString("ShopName").orEmpty()
                    val data = rs.getString("Dataname").orEmpty()
                    if (name.isNotEmpty() && data.isNotEmpty()) add(Shop(name, data))
                }
            }.distinct()
        }
    }

    /**
     * The shop's database as a quoted identifier. It comes from the server's own approved list and an existing
     * database (quotename), never from the value the screen holds.
     */
    private fun shopDatabase(conn: Connection, shop: Shop): String = conn.prepareStatement(
        "select Db = quotename(d.name) from BFLDATA.dbo.DataSettings s join sys.databases d on d.name = ltrim(rtrim(s.Dataname)) " +
            "where $SHOP_FILTER and ltrim(rtrim(s.ShopName)) = ? and ltrim(rtrim(s.Dataname)) = ?"
    ).use { st ->
        st.setString(1, shop.name)
        st.setString(2, shop.dataName)
        st.executeQuery().use { rs ->
            if (!rs.next()) throw IllegalStateException("Shop ${shop.name} is not set up for transfers, Please Contact IT")
            rs.getString("Db")
        }
    }

    internal fun findTransfer(conn: Connection, shop: Shop, transferNo: String): Transfer {
        val db = shopDatabase(conn, shop)
        val header = readHeader(conn, db, shop, transferNo)
        existingBox(conn, header.transferNo, lock = false)?.let { throw AlreadyBoxedException(header.transferNo, it.boxNo) }
        val lines = readLines(conn, db, header.transferNo)
        return Transfer(shop, header.transferNo, lines.items, lines.quantity)
    }

    private class Header(val transferNo: String, val storeIssue: String)

    private fun readHeader(conn: Connection, db: String, shop: Shop, transferNo: String): Header = conn.prepareStatement(
        "select TrfNo, StoreIssue from $db.dbo.TransferHeader where TrfNo = cast(? as varchar(50))"
    ).use { st ->
        st.setString(1, transferNo)
        st.executeQuery().use { rs ->
            if (!rs.next()) throw IllegalStateException("Transfer $transferNo not found in ${shop.name}")
            Header(rs.getString("TrfNo").trim(), rs.getString("StoreIssue").orEmpty().trim())
        }
    }

    private class Lines(val rows: Int, val items: Int, val quantity: Long)

    /** Line totals; refuses a transfer whose lines cannot be copied exactly (Qty is a whole number in UPCBoxDet). */
    private fun readLines(conn: Connection, db: String, transferNo: String): Lines = conn.prepareStatement(
        """
        select LineRows = count(*), Items = count(distinct ItemCode), Qty = isnull(sum(Quantity), 0),
               Bad = isnull(sum(case when isnull(ltrim(rtrim(ItemCode)), '') = '' or Quantity is null
                                       or Quantity <= 0 or Quantity <> floor(Quantity) then 1 else 0 end), 0)
        from $db.dbo.TransferDetail where TrfNo = cast(? as varchar(50))
        """.trimIndent()
    ).use { st ->
        st.setString(1, transferNo)
        st.executeQuery().use { rs ->
            rs.next()
            val rows = rs.getInt("LineRows")
            if (rows == 0) throw IllegalStateException("Transfer $transferNo has no items")
            val bad = rs.getInt("Bad")
            if (bad > 0) throw IllegalStateException("Transfer $transferNo has $bad lines with an invalid item code or quantity")
            Lines(rows, rs.getInt("Items"), rs.getBigDecimal("Qty").toLong())
        }
    }

    private class ExistingBox(val boxNo: String, val remarks: String, val userId: Int, val preparedBy: String)

    /** The transfer's box, if any. [lock]: also keeps other sessions from adding one until this transaction ends. */
    private fun existingBox(conn: Connection, transferNo: String, lock: Boolean): ExistingBox? = conn.prepareStatement(
        "select top 1 BoxNo, Remarks, Userid, PreparedBy from USA.dbo.UPCBoxHead " +
            (if (lock) "with (updlock, holdlock) " else "") +
            "where FPreparedBy = cast(? as varchar(100)) order by BoxNo"
    ).use { st ->
        st.setString(1, transferNo)
        st.executeQuery().use { rs ->
            if (!rs.next()) null
            else ExistingBox(
                rs.getString("BoxNo").trim(), rs.getString("Remarks").orEmpty().trim(),
                rs.getInt("Userid"), rs.getString("PreparedBy").orEmpty().trim()
            )
        }
    }

    /** Next Box No of [prefix] + two-digit year, e.g. U26/000001 after no box of that year yet. */
    internal fun nextBoxNo(prefix: String, year: Int, lastBoxNo: String?): String {
        val start = prefix.trim().uppercase().ifEmpty { "U" } + "%02d/".format(year % 100)
        val next = (lastBoxNo?.trim()?.removePrefix(start)?.toIntOrNull() ?: 0) + 1
        check(next <= 999_999) { "Box numbers $start are used up, Please Contact IT" }
        return start + "%06d".format(next)
    }

    /**
     * One transaction per transfer. Session lock (one PDA at a time) > transfer and lines read again > no box yet >
     * next number > UPCBoxHead > UPCBoxDet > written lines compared with the transfer > commit.
     *
     * Other applications number their boxes without this lock, so the number can still be taken in between: the primary
     * key then refuses ours, everything is rolled back and it starts again with the next number.
     */
    internal fun saveBox(
        conn: Connection, transfer: Transfer, user: User, warehouseCode: String, boxPrefix: String, retry: Boolean
    ): String {
        lock(conn)
        conn.autoCommit = false
        try {
            var attempt = 1
            while (true) {
                try {
                    val boxNo = insertBox(conn, transfer, user, warehouseCode, boxPrefix, retry)
                    conn.commit()
                    return boxNo
                } catch (e: Exception) {
                    runCatching { conn.rollback() }
                    if (e !is SQLException || !e.isRetryable() || attempt++ >= SAVE_ATTEMPTS) throw e
                }
            }
        } finally {
            // Released by closing the connection too, if this cannot reach the server.
            runCatching {
                conn.autoCommit = true
                unlock(conn)
            }
        }
    }

    private fun insertBox(
        conn: Connection, transfer: Transfer, user: User, warehouseCode: String, boxPrefix: String, retry: Boolean
    ): String {
        val db = shopDatabase(conn, transfer.shop)
        val header = readHeader(conn, db, transfer.shop, transfer.transferNo)
        existingBox(conn, header.transferNo, lock = true)?.let { box ->
            val ours = box.remarks == REMARKS && box.userId == user.userId && box.preparedBy == user.username
            if (retry && ours) return box.boxNo
            throw AlreadyBoxedException(header.transferNo, box.boxNo)
        }
        val lines = readLines(conn, db, header.transferNo)
        if (lines.items != transfer.items || lines.quantity != transfer.quantity) {
            throw IllegalStateException("Transfer ${header.transferNo} was changed after the scan. Remove it and scan it again")
        }

        // Server date, taken once: the number's year, TrnDate and Time1 always agree (also at midnight on 31/12).
        val now = conn.createStatement().use { st ->
            st.executeQuery("select convert(varchar(19), getdate(), 126)").use { rs -> rs.next(); LocalDateTime.parse(rs.getString(1)) }
        }
        val start = nextBoxNo(boxPrefix, now.year, null).dropLast(6)
        val last = conn.prepareStatement(
            "select max(BoxNo) from USA.dbo.UPCBoxHead where BoxNo like cast(? as varchar(50))"
        ).use { st ->
            st.setString(1, start + "[0-9]".repeat(6))
            st.executeQuery().use { rs -> if (rs.next()) rs.getString(1) else null }
        }
        val boxNo = nextBoxNo(boxPrefix, now.year, last)

        // OraPoNo and Zones stay NULL (as on the existing boxes); the KSA server has no Zones column.
        conn.prepareStatement(
            """
            insert into USA.dbo.UPCBoxHead
                (BoxNo, TrnDate, Time1, NewPallet, PreparedBy, Remarks, Userid, PalletType, Closed, GroupCode, OldBoxNo,
                 Prepared1, Prepared2, WHouse, FWType, FPreparedBy, FPalletType, ISize, Gender, ToteID, LPMDt)
            select ?, convert(smalldatetime, ?, 112), ?, '', ?, ?, ?, 'R1', 'N', '', '',
                   0, 0, ?, '', TrfNo, 'R1', '', '', isnull(ltrim(rtrim(StoreIssue)), ''),
                   isnull(LpmDt, convert(date, ?, 112))
            from $db.dbo.TransferHeader where TrfNo = cast(? as varchar(50))
            """.trimIndent()
        ).use { st ->
            val day = "%04d%02d%02d".format(now.year, now.monthValue, now.dayOfMonth)
            st.setString(1, boxNo)
            st.setString(2, day)
            st.setString(3, "%02d:%02d:%02d".format(now.hour, now.minute, now.second))
            st.setString(4, user.username)
            st.setString(5, REMARKS)
            st.setInt(6, user.userId)
            st.setString(7, warehouseCode)
            st.setString(8, day.take(6) + "01")
            st.setString(9, header.transferNo)
            st.executeUpdate()
        }
        conn.prepareStatement(
            """
            insert into USA.dbo.UPCBoxDet (BoxNo, ItemCode, Qty, QtyIssued, Status, UPC, ImgFile, StoreId, PoNo)
            select ?, ItemCode, Quantity, 0, '', ItemCode, null, null, null
            from $db.dbo.TransferDetail where TrfNo = cast(? as varchar(50))
            """.trimIndent()
        ).use { st ->
            st.setString(1, boxNo)
            st.setString(2, header.transferNo)
            st.executeUpdate()
        }
        verifyLines(conn, boxNo, lines)
        return boxNo
    }

    /** The box holds exactly the transfer's lines; anything else rolls the box back. */
    private fun verifyLines(conn: Connection, boxNo: String, expected: Lines) = conn.prepareStatement(
        "select count(*), isnull(sum(cast(Qty as bigint)), 0) from USA.dbo.UPCBoxDet where BoxNo = cast(? as varchar(25))"
    ).use { st ->
        st.setString(1, boxNo)
        st.executeQuery().use { rs ->
            rs.next()
            if (rs.getInt(1) != expected.rows || (rs.getBigDecimal(2) ?: BigDecimal.ZERO).toLong() != expected.quantity) {
                throw IllegalStateException("Box $boxNo does not match its transfer lines, nothing was saved. Please Contact IT")
            }
        }
    }

    internal fun boxLabel(conn: Connection, boxNo: String, transferNo: String, shopName: String): BoxLabelData =
        conn.prepareStatement(
            "select BoxNo, FPreparedBy, Remarks, PreparedBy, Built = convert(varchar(10), TrnDate, 120) + 'T' + Time1 " +
                "from USA.dbo.UPCBoxHead where BoxNo = cast(? as varchar(25)) and FPreparedBy = cast(? as varchar(100))"
        ).use { st ->
            st.setString(1, boxNo)
            st.setString(2, transferNo)
            st.executeQuery().use { rs ->
                if (!rs.next()) throw IllegalStateException("Box $boxNo of transfer $transferNo is not saved")
                BoxLabelData(
                    containerNo = rs.getString("FPreparedBy").trim(),
                    boxNo = rs.getString("BoxNo").trim(),
                    palletNo = shopName,
                    palletCaption = "Shop :",
                    poNo = "",
                    remarks = rs.getString("Remarks").orEmpty(),
                    userName = rs.getString("PreparedBy").orEmpty(),
                    buildTime = LocalDateTime.parse(rs.getString("Built").trim())
                )
            }
        }

    /**
     * Session lock, as for supplier pallets: with autoCommit off jTDS has no open transaction yet at this point, and
     * sp_getapplock refuses a transaction lock then (-999).
     */
    private fun lock(conn: Connection) {
        val code = conn.prepareStatement(
            "declare @r int; exec @r = sp_getapplock @Resource = ?, @LockMode = 'Exclusive', @LockOwner = 'Session', " +
                "@LockTimeout = ?; select @r"
        ).use { st ->
            st.setString(1, LOCK_RESOURCE)
            st.setInt(2, LOCK_TIMEOUT_MS)
            firstResult(st) { rs -> if (rs.next()) rs.getInt(1) else -999 }
        }
        if (code < 0) throw IllegalStateException("Another PDA is saving boxes, please Save again")
    }

    private fun unlock(conn: Connection) = conn.prepareStatement(
        "exec sp_releaseapplock @Resource = ?, @LockOwner = 'Session'"
    ).use { st ->
        st.setString(1, LOCK_RESOURCE)
        st.execute()
    }

    /** First result set of a statement that starts with an exec (its update counts come first). */
    private fun <T> firstResult(st: PreparedStatement, read: (ResultSet) -> T): T {
        var hasResult = st.execute()
        while (!hasResult && st.updateCount != -1) hasResult = st.moreResults
        if (!hasResult) throw IllegalStateException("No result returned")
        return st.resultSet.use(read)
    }

    /** Box No taken by another application (2627 / 2601), or deadlock victim (1205). */
    private fun SQLException.isRetryable() = errorCode == 2627 || errorCode == 2601 || errorCode == 1205
}
