package com.bfl.bflwh.data

import com.bfl.bflwh.BuildConfig
import com.bfl.bflwh.data.db.DbSession
import com.bfl.bflwh.data.pallet.BoxLabel
import com.bfl.bflwh.data.pallet.BoxLabelData
import com.bfl.bflwh.data.pallet.PalletLabelData
import com.bfl.bflwh.data.pallet.PalletNumbers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Robo > Supplier Boxes: boxes unloaded from an inbound container, put on a pallet, on the logged-in warehouse server.
 * Expected boxes: USA..USAOrgFile (ContNo, ORAPONo = PO, BOL = box no).
 * One Save = one pallet, written in ONE transaction to
 *  - USA.dbo.UsaPallets (pallet), USA.dbo.KNBBoxes (one row per box): as the legacy WMS pallet screens write them;
 *  - BFLDATA.dbo.OffloadingBoxHeader / OffloadingBoxDetail (scan record, with the Pallet No): see sql/OffloadingBoxes.sql.
 * USA, BFLDATA and HODATA are databases of the same SQL Server, so one connection's transaction covers every write.
 */
object OffloadingRepository {

    /** PdaMenuAccess id of the Supplier Boxes menu; checked again on the server at Save and Print. */
    const val MENU_ID = "nav_offloading_boxes"

    /** PdaMenuAccess id needed to print a pallet sticker that was already printed. */
    const val REPRINT_PERMISSION = "perm_supplier_boxes_reprint"

    /** Lock wait at Save while another PDA saves a pallet of the same container. */
    private const val LOCK_TIMEOUT_MS = 15_000

    /** Save attempts when another program (e.g. the desktop WMS) takes the allocated Pallet No meanwhile. */
    private const val SAVE_ATTEMPTS = 3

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
        val excessBy: String = "",
        /** User who scanned the box (pdausers.username), shown in the grid. */
        val scannedBy: String = ""
    )

    /** What is known about a container when it is scanned. */
    data class ContainerInfo(
        /** In USA..USAOrgFile. */
        val found: Boolean,
        /** PO -> expected box keys ([boxKey]); "" holds the boxes without a PO. */
        val boxesByPo: Map<String, Set<String>>,
        /** Group the pallet will get (see [groupName]), "" when none. */
        val groupName: String,
        /** Box key -> pallet it is already saved on (USA.dbo.KNBBoxes), "" = saved without a pallet. */
        val savedBoxes: Map<String, String>
    )

    /** A saved pallet, read back from the database (what Print uses). */
    data class SavedPallet(
        val offloadId: Int,
        val palletNo: String,
        val containerNo: String,
        val poNo: String,
        val groupName: String,
        val remarks: String,
        /** The "User" printed on the sticker: fabsmain user name (legacy), else the PDA user name. */
        val labelUser: String,
        val createdOn: LocalDateTime,
        val boxCount: Int,
        val normalCount: Int,
        val excessCount: Int,
        val printCount: Int
    ) {
        fun labelData() = PalletLabelData(
            containerNo = containerNo,
            palletNo = palletNo,
            poNo = poNo,
            groupName = groupName,
            remarks = remarks,
            userName = labelUser,
            buildTime = createdOn
        )
    }

    data class PalletSaveRequest(
        /** Request id made once per pallet on the PDA: a retried Save returns the first result, nothing is doubled. */
        val saveKey: String,
        val containerNo: String,
        val poNo: String,
        val remarks: String,
        val entryDate: LocalDate,
        val containerFound: Boolean,
        val boxes: List<ScannedBox>
    )

    data class PalletSaveResult(
        val pallet: SavedPallet,
        /** True when this request had already been saved (retry): the first result is returned. */
        val replayed: Boolean,
        /** Set when the read-back after the commit did not find every row (the save itself is committed). */
        val verifyProblem: String?
    )

    /** Boxes already saved for the container; nothing was saved. Key = box no, value = its pallet ("" = none). */
    class BoxConflictException(val conflicts: Map<String, String>) : IllegalStateException(
        "Already saved: " + conflicts.entries.take(5).joinToString { (box, pallet) ->
            if (pallet.isBlank()) box else "$box on $pallet"
        } + (if (conflicts.size > 5) " and ${conflicts.size - 5} more" else "") + ". Delete them and Save again."
    )

    /** The Pallet No was taken between our read and our insert by a program that does not use our lock. */
    private class PalletTakenException : Exception()

    // ---------------------------------------------------------------- container

    /**
     * The container's POs and the box numbers expected under each one (USA..USAOrgFile), its group and the boxes
     * already saved for it. One call per container scan; box scans are then checked without the server.
     */
    suspend fun containerInfo(containerNo: String): ContainerInfo = withContext(Dispatchers.IO) {
        DbSession.connect().use { conn ->
            val byPo = sortedMapOf<String, MutableSet<String>>()
            var found = false
            conn.prepareStatement(
                "select distinct PO = ltrim(rtrim(isnull(ORAPONo, ''))), BoxNo = ltrim(rtrim(isnull(BOL, ''))) " +
                    "from USA..USAOrgFile where ContNo = ?"
            ).use { st ->
                st.setString(1, containerNo)
                st.executeQuery().use { rs ->
                    while (rs.next()) {
                        found = true
                        val box = rs.getString("BoxNo").orEmpty()
                        val boxes = byPo.getOrPut(rs.getString("PO").orEmpty()) { mutableSetOf() }
                        if (box.isNotEmpty()) boxes += boxKey(box, containerNo)
                    }
                }
            }
            ContainerInfo(
                found = found,
                boxesByPo = byPo,
                groupName = groupName(conn, containerNo),
                savedBoxes = savedBoxes(conn, containerNo, includeOffloading = false)
            )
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
     * Pallet group: the first of the container's item groups by description
     * (hodata itemgroup of the HODATA..vUSAOrder rows whose refno = Container No), "" when it has none.
     * vUSAOrder.refno holds the container no (vUSAOrder.Contno is another number).
     */
    private fun groupName(conn: Connection, containerNo: String): String = conn.prepareStatement(
        "select top 1 description from HODATA.dbo.itemgroup " +
            "where groupcode in (select GroupCode from HODATA..vUSAOrder where refno = ?) order by description"
    ).use { st ->
        st.setString(1, containerNo)
        st.executeQuery().use { rs -> if (rs.next()) rs.getString(1).orEmpty().trim() else "" }
    }

    /** Box key -> pallet of the boxes already saved for the container (KNBBoxes, and pallet scans when asked). */
    private fun savedBoxes(conn: Connection, containerNo: String, includeOffloading: Boolean): Map<String, String> {
        val sql = buildString {
            append("select BoxNo = ltrim(rtrim(Boxno)), PalletNo = ltrim(rtrim(isnull(palletno, ''))) from USA.dbo.KNBBoxes where Contno = ?")
            if (includeOffloading) {
                append(
                    " union all select d.BoxNo, d.PalletNo from BFLDATA.dbo.OffloadingBoxDetail d " +
                        "join BFLDATA.dbo.OffloadingBoxHeader h on h.OffloadId = d.OffloadId " +
                        "where h.ContNo = ? and d.PalletNo is not null"
                )
            }
        }
        return conn.prepareStatement(sql).use { st ->
            st.setString(1, containerNo)
            if (includeOffloading) st.setString(2, containerNo)
            st.executeQuery().use { rs ->
                buildMap { while (rs.next()) putIfAbsent(boxKey(rs.getString("BoxNo").orEmpty(), containerNo), rs.getString("PalletNo").orEmpty()) }
            }
        }
    }

    // ---------------------------------------------------------------- pallet number

    /** Pallet numbers of the container in every pallet source: USA.dbo.UsaPallets and the Supplier Boxes scans. */
    private fun existingPalletNos(conn: Connection, containerNo: String): List<String> = conn.prepareStatement(
        "select PalletNo from USA.dbo.UsaPallets where Contno = ? and PalletNo like '%/%' " +
            "union all " +
            "select distinct d.PalletNo from BFLDATA.dbo.OffloadingBoxDetail d " +
            "join BFLDATA.dbo.OffloadingBoxHeader h on h.OffloadId = d.OffloadId where h.ContNo = ? and d.PalletNo is not null"
    ).use { st ->
        st.setString(1, containerNo)
        st.setString(2, containerNo)
        st.executeQuery().use { rs -> buildList { while (rs.next()) rs.getString(1)?.let(::add) } }
    }

    /**
     * Next Pallet No of the container, shown after Generate Pallet. Nothing is reserved: the number is only a
     * preview, allocated for good at Save (another PDA saving first gets it, and Save then takes the next one).
     */
    suspend fun previewPalletNo(containerNo: String, poNo: String): String = withContext(Dispatchers.IO) {
        try {
            DbSession.connect().use { conn ->
                val pallet = PalletNumbers.format(containerNo, poNo, PalletNumbers.nextSequence(existingPalletNos(conn, containerNo)))
                PalletNumbers.palletProblem(pallet)?.let { throw IllegalStateException(it) }
                pallet
            }
        } catch (e: SQLException) {
            throw setupError(e)
        }
    }

    // ---------------------------------------------------------------- save

    /**
     * Saves the pallet: UsaPallets + KNBBoxes + OffloadingBoxHeader / Detail, all or nothing.
     *
     * Allocation: in the transaction, an exclusive lock on the container (sp_getapplock, released at commit /
     * rollback) makes the PDAs save one pallet of a container at a time; under it the pallet numbers are read again
     * from both sources and the next one is inserted. USA.dbo.UsaPallets' primary key (PalletNo) stops a duplicate
     * from any other program; if one took the number meanwhile, the whole save is rolled back and redone with the
     * next number.
     */
    suspend fun savePallet(req: PalletSaveRequest): PalletSaveResult = withContext(Dispatchers.IO) {
        val user = DbSession.user ?: throw IllegalStateException("Not logged in")
        val container = PalletNumbers.normalize(req.containerNo)
        val po = PalletNumbers.normalize(req.poNo)
        val remarks = req.remarks.trim()
        PalletNumbers.containerProblem(container)?.let { throw IllegalStateException(it) }
        PalletNumbers.poProblem(po)?.let { throw IllegalStateException(it) }
        require(req.boxes.isNotEmpty()) { "Please scan at least one Box No" }
        require(remarks.isNotEmpty()) { "Please enter Remarks" }
        require(remarks.length <= PalletNumbers.MAX_REMARKS_LENGTH) { "Remarks may have at most ${PalletNumbers.MAX_REMARKS_LENGTH} characters" }
        req.boxes.firstOrNull { it.boxNo.length > PalletNumbers.MAX_BOX_LENGTH }?.let {
            throw IllegalStateException("Box No ${it.boxNo} is longer than ${PalletNumbers.MAX_BOX_LENGTH} characters")
        }
        require(req.boxes.map { boxKey(it.boxNo, container) }.toSet().size == req.boxes.size) { "The same box is scanned twice" }
        if (user.mainUserId <= 0) {
            throw IllegalStateException("User ${user.username} is not linked to a WMS user (pdausers.mainuserid), Please Contact IT")
        }

        repeat(SAVE_ATTEMPTS) {
            try {
                return@withContext saveOnce(req.copy(containerNo = container, poNo = po, remarks = remarks), user)
            } catch (_: PalletTakenException) {
                // Rolled back: try again with the next free number.
            }
        }
        throw IllegalStateException("No free Pallet No found for $container, please Save again")
    }

    private suspend fun saveOnce(req: PalletSaveRequest, user: User): PalletSaveResult {
        val container = req.containerNo
        val result: PalletSaveResult = DbSession.connect().use { conn ->
            // Session lock, taken before the transaction starts (jTDS opens it only at the first table statement)
            // and released after commit / rollback; closing the connection releases it too.
            lockContainer(conn, container)
            conn.autoCommit = false
            try {
                requireAccess(conn, user, MENU_ID, "You have no access to Offloading - Supplier Boxes")

                // Retried Save (e.g. the reply was lost on Wi-Fi): it is already committed, return it.
                loadPallet(conn, "h.SaveKey = ?", req.saveKey)?.let { saved ->
                    conn.commit()
                    return@use PalletSaveResult(saved, replayed = true, verifyProblem = null)
                }

                val saved = savedBoxes(conn, container, includeOffloading = true)
                val conflicts = req.boxes.mapNotNull { box ->
                    saved[boxKey(box.boxNo, container)]?.let { box.boxNo to it }
                }.toMap()
                if (conflicts.isNotEmpty()) throw BoxConflictException(conflicts)

                val palletNo = PalletNumbers.format(container, req.poNo, PalletNumbers.nextSequence(existingPalletNos(conn, container)))
                PalletNumbers.palletProblem(palletNo)?.let { throw IllegalStateException(it) }
                val group = groupName(conn, container)
                val warehouse = scalar(conn, "select BFLDATA.dbo.getClientlocdetails('Warehouse')").orEmpty().trim()
                if (warehouse.isEmpty()) throw IllegalStateException("Warehouse / IP Changed, Contact IT")

                insertUsaPallet(conn, container, palletNo, user, group, req.remarks, warehouse)
                val offloadId = insertHeader(conn, req, palletNo, group, user)
                insertDetails(conn, offloadId, palletNo, req.boxes)
                insertKnbBoxes(conn, container, palletNo, user, req.remarks, warehouse, req.boxes)

                val pallet = loadPallet(conn, "h.OffloadId = ?", offloadId)
                    ?: throw IllegalStateException("Saved pallet $palletNo not found")
                conn.commit()
                PalletSaveResult(pallet, replayed = false, verifyProblem = null)
            } catch (e: Exception) {
                runCatching { conn.rollback() }
                throw mapSaveError(e)
            } finally {
                runCatching {
                    conn.autoCommit = true
                    unlockContainer(conn, container)
                }
            }
        }
        if (result.replayed) return result
        val problem = runCatching { verify(result.pallet) }.getOrElse { "Could not check the saved pallet: ${it.message}" }
        return result.copy(verifyProblem = problem)
    }

    private fun lockResource(containerNo: String) = "BFLWH.SupplierPallet.$containerNo"

    /**
     * Container pallet lock, owned by the session (connection). Fails (nothing saved) when not granted in time.
     * Not a transaction lock: with autoCommit off jTDS has no open transaction yet at this point, and
     * sp_getapplock refuses a transaction lock then (-999).
     */
    private fun lockContainer(conn: Connection, containerNo: String) {
        val code = conn.prepareStatement(
            "declare @r int; " +
                "exec @r = sp_getapplock @Resource = ?, @LockMode = 'Exclusive', @LockOwner = 'Session', @LockTimeout = ?; " +
                "select @r"
        ).use { st ->
            st.setString(1, lockResource(containerNo))
            st.setInt(2, LOCK_TIMEOUT_MS)
            firstResult(st) { rs -> if (rs.next()) rs.getInt(1) else -999 }
        }
        // 0 = granted, 1 = granted after waiting; -1 timeout, -2 cancelled, -3 deadlock, -999 error.
        when {
            code >= 0 -> Unit
            code == -1 -> throw IllegalStateException("Another PDA is saving a pallet of $containerNo, please Save again")
            else -> throw IllegalStateException("Cannot lock container $containerNo for saving (code $code), please Save again")
        }
    }

    private fun unlockContainer(conn: Connection, containerNo: String) {
        conn.prepareStatement(
            "if applock_mode('public', ?, 'Session') <> 'NoLock' exec sp_releaseapplock @Resource = ?, @LockOwner = 'Session'"
        ).use { st ->
            st.setString(1, lockResource(containerNo))
            st.setString(2, lockResource(containerNo))
            st.execute()
        }
    }

    private fun insertUsaPallet(
        conn: Connection, containerNo: String, palletNo: String, user: User, group: String, remarks: String, warehouse: String
    ) {
        try {
            // As the legacy pallet screens: trndate = date only, Closed = 'N' (open pallet).
            conn.prepareStatement(
                "insert into USA.dbo.UsaPallets (Contno, PalletNo, trndate, userid, Closed, GroupName, Remarks, whouse) " +
                    "values (?, ?, cast(getdate() as date), ?, 'N', ?, ?, ?)"
            ).use { st ->
                st.setString(1, containerNo)
                st.setString(2, palletNo)
                st.setInt(3, user.mainUserId)
                if (group.isEmpty()) st.setNull(4, java.sql.Types.VARCHAR) else st.setString(4, group)
                st.setString(5, remarks)
                st.setString(6, warehouse)
                st.executeUpdate()
            }
        } catch (e: SQLException) {
            if (e.isDuplicateKey()) throw PalletTakenException()
            throw e
        }
    }

    private fun insertHeader(conn: Connection, req: PalletSaveRequest, palletNo: String, group: String, user: User): Int {
        val excessCount = req.boxes.count { it.type == BoxType.EXCESS }
        return conn.prepareStatement(
            """
            insert into BFLDATA.dbo.OffloadingBoxHeader
                (ContNo, PONo, EntryDate, ContFound, BoxCount, NormalCount, ExcessCount,
                 UserId, UserName, Warehouse, DeviceId, AppVersion,
                 PalletNo, GroupName, Remarks, SaveKey, MainUserId)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
            select OffloadId = cast(scope_identity() as int);
            """.trimIndent()
        ).use { st ->
            st.setString(1, req.containerNo)
            st.setString(2, req.poNo)
            st.setDate(3, java.sql.Date.valueOf(req.entryDate.toString()))
            st.setString(4, if (req.containerFound) "Y" else "N")
            st.setInt(5, req.boxes.size)
            st.setInt(6, req.boxes.size - excessCount)
            st.setInt(7, excessCount)
            st.setInt(8, user.userId)
            st.setString(9, user.username)
            st.setString(10, DbSession.control.warehouseCode)
            st.setString(11, DbSession.deviceId)
            st.setString(12, BuildConfig.VERSION_NAME)
            st.setString(13, palletNo)
            if (group.isEmpty()) st.setNull(14, java.sql.Types.VARCHAR) else st.setString(14, group)
            st.setString(15, req.remarks)
            st.setString(16, req.saveKey)
            st.setInt(17, user.mainUserId)
            firstResult(st) { rs ->
                if (!rs.next()) throw IllegalStateException("No OffloadId returned")
                rs.getInt(1)
            }
        }
    }

    private fun insertDetails(conn: Connection, offloadId: Int, palletNo: String, boxes: List<ScannedBox>) {
        conn.prepareStatement(
            "insert into BFLDATA.dbo.OffloadingBoxDetail " +
                "(OffloadId, SeqNo, BoxNo, ScanTime, BoxType, IsExcess, ExcessReason, ExcessBy, PalletNo) " +
                "values (?, ?, ?, ?, ?, ?, ?, ?, ?)"
        ).use { st ->
            boxes.forEachIndexed { i, box ->
                val excess = box.type == BoxType.EXCESS
                st.setInt(1, offloadId)
                st.setInt(2, i + 1)
                st.setString(3, box.boxNo)
                // Android's java.sql.Timestamp has no LocalDateTime overload: go through epoch millis.
                st.setTimestamp(4, java.sql.Timestamp(box.scannedAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()))
                st.setString(5, box.type.code)
                st.setBoolean(6, excess)
                if (excess && box.excessReason.isNotBlank()) st.setString(7, box.excessReason.trim().take(500))
                else st.setNull(7, java.sql.Types.VARCHAR)
                if (excess) st.setString(8, box.excessBy) else st.setNull(8, java.sql.Types.VARCHAR)
                st.setString(9, palletNo)
                st.addBatch()
            }
            st.executeBatch()
        }
    }

    /** One KNBBoxes row per box, as the legacy box screens: closed = 'N', trndate = date only, same Remarks. */
    private fun insertKnbBoxes(
        conn: Connection, containerNo: String, palletNo: String, user: User, remarks: String, warehouse: String,
        boxes: List<ScannedBox>
    ) {
        conn.prepareStatement(
            "insert into USA.dbo.KNBBoxes (palletno, Boxno, trndate, userid, closed, Contno, Remarks, whouse) " +
                "values (?, ?, cast(getdate() as date), ?, 'N', ?, ?, ?)"
        ).use { st ->
            boxes.forEach { box ->
                st.setString(1, palletNo)
                st.setString(2, box.boxNo)
                st.setInt(3, user.mainUserId)
                st.setString(4, containerNo)
                st.setString(5, remarks)
                st.setString(6, warehouse)
                st.addBatch()
            }
            st.executeBatch()
        }
    }

    /** Read-back after the commit: the pallet once in UsaPallets, and every box in KNBBoxes and the scan detail. */
    private suspend fun verify(p: SavedPallet): String? = DbSession.connect().use { conn ->
        conn.prepareStatement(
            "select up = (select count(*) from USA.dbo.UsaPallets where PalletNo = ?), " +
                "knb = (select count(*) from USA.dbo.KNBBoxes where palletno = ?), " +
                "det = (select count(*) from BFLDATA.dbo.OffloadingBoxDetail where PalletNo = ?)"
        ).use { st ->
            repeat(3) { st.setString(it + 1, p.palletNo) }
            st.executeQuery().use { rs ->
                rs.next()
                val up = rs.getInt("up")
                val knb = rs.getInt("knb")
                val det = rs.getInt("det")
                if (up == 1 && knb == p.boxCount && det == p.boxCount) null
                else "Check pallet ${p.palletNo}: USA Pallets $up, KNB Boxes $knb, scanned $det of ${p.boxCount} boxes. Please Contact IT"
            }
        }
    }

    // ---------------------------------------------------------------- print

    data class PrintJob(val pallet: SavedPallet, val reprint: Boolean)

    /**
     * Saved pallet to print [palletNo] from, after the server-side checks: Supplier Boxes access, and the reprint
     * permission when its sticker was already printed. Only Supplier Boxes pallets can be printed here.
     */
    suspend fun printJob(palletNo: String): PrintJob = withContext(Dispatchers.IO) {
        val user = DbSession.user ?: throw IllegalStateException("Not logged in")
        val pallet = PalletNumbers.normalize(palletNo)
        if (pallet.isEmpty()) throw IllegalStateException("Please enter Pallet No")
        try {
            DbSession.connect().use { conn ->
                requireAccess(conn, user, MENU_ID, "You have no access to Offloading - Supplier Boxes")
                val saved = loadPallet(conn, "h.PalletNo = ?", pallet)
                    ?: throw IllegalStateException("Pallet $pallet is not a saved Offloading - Supplier Boxes pallet")
                val reprint = saved.printCount > 0
                if (reprint) {
                    requireAccess(
                        conn, user, REPRINT_PERMISSION,
                        "Pallet $pallet sticker was already printed. Reprint needs the Offloading - Supplier Boxes Reprint permission, Please Contact IT"
                    )
                }
                PrintJob(saved, reprint)
            }
        } catch (e: SQLException) {
            throw setupError(e)
        }
    }

    /** Print audit: one log row per attempt; a sent label also counts on the pallet (later prints are reprints). */
    suspend fun logPrint(job: PrintJob, printer: String, error: String?) = withContext(Dispatchers.IO) {
        val user = DbSession.user ?: return@withContext
        DbSession.connect().use { conn ->
            conn.autoCommit = false
            try {
                conn.prepareStatement(
                    "insert into BFLDATA.dbo.OffloadingPalletPrintLog " +
                        "(OffloadId, PalletNo, UserId, UserName, Printer, IsReprint, Status, Error, DeviceId) " +
                        "values (?, ?, ?, ?, ?, ?, ?, ?, ?)"
                ).use { st ->
                    st.setInt(1, job.pallet.offloadId)
                    st.setString(2, job.pallet.palletNo)
                    st.setInt(3, user.userId)
                    st.setString(4, user.username)
                    st.setString(5, printer.take(100))
                    st.setBoolean(6, job.reprint)
                    st.setString(7, if (error == null) "SENT" else "FAILED")
                    if (error == null) st.setNull(8, java.sql.Types.VARCHAR) else st.setString(8, error.take(500))
                    st.setString(9, DbSession.deviceId)
                    st.executeUpdate()
                }
                if (error == null) {
                    conn.prepareStatement(
                        "update BFLDATA.dbo.OffloadingBoxHeader set PrintCount = PrintCount + 1, LastPrintedOn = getdate() where OffloadId = ?"
                    ).use { st ->
                        st.setInt(1, job.pallet.offloadId)
                        st.executeUpdate()
                    }
                }
                conn.commit()
            } catch (e: Exception) {
                runCatching { conn.rollback() }
                throw e
            }
        }
    }

    // ---------------------------------------------------------------- box label

    /** One saved box of a saved pallet, to print its label from. [boxNo] is the Box No exactly as saved. */
    data class BoxPrintJob(val pallet: SavedPallet, val boxNo: String) {
        fun labelData() = BoxLabelData(
            containerNo = pallet.containerNo,
            boxNo = boxNo,
            palletNo = pallet.palletNo,
            poNo = pallet.poNo,
            remarks = pallet.remarks,
            userName = pallet.labelUser,
            buildTime = pallet.createdOn
        )
    }

    /**
     * Box labels of saved boxes, after the server-side checks: Supplier Boxes access, the pallet is the saved pallet
     * [offloadId] / [palletNo], and every one of [boxNos] is saved on that pallet both in the scan record and in
     * USA.dbo.KNBBoxes. If any box is of another pallet or not saved, nothing is printed. Reads only: nothing is
     * written. Jobs come back in the order of [boxNos], each with the Box No exactly as saved.
     * Any Supplier Boxes user can print box labels, as often as needed.
     */
    suspend fun boxPrintJobs(offloadId: Int, palletNo: String, boxNos: List<String>): List<BoxPrintJob> =
        withContext(Dispatchers.IO) {
            val user = DbSession.user ?: throw IllegalStateException("Not logged in")
            val wanted = boxNos.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.uppercase() }
            if (wanted.isEmpty()) throw IllegalStateException("Please select at least one saved box")
            try {
                DbSession.connect().use { conn ->
                    requireAccess(conn, user, MENU_ID, "You have no access to Offloading - Supplier Boxes")
                    val pallet = loadPallet(conn, "h.OffloadId = ?", offloadId)
                        ?.takeIf { it.palletNo.equals(palletNo.trim(), ignoreCase = true) }
                        ?: throw IllegalStateException("Pallet ${palletNo.trim()} is not a saved Offloading - Supplier Boxes pallet")
                    // Upper-case Box No -> Box No as saved, for the boxes saved on this pallet in both tables.
                    val saved = conn.prepareStatement(
                        "select d.BoxNo from BFLDATA.dbo.OffloadingBoxDetail d " +
                            "where d.OffloadId = ? and d.PalletNo = ? " +
                            "and exists (select 1 from USA.dbo.KNBBoxes k where k.palletno = d.PalletNo and k.Boxno = d.BoxNo)"
                    ).use { st ->
                        st.setInt(1, pallet.offloadId)
                        st.setString(2, pallet.palletNo)
                        st.executeQuery().use { rs ->
                            buildMap { while (rs.next()) rs.getString(1).orEmpty().trim().let { put(it.uppercase(), it) } }
                        }
                    }
                    val missing = wanted.filter { it.uppercase() !in saved }
                    if (missing.isNotEmpty()) {
                        throw IllegalStateException(
                            "Not saved on pallet ${pallet.palletNo}: " + missing.take(5).joinToString() +
                                (if (missing.size > 5) " and ${missing.size - 5} more" else "")
                        )
                    }
                    wanted.map { box ->
                        val boxNo = saved.getValue(box.uppercase())
                        BoxLabel.boxProblem(boxNo)?.let { throw IllegalStateException(it) }
                        BoxPrintJob(pallet, boxNo)
                    }
                }
            } catch (e: SQLException) {
                throw setupError(e)
            }
        }

    /**
     * Box label print audit: one OffloadingPalletPrintLog row per attempt, with the Box No; [error] null = sent.
     * IsReprint = that box label was sent before. The pallet's PrintCount is not changed (pallet stickers only).
     */
    suspend fun logBoxPrints(attempts: List<Pair<BoxPrintJob, String?>>, printer: String) = withContext(Dispatchers.IO) {
        val user = DbSession.user ?: return@withContext
        if (attempts.isEmpty()) return@withContext
        DbSession.connect().use { conn ->
            conn.prepareStatement(
                "insert into BFLDATA.dbo.OffloadingPalletPrintLog " +
                    "(OffloadId, PalletNo, BoxNo, UserId, UserName, Printer, IsReprint, Status, Error, DeviceId) " +
                    "select ?, ?, ?, ?, ?, ?, " +
                    "case when exists (select 1 from BFLDATA.dbo.OffloadingPalletPrintLog " +
                    "where OffloadId = ? and BoxNo = ? and Status = 'SENT') then 1 else 0 end, ?, ?, ?"
            ).use { st ->
                attempts.forEach { (job, error) ->
                    st.setInt(1, job.pallet.offloadId)
                    st.setString(2, job.pallet.palletNo)
                    st.setString(3, job.boxNo)
                    st.setInt(4, user.userId)
                    st.setString(5, user.username)
                    st.setString(6, printer.take(100))
                    st.setInt(7, job.pallet.offloadId)
                    st.setString(8, job.boxNo)
                    st.setString(9, if (error == null) "SENT" else "FAILED")
                    if (error == null) st.setNull(10, java.sql.Types.VARCHAR) else st.setString(10, error.take(500))
                    st.setString(11, DbSession.deviceId)
                    st.addBatch()
                }
                st.executeBatch()
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    /** One saved pallet by a header condition ([where] uses alias h and one parameter). */
    private fun loadPallet(conn: Connection, where: String, value: Any): SavedPallet? = conn.prepareStatement(
        """
        select h.OffloadId, h.ContNo, h.PONo, h.PalletNo, h.CreatedOn, h.BoxCount, h.NormalCount, h.ExcessCount, h.PrintCount,
               GroupName = coalesce(p.GroupName, h.GroupName, ''),
               Remarks = coalesce(p.Remarks, h.Remarks, ''),
               LabelUser = coalesce((select top 1 u.username from FABSMAIN.dbo.[user] u where u.userid = h.MainUserId), h.UserName)
        from BFLDATA.dbo.OffloadingBoxHeader h
        left join USA.dbo.UsaPallets p on p.PalletNo = h.PalletNo
        where h.PalletNo is not null and $where
        """.trimIndent()
    ).use { st ->
        when (value) {
            is Int -> st.setInt(1, value)
            else -> st.setString(1, value.toString())
        }
        st.executeQuery().use { rs ->
            if (!rs.next()) null else SavedPallet(
                offloadId = rs.getInt("OffloadId"),
                palletNo = rs.getString("PalletNo").orEmpty().trim(),
                containerNo = rs.getString("ContNo").orEmpty().trim(),
                poNo = rs.getString("PONo").orEmpty().trim(),
                groupName = rs.getString("GroupName").orEmpty().trim(),
                remarks = rs.getString("Remarks").orEmpty().trim(),
                labelUser = rs.getString("LabelUser").orEmpty().trim(),
                createdOn = rs.getTimestamp("CreatedOn").let {
                    Instant.ofEpochMilli(it.time).atZone(ZoneId.systemDefault()).toLocalDateTime()
                },
                boxCount = rs.getInt("BoxCount"),
                normalCount = rs.getInt("NormalCount"),
                excessCount = rs.getInt("ExcessCount"),
                printCount = rs.getInt("PrintCount")
            )
        }
    }

    /** Menu / permission check on the server (PdaMenuAccess + PdaMenuMaster), not only the hidden menu on the PDA. */
    private fun requireAccess(conn: Connection, user: User, menuId: String, message: String) {
        val allowed = conn.prepareStatement(
            "select count(*) from BFLDATA.dbo.PdaMenuAccess a where a.UserId = ? and a.MenuId = ? and a.Access = 'Y' " +
                "and exists (select 1 from BFLDATA.dbo.PdaMenuMaster m where m.MenuId = a.MenuId and m.Access = 'Y')"
        ).use { st ->
            st.setInt(1, user.userId)
            st.setString(2, menuId)
            st.executeQuery().use { rs -> rs.next() && rs.getInt(1) > 0 }
        }
        if (!allowed) throw IllegalStateException(message)
    }

    private fun scalar(conn: Connection, sql: String): String? = conn.createStatement().use { st ->
        st.executeQuery(sql).use { rs -> if (rs.next()) rs.getString(1) else null }
    }

    /** First result set of a statement that starts with an insert / exec (their update counts come first). */
    private fun <T> firstResult(st: PreparedStatement, read: (ResultSet) -> T): T {
        var hasResult = st.execute()
        while (!hasResult && st.updateCount != -1) hasResult = st.moreResults
        if (!hasResult) throw IllegalStateException("No result returned")
        return st.resultSet.use(read)
    }

    /** Primary key / unique index violation (2627 / 2601). */
    private fun SQLException.isDuplicateKey(): Boolean =
        errorCode == 2627 || errorCode == 2601 ||
            message.orEmpty().contains("PRIMARY KEY", ignoreCase = true) && message.orEmpty().contains("duplicate", ignoreCase = true)

    private fun mapSaveError(e: Exception): Exception = when (e) {
        is PalletTakenException, is BoxConflictException -> e
        is SQLException -> setupError(e)
        else -> e
    }

    /** Missing tables / columns (SQL script not run on this server) as a message for the user. */
    private fun setupError(e: SQLException): Exception {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("Invalid object name", ignoreCase = true) ->
                IllegalStateException("Supplier Boxes tables are not set up, Please Contact IT", e)
            msg.contains("Invalid column name", ignoreCase = true) ->
                IllegalStateException("Supplier Boxes tables need the Pallet update, Please Contact IT", e)
            else -> e
        }
    }
}
