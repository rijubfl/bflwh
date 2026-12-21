package com.bfl.bflwh.data

import com.bfl.bflwh.BuildConfig
import com.bfl.bflwh.data.db.DbSession
import com.bfl.bflwh.data.pallet.BoxLabel
import com.bfl.bflwh.data.pallet.BoxLabelData
import com.bfl.bflwh.data.pallet.PalletLabelData
import com.bfl.bflwh.data.pallet.PalletNumbers
import com.bfl.bflwh.data.pallet.PalletReuse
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
 * Before Save (1.11+): Generate Pallet reserves the Pallet No, its sticker is printed and scanned back to verify the
 * pallet, and boxes without a sticker get generated Box Nos (printed, stuck on, scanned). These steps write only the
 * reservation and label print log tables (sql/OffloadingBoxes.sql step 7).
 * One Save = one pallet, written in ONE transaction to
 *  - USA.dbo.UsaPallets (pallet), USA.dbo.KNBBoxes (one row per box): as the legacy WMS pallet screens write them;
 *  - BFLDATA.dbo.OffloadingBoxHeader / OffloadingBoxDetail (scan record, with the Pallet No): see sql/OffloadingBoxes.sql.
 * USA, BFLDATA and HODATA are databases of the same SQL Server, so one connection's transaction covers every write.
 */
object OffloadingRepository {

    /** PdaMenuAccess id of the Supplier Boxes menu; checked again on the server at Save and Print. */
    const val MENU_ID = "nav_offloading_boxes"

    /** PdaMenuAccess id needed to print the sticker of a SAVED pallet again (Print > Print Pallet Label, reprint icon). */
    const val REPRINT_PERMISSION = "perm_supplier_boxes_reprint"

    /**
     * Reprints of a reserved pallet's sticker (before Save) allowed after its first print; any Supplier Boxes user may
     * use them. Set per warehouse in BFLDATA.dbo.OffloadingSetting ([MAX_REPRINTS_SETTING]); this is the default.
     */
    const val DEFAULT_MAX_REPRINTS = 4
    private const val MAX_REPRINTS_SETTING = "PalletStickerMaxReprints"
    const val REPRINT_LIMIT_MESSAGE = "Maximum reprint limit reached. Contact your supervisor."

    /** Lock wait while another PDA reserves, generates or saves for the same container. */
    private const val LOCK_TIMEOUT_MS = 15_000

    enum class BoxType(val code: String, val label: String) {
        /** Shown as "Matched" (box is under the selected PO); saved as NORMAL. */
        NORMAL("NORMAL", "Matched"),
        EXCESS("EXCESS", "Excess")
    }

    /** Where a box's sticker comes from; saved in OffloadingBoxDetail.BoxSource. */
    enum class BoxSource(val code: String, val label: String) {
        /** The supplier's sticker (or one already on the box). */
        EXISTING("EXISTING", "Existing"),
        /** A Box No generated for this pallet on the PDA (Generate Box Stickers), printed and stuck on. */
        GENERATED("GENERATED", "Generated")
    }

    /** One scanned box. Excess boxes keep who added them and the optional reason (audit). */
    data class ScannedBox(
        val boxNo: String,
        val scannedAt: LocalDateTime,
        val type: BoxType = BoxType.NORMAL,
        val excessReason: String = "",
        val excessBy: String = "",
        /** User who scanned the box (pdausers.username), shown in the grid. */
        val scannedBy: String = "",
        val source: BoxSource = BoxSource.EXISTING
    )

    /** A generated box label of another pallet (or a cancelled one): never accepted as a box of this pallet. */
    data class ReservedBox(val palletNo: String, val status: String)

    /** What is known about a container when it is scanned. */
    data class ContainerInfo(
        /** In USA..USAOrgFile. */
        val found: Boolean,
        /** PO -> expected box keys ([boxKey]); "" holds the boxes without a PO. */
        val boxesByPo: Map<String, Set<String>>,
        /** Group the pallet will get (see [groupName]), "" when none. */
        val groupName: String,
        /** Box key -> pallet it is already saved on (USA.dbo.KNBBoxes), "" = saved without a pallet. */
        val savedBoxes: Map<String, String>,
        /** Box key -> pallet of every Box No generated for this container (any status). */
        val reservedBoxes: Map<String, ReservedBox>
    )

    /** A Box No generated for a reserved pallet (Generate Box Stickers). */
    data class GeneratedBox(val boxNo: String, val seq: Int, val printCount: Int, val status: String)

    /**
     * A pallet reserved by Generate Pallet, before Save. Nothing is in UsaPallets / KNBBoxes / the scan record yet;
     * the number is kept for this PDA session (and never given out again). Sticker values come from this row.
     */
    data class PalletReservation(
        val palletNo: String,
        val containerNo: String,
        val poNo: String,
        val groupName: String,
        val remarks: String,
        val labelUser: String,
        val reservedOn: LocalDateTime,
        /** = the Save request id: Save must come from the session that reserved the pallet. */
        val sessionKey: String,
        val status: String,
        val printCount: Int,
        val verified: Boolean,
        val boxes: List<GeneratedBox>,
        /** An open pallet of this user / device / container / PO was taken up again instead of reserving a new one. */
        val resumed: Boolean = false,
        /** Reprints allowed after the first print (the warehouse setting). */
        val maxReprints: Int = DEFAULT_MAX_REPRINTS
    ) {
        /** Reprints used: stickers sent to a printer after the first one. A print that was not sent does not count. */
        val reprintsUsed: Int get() = (printCount - 1).coerceAtLeast(0)

        /** The first print and all allowed reprints are used: no more pallet stickers before Save. */
        val reprintLimitReached: Boolean get() = printCount > maxReprints
        fun labelData() = PalletLabelData(
            containerNo = containerNo,
            palletNo = palletNo,
            poNo = poNo,
            groupName = groupName,
            remarks = remarks,
            userName = labelUser,
            buildTime = reservedOn
        )

        fun boxLabelData(boxNo: String) = BoxLabelData(
            containerNo = containerNo,
            boxNo = boxNo,
            palletNo = palletNo,
            poNo = poNo,
            remarks = remarks,
            userName = labelUser,
            buildTime = reservedOn
        )
    }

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
        /** Label Build Date: when the pallet was reserved (its first sticker), else when it was saved (before 1.11). */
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
        /**
         * Request id made once per pallet on the PDA (= the reservation's session key): a retried Save returns the
         * first result, nothing is doubled.
         */
        val saveKey: String,
        /** The reserved, printed and verified Pallet No: saved as it is (never renumbered at Save). */
        val palletNo: String,
        /** Generated labels of this pallet that were not scanned are cancelled (the user confirmed); else Save stops. */
        val cancelPendingLabels: Boolean,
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

    /** Generated labels of the pallet that are not scanned: Save needs the user's OK to cancel them. Nothing saved. */
    class PendingLabelsException(val pending: List<String>) : IllegalStateException(
        "${pending.size} generated box label(s) not scanned: " + pending.take(5).joinToString() +
            (if (pending.size > 5) " and ${pending.size - 5} more" else "")
    )

    /** Most box labels one Generate Box Stickers request may create (no accidental large print jobs). */
    const val MAX_BOX_STICKERS_PER_BATCH = 50

    private const val OPEN = "OPEN"

    // ---------------------------------------------------------------- container

    /**
     * The container's POs and the box numbers expected under each one (USA..USAOrgFile), its group and the boxes
     * already saved for it. One call per container scan; box scans are then checked without the server.
     */
    suspend fun containerInfo(containerNo: String): ContainerInfo = withContext(Dispatchers.IO) {
        try {
            containerInfoOnce(containerNo)
        } catch (e: SQLException) {
            throw setupError(e)
        }
    }

    private suspend fun containerInfoOnce(containerNo: String): ContainerInfo =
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
                savedBoxes = savedBoxes(conn, containerNo, includeOffloading = false),
                reservedBoxes = reservedBoxes(conn, containerNo)
            )
        }

    /** Box key -> pallet and status of every Box No generated for the container (OffloadingBoxReservation). */
    private fun reservedBoxes(conn: Connection, containerNo: String): Map<String, ReservedBox> = conn.prepareStatement(
        "select BoxNo, PalletNo, Status from BFLDATA.dbo.OffloadingBoxReservation where ContNo = ?"
    ).use { st ->
        st.setString(1, containerNo)
        st.executeQuery().use { rs ->
            buildMap {
                while (rs.next()) {
                    put(
                        boxKey(rs.getString("BoxNo").orEmpty(), containerNo),
                        ReservedBox(rs.getString("PalletNo").orEmpty().trim(), rs.getString("Status").orEmpty().trim())
                    )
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

    /**
     * Saved pallet numbers of the container: USA.dbo.UsaPallets (the authority; also rows whose Pallet No starts with
     * the container under another Contno, as UsaPallets' key is the Pallet No text) and the Supplier Boxes scan
     * record (header and boxes). The container is letters and digits only, so the LIKE patterns have no wildcards.
     */
    private fun savedPalletNos(conn: Connection, containerNo: String): List<String> = conn.prepareStatement(
        "select PalletNo from USA.dbo.UsaPallets where (Contno = ? or PalletNo like ? or PalletNo like ?) and PalletNo like '%/%' " +
            "union " +
            "select PalletNo from BFLDATA.dbo.OffloadingBoxHeader where ContNo = ? and PalletNo is not null " +
            "union " +
            "select d.PalletNo from BFLDATA.dbo.OffloadingBoxDetail d " +
            "join BFLDATA.dbo.OffloadingBoxHeader h on h.OffloadId = d.OffloadId where h.ContNo = ? and d.PalletNo is not null"
    ).use { st ->
        st.setString(1, containerNo)
        st.setString(2, "$containerNo-%")
        st.setString(3, "$containerNo/%")
        st.setString(4, containerNo)
        st.setString(5, containerNo)
        st.executeQuery().use { rs -> buildList { while (rs.next()) rs.getString(1)?.let(::add) } }
    }

    /**
     * Pallet number reuse needs SQL step 9 (PrintTracked, PrintRequestedOn, ReuseCount and the history table).
     * Without it nothing is reused and print requests are not recorded: the numbers keep going up, as before 1.13.
     */
    private fun reuseSupported(conn: Connection): Boolean = conn.createStatement().use { st ->
        st.executeQuery(
            "select case when col_length('BFLDATA.dbo.OffloadingPalletReservation', 'PrintTracked') is not null " +
                "and col_length('BFLDATA.dbo.OffloadingPalletReservation', 'PrintRequestedOn') is not null " +
                "and col_length('BFLDATA.dbo.OffloadingPalletReservation', 'ReuseCount') is not null " +
                "and object_id('BFLDATA.dbo.OffloadingPalletReservationHistory', 'U') is not null then 1 else 0 end"
        ).use { rs -> rs.next() && rs.getInt(1) == 1 }
    }

    /**
     * Every reservation of the container (any status), with what is known about its prints. Read with update locks
     * held to the end of the Generate transaction (inside the container lock as well).
     */
    private fun containerReservations(conn: Connection, containerNo: String, reuse: Boolean): List<PalletReuse.Reservation> {
        val tracked = if (reuse) "r.PrintTracked" else "0"
        val requested = if (reuse) "case when r.PrintRequestedOn is null then 0 else 1 end" else "1"
        return conn.prepareStatement(
            """
            select r.PalletNo, r.Seq, r.Status, r.PrintCount,
                   Printed = case when r.LastPrintedOn is null then 0 else 1 end,
                   Verified = case when r.VerifiedOn is null then 0 else 1 end,
                   Saved = case when r.OffloadId is null then 0 else 1 end,
                   PrintTracked = $tracked,
                   PrintRequested = $requested,
                   BoxLabels = case when exists (select 1 from BFLDATA.dbo.OffloadingBoxReservation b where b.PalletNo = r.PalletNo)
                                    then 1 else 0 end,
                   PrintLog = case when exists (select 1 from BFLDATA.dbo.OffloadingLabelPrintLog l where l.PalletNo = r.PalletNo)
                                   then 1 else 0 end
            from BFLDATA.dbo.OffloadingPalletReservation r with (updlock, holdlock)
            where r.ContNo = ?
            """.trimIndent()
        ).use { st ->
            st.setString(1, containerNo)
            st.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            PalletReuse.Reservation(
                                palletNo = rs.getString("PalletNo").orEmpty().trim(),
                                seq = rs.getInt("Seq"),
                                status = rs.getString("Status").orEmpty().trim(),
                                printTracked = rs.getInt("PrintTracked") == 1,
                                printRequested = rs.getInt("PrintRequested") == 1,
                                printCount = rs.getInt("PrintCount"),
                                printed = rs.getInt("Printed") == 1,
                                verified = rs.getInt("Verified") == 1,
                                saved = rs.getInt("Saved") == 1,
                                hasBoxLabels = rs.getInt("BoxLabels") == 1,
                                hasPrintLog = rs.getInt("PrintLog") == 1
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * Gives the cancelled, never printed reservation [old] to this session as [palletNo] (same sequence; the PO may
     * differ). Its state before is copied to OffloadingPalletReservationHistory first, then the row is reopened in
     * place, so the container keeps one row per sequence. The update repeats every never-printed condition: if any
     * no longer holds, nothing is changed and the whole Generate is rolled back.
     */
    private fun reuseReservation(
        conn: Connection, old: PalletReuse.Reservation, palletNo: String, container: String, po: String, remarks: String,
        sessionKey: String, user: User
    ) {
        conn.prepareStatement(
            """
            insert into BFLDATA.dbo.OffloadingPalletReservationHistory
                (PalletNo, ContNo, PONo, Seq, GroupName, Remarks, Status, SessionKey, UserId, UserName, MainUserId,
                 DeviceId, ReservedOn, PrintCount, ClosedOn, ClosedBy, ReusedAsPalletNo, ReusedSessionKey, ReusedBy)
            select PalletNo, ContNo, PONo, Seq, GroupName, Remarks, Status, SessionKey, UserId, UserName, MainUserId,
                   DeviceId, ReservedOn, PrintCount, ClosedOn, ClosedBy, ?, ?, ?
            from BFLDATA.dbo.OffloadingPalletReservation
            where PalletNo = ? and Status = 'CANCELLED'
            """.trimIndent()
        ).use { st ->
            st.setString(1, palletNo)
            st.setString(2, sessionKey)
            st.setString(3, user.username)
            st.setString(4, old.palletNo)
            if (st.executeUpdate() != 1) throw IllegalStateException("Pallet ${old.palletNo} changed meanwhile, please Generate Pallet again")
        }
        val reopened = conn.prepareStatement(
            """
            update r set PalletNo = ?, PONo = ?, GroupName = ?, Remarks = ?, Status = 'OPEN', SessionKey = ?,
                         UserId = ?, UserName = ?, MainUserId = ?, DeviceId = ?, ReservedOn = getdate(),
                         PrintCount = 0, LastPrintedOn = null, VerifiedOn = null, OffloadId = null,
                         ClosedOn = null, ClosedBy = null, PrintTracked = 1, PrintRequestedOn = null,
                         ReuseCount = r.ReuseCount + 1
            from BFLDATA.dbo.OffloadingPalletReservation r
            where r.PalletNo = ? and r.ContNo = ? and r.Seq = ? and r.Status = 'CANCELLED'
              and r.PrintTracked = 1 and r.PrintRequestedOn is null and r.PrintCount = 0 and r.LastPrintedOn is null
              and r.VerifiedOn is null and r.OffloadId is null
              and not exists (select 1 from BFLDATA.dbo.OffloadingBoxReservation b where b.PalletNo = r.PalletNo)
              and not exists (select 1 from BFLDATA.dbo.OffloadingLabelPrintLog l where l.PalletNo = r.PalletNo)
            """.trimIndent()
        ).use { st ->
            val group = groupName(conn, container)
            st.setString(1, palletNo)
            st.setString(2, po)
            if (group.isEmpty()) st.setNull(3, java.sql.Types.VARCHAR) else st.setString(3, group)
            st.setString(4, remarks)
            st.setString(5, sessionKey)
            st.setInt(6, user.userId)
            st.setString(7, user.username)
            st.setInt(8, user.mainUserId)
            st.setString(9, DbSession.deviceId)
            st.setString(10, old.palletNo)
            st.setString(11, container)
            st.setInt(12, old.seq)
            st.executeUpdate()
        }
        if (reopened != 1) throw IllegalStateException("Pallet ${old.palletNo} changed meanwhile, please Generate Pallet again")
    }

    /**
     * Generate Pallet: reserves the container's next Pallet No for this PDA session (OffloadingPalletReservation only;
     * UsaPallets, KNBBoxes and the scan record are written at Save). Under the container lock the numbers are read
     * from every source, so two PDAs never get the same number.
     *
     * A retried request ([sessionKey] already reserved, e.g. the reply was lost) returns the same pallet. An OPEN
     * pallet of the same user, device, container and PO (the app was closed before Save) is taken up again
     * ([PalletReservation.resumed]) instead of using up another number; its printed sticker stays valid.
     *
     * Otherwise (app 1.13+, SQL step 9) the lowest sequence of a cancelled reservation of the container that was never
     * printed is given out again under this PO ([PalletReuse.reusable]); if there is none, the next sequence after
     * every saved pallet and every reservation ([PalletReuse.nextSequence]). Printed, possibly printed, saved and
     * reserved sequences are never given out again.
     */
    suspend fun reservePallet(containerNo: String, poNo: String, remarks: String, sessionKey: String): PalletReservation =
        withContext(Dispatchers.IO) {
            val user = DbSession.user ?: throw IllegalStateException("Not logged in")
            val container = PalletNumbers.normalize(containerNo)
            val po = PalletNumbers.normalize(poNo)
            val text = remarks.trim()
            PalletNumbers.containerProblem(container)?.let { throw IllegalStateException(it) }
            PalletNumbers.poProblem(po)?.let { throw IllegalStateException(it) }
            if (text.isEmpty()) throw IllegalStateException("Please enter Remarks")
            if (text.length > PalletNumbers.MAX_REMARKS_LENGTH) {
                throw IllegalStateException("Remarks may have at most ${PalletNumbers.MAX_REMARKS_LENGTH} characters")
            }
            if (user.mainUserId <= 0) {
                throw IllegalStateException("User ${user.username} is not linked to a WMS user (pdausers.mainuserid), Please Contact IT")
            }
            inContainerTransaction(container) { conn ->
                requireAccess(conn, user, MENU_ID, "You have no access to Offloading - Supplier Boxes")
                val maxReprints = maxReprints(conn)
                (loadReservation(conn, "r.SessionKey = ? and r.Status = 'OPEN'", sessionKey)
                    ?: loadReservation(
                        conn,
                        "r.Status = 'OPEN' and r.UserId = ? and r.DeviceId = ? and r.ContNo = ? and r.PONo = ?",
                        user.userId, DbSession.deviceId, container, po
                    )?.copy(resumed = true)
                    ?: run {
                        // Saved pallets and every reservation of the container, read under the container lock.
                        val reuse = reuseSupported(conn)
                        val saved = savedPalletNos(conn, container)
                        val reservations = containerReservations(conn, container, reuse)
                        val old = if (reuse) PalletReuse.reusable(saved, reservations) else null
                        if (old != null) {
                            // A cancelled number that was never printed: given out again, formatted with this PO.
                            val palletNo = PalletNumbers.format(container, po, old.seq)
                            PalletNumbers.palletProblem(palletNo)?.let { throw IllegalStateException(it) }
                            requireNotTaken(conn, palletNo)
                            reuseReservation(conn, old, palletNo, container, po, text, sessionKey, user)
                            return@run loadReservation(conn, "r.PalletNo = ?", palletNo)
                                ?: throw IllegalStateException("Reserved pallet $palletNo not found")
                        }
                        val palletNo = PalletNumbers.format(container, po, PalletReuse.nextSequence(saved, reservations))
                        PalletNumbers.palletProblem(palletNo)?.let { throw IllegalStateException(it) }
                        // PrintTracked = 1 (app 1.13+, step 9): every print request of it is recorded, so if it is
                        // cancelled without one, its number can be proven unprinted and given out again.
                        conn.prepareStatement(
                            """
                            insert into BFLDATA.dbo.OffloadingPalletReservation
                                (PalletNo, ContNo, PONo, Seq, GroupName, Remarks, Status, SessionKey,
                                 UserId, UserName, MainUserId, DeviceId${if (reuse) ", PrintTracked" else ""})
                            values (?, ?, ?, ?, ?, ?, 'OPEN', ?, ?, ?, ?, ?${if (reuse) ", 1" else ""})
                            """.trimIndent()
                        ).use { st ->
                            val group = groupName(conn, container)
                            st.setString(1, palletNo)
                            st.setString(2, container)
                            st.setString(3, po)
                            st.setInt(4, PalletNumbers.sequenceOf(palletNo) ?: 0)
                            if (group.isEmpty()) st.setNull(5, java.sql.Types.VARCHAR) else st.setString(5, group)
                            st.setString(6, text)
                            st.setString(7, sessionKey)
                            st.setInt(8, user.userId)
                            st.setString(9, user.username)
                            st.setInt(10, user.mainUserId)
                            st.setString(11, DbSession.deviceId)
                            st.executeUpdate()
                        }
                        loadReservation(conn, "r.PalletNo = ?", palletNo)
                            ?: throw IllegalStateException("Reserved pallet $palletNo not found")
                    }).copy(maxReprints = maxReprints)
            }
        }

    /**
     * Reprints allowed for a reserved pallet's sticker: BFLDATA.dbo.OffloadingSetting [MAX_REPRINTS_SETTING]
     * (0 to 20), or [DEFAULT_MAX_REPRINTS] when the setting (or its table) is missing or not a number.
     */
    private fun maxReprints(conn: Connection): Int {
        // Checked first so a missing table never raises an error inside the caller's transaction.
        val hasTable = conn.createStatement().use { st ->
            st.executeQuery("select object_id('BFLDATA.dbo.OffloadingSetting', 'U')").use { rs -> rs.next() && rs.getObject(1) != null }
        }
        if (!hasTable) return DEFAULT_MAX_REPRINTS
        val value = conn.prepareStatement(
            "select SettingValue from BFLDATA.dbo.OffloadingSetting where SettingName = ?"
        ).use { st ->
            st.setString(1, MAX_REPRINTS_SETTING)
            st.executeQuery().use { rs -> if (rs.next()) rs.getString(1) else null }
        }
        return value?.trim()?.toIntOrNull()?.takeIf { it in 0..20 } ?: DEFAULT_MAX_REPRINTS
    }

    /** The OPEN reservation [palletNo] of this session, or why it cannot be used. */
    private fun openReservation(conn: Connection, palletNo: String, sessionKey: String): PalletReservation {
        val r = loadReservation(conn, "r.PalletNo = ?", PalletNumbers.normalize(palletNo))
            ?: throw IllegalStateException("Pallet ${palletNo.trim()} is not reserved. Please Clear and Generate Pallet again")
        if (r.status != OPEN) {
            throw IllegalStateException("Pallet ${r.palletNo} is ${r.status.lowercase()}. Please Clear and Generate Pallet again")
        }
        if (r.sessionKey != sessionKey) {
            throw IllegalStateException("Pallet ${r.palletNo} is in use on another session. Please Clear and Generate Pallet again")
        }
        return r
    }

    /**
     * The reserved Pallet No is already in USA.dbo.UsaPallets: another program (desktop WMS) took it. Saving under it
     * would mix two pallets, so the user must stop (the printed sticker is not valid).
     */
    private fun requireNotTaken(conn: Connection, palletNo: String) {
        val taken = conn.prepareStatement("select count(*) from USA.dbo.UsaPallets where PalletNo = ?").use { st ->
            st.setString(1, palletNo)
            st.executeQuery().use { rs -> rs.next() && rs.getInt(1) > 0 }
        }
        if (taken) throw IllegalStateException(takenMessage(palletNo))
    }

    private fun takenMessage(palletNo: String) =
        "Pallet $palletNo was created meanwhile by another program (USA Pallets). Do not use its sticker: " +
            "remove it, Clear and Generate Pallet again. Please inform your supervisor"

    /** The reserved pallet's sticker has used all its reprints ([REPRINT_LIMIT_MESSAGE]). */
    class ReprintLimitException : IllegalStateException(REPRINT_LIMIT_MESSAGE)

    /**
     * Print / Reprint Pallet Sticker before Save: the reservation's label data, after the server checks (menu access,
     * the reservation is open for this session, the number is not taken, and the reprint limit). Any Supplier Boxes
     * user may reprint up to [PalletReservation.maxReprints] times; the count is the reservation's PrintCount, which
     * only sent prints raise, so it survives app restarts.
     *
     * Before the label data is returned (so before anything can reach a printer) the request is recorded
     * (PrintRequestedOn, SQL step 9): from then on the pallet's number is never given out again, even if this print
     * fails or its outcome is unknown. If that cannot be recorded, nothing is printed.
     */
    suspend fun reservedPalletPrint(palletNo: String, sessionKey: String): PalletReservation = withContext(Dispatchers.IO) {
        val user = DbSession.user ?: throw IllegalStateException("Not logged in")
        try {
            DbSession.connect().use { conn ->
                requireAccess(conn, user, MENU_ID, "You have no access to Offloading - Supplier Boxes")
                val r = openReservation(conn, palletNo, sessionKey).copy(maxReprints = maxReprints(conn))
                requireNotTaken(conn, r.palletNo)
                if (r.reprintLimitReached) throw ReprintLimitException()
                if (reuseSupported(conn)) {
                    conn.prepareStatement(
                        "update BFLDATA.dbo.OffloadingPalletReservation set PrintRequestedOn = isnull(PrintRequestedOn, getdate()) " +
                            "where PalletNo = ? and Status = 'OPEN' and SessionKey = ?"
                    ).use { st ->
                        st.setString(1, r.palletNo)
                        st.setString(2, sessionKey)
                        if (st.executeUpdate() != 1) {
                            throw IllegalStateException("Pallet ${r.palletNo} changed meanwhile. Please Clear and Generate Pallet again")
                        }
                    }
                }
                r
            }
        } catch (e: SQLException) {
            throw setupError(e)
        }
    }

    /**
     * Audit of one Print / Reprint Pallet Sticker request (before Save): a row in OffloadingLabelPrintLog with the
     * request id, attempt number (1 = first print) and the printer state; when [sent], the reservation's PrintCount
     * goes up by one (it counts toward the reprint limit). A request id already logged is ignored, so a retry after
     * a lost reply never counts twice. [printerStatus]: READY, UNKNOWN, OFFLINE, PAPER_OUT, HEAD_OPEN, ... .
     */
    suspend fun logPalletStickerPrint(
        palletNo: String,
        requestId: String,
        attemptNo: Int,
        reprint: Boolean,
        sent: Boolean,
        printerStatus: String,
        error: String?,
        printer: String
    ) = withContext(Dispatchers.IO) {
        val user = DbSession.user ?: return@withContext
        DbSession.connect().use { conn ->
            conn.autoCommit = false
            try {
                val logged = conn.prepareStatement(
                    """
                    insert into BFLDATA.dbo.OffloadingLabelPrintLog
                        (LabelType, PalletNo, BoxNo, UserId, UserName, Printer, IsReprint, Status, Error, DeviceId,
                         RequestId, AttemptNo, PrinterStatus)
                    select 'PALLET', ?, null, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?
                    where not exists (select 1 from BFLDATA.dbo.OffloadingLabelPrintLog with (updlock, holdlock)
                                      where RequestId = ?)
                    """.trimIndent()
                ).use { st ->
                    st.setString(1, palletNo)
                    st.setInt(2, user.userId)
                    st.setString(3, user.username)
                    st.setString(4, printer.take(100))
                    st.setBoolean(5, reprint)
                    st.setString(6, if (sent) "SENT" else "FAILED")
                    if (error == null) st.setNull(7, java.sql.Types.VARCHAR) else st.setString(7, error.take(500))
                    st.setString(8, DbSession.deviceId)
                    st.setString(9, requestId)
                    st.setInt(10, attemptNo)
                    st.setString(11, printerStatus.take(20))
                    st.setString(12, requestId)
                    st.executeUpdate() > 0
                }
                if (logged && sent) {
                    conn.prepareStatement(
                        "update BFLDATA.dbo.OffloadingPalletReservation set PrintCount = PrintCount + 1, LastPrintedOn = getdate() " +
                            "where PalletNo = ?"
                    ).use { st ->
                        st.setString(1, palletNo)
                        st.executeUpdate()
                    }
                }
                conn.commit()
            } catch (e: Exception) {
                runCatching { conn.rollback() }
                throw if (e is SQLException) setupError(e) else e
            }
        }
    }

    /**
     * The printed pallet sticker was scanned back and matches (checked on the PDA): the server checks the reservation
     * is still open for this session, its sticker was sent, and no other program took the number; VerifiedOn is set.
     */
    suspend fun verifyPallet(palletNo: String, sessionKey: String): PalletReservation = withContext(Dispatchers.IO) {
        val user = DbSession.user ?: throw IllegalStateException("Not logged in")
        try {
            DbSession.connect().use { conn ->
                requireAccess(conn, user, MENU_ID, "You have no access to Offloading - Supplier Boxes")
                val r = openReservation(conn, palletNo, sessionKey)
                if (r.printCount <= 0) throw IllegalStateException("Please print the pallet sticker first")
                requireNotTaken(conn, r.palletNo)
                conn.prepareStatement(
                    "update BFLDATA.dbo.OffloadingPalletReservation set VerifiedOn = getdate() " +
                        "where PalletNo = ? and Status = 'OPEN' and VerifiedOn is null"
                ).use { st ->
                    st.setString(1, r.palletNo)
                    st.executeUpdate()
                }
                r.copy(verified = true)
            }
        } catch (e: SQLException) {
            throw setupError(e)
        }
    }

    /**
     * Generate Box Stickers: [count] new Box Nos `<PalletNo>/<seq>` for the verified reserved pallet, written only to
     * OffloadingBoxReservation. The sequence continues after every box number of this pallet in KNBBoxes, the scan
     * record and the reservations (any status), under the container lock. A retried request ([batchKey] already
     * used) creates nothing new. Returns all generated boxes of the pallet.
     */
    suspend fun generateBoxes(
        containerNo: String, palletNo: String, sessionKey: String, count: Int, batchKey: String
    ): List<GeneratedBox> =
        withContext(Dispatchers.IO) {
            val user = DbSession.user ?: throw IllegalStateException("Not logged in")
            if (count !in 1..MAX_BOX_STICKERS_PER_BATCH) {
                throw IllegalStateException("Number of boxes must be 1 to $MAX_BOX_STICKERS_PER_BATCH")
            }
            val pallet = PalletNumbers.normalize(palletNo)
            val container = PalletNumbers.normalize(containerNo)
            inContainerTransaction(container) { conn ->
                requireAccess(conn, user, MENU_ID, "You have no access to Offloading - Supplier Boxes")
                val r = openReservation(conn, pallet, sessionKey)
                if (r.containerNo != container) throw IllegalStateException("Pallet $pallet is not a pallet of $container")
                if (!r.verified) throw IllegalStateException("Please scan the pallet sticker first")
                val retried = r.boxes.isNotEmpty() && conn.prepareStatement(
                    "select count(*) from BFLDATA.dbo.OffloadingBoxReservation where PalletNo = ? and BatchKey = ?"
                ).use { st ->
                    st.setString(1, pallet)
                    st.setString(2, batchKey)
                    st.executeQuery().use { rs -> rs.next() && rs.getInt(1) > 0 }
                }
                if (!retried) {
                    requireNotTaken(conn, pallet)
                    val used = conn.prepareStatement(
                        "select Boxno from USA.dbo.KNBBoxes where palletno = ? or Boxno like ? " +
                            "union all select BoxNo from BFLDATA.dbo.OffloadingBoxDetail where PalletNo = ? or BoxNo like ? " +
                            "union all select BoxNo from BFLDATA.dbo.OffloadingBoxReservation where PalletNo = ?"
                    ).use { st ->
                        st.setString(1, pallet)
                        st.setString(2, "$pallet/%")
                        st.setString(3, pallet)
                        st.setString(4, "$pallet/%")
                        st.setString(5, pallet)
                        st.executeQuery().use { rs -> buildList { while (rs.next()) rs.getString(1)?.let(::add) } }
                    }
                    val first = PalletNumbers.nextBoxSequence(pallet, used)
                    conn.prepareStatement(
                        "insert into BFLDATA.dbo.OffloadingBoxReservation " +
                            "(BoxNo, PalletNo, ContNo, Seq, BatchKey, Status, UserId, UserName, DeviceId) " +
                            "values (?, ?, ?, ?, ?, 'OPEN', ?, ?, ?)"
                    ).use { st ->
                        for (seq in first until first + count) {
                            val boxNo = PalletNumbers.formatBox(pallet, seq)
                            if (boxNo.length > PalletNumbers.MAX_BOX_LENGTH) {
                                throw IllegalStateException("Box No $boxNo is longer than ${PalletNumbers.MAX_BOX_LENGTH} characters")
                            }
                            BoxLabel.boxProblem(boxNo)?.let { throw IllegalStateException(it) }
                            st.setString(1, boxNo)
                            st.setString(2, pallet)
                            st.setString(3, r.containerNo)
                            st.setInt(4, seq)
                            st.setString(5, batchKey)
                            st.setInt(6, user.userId)
                            st.setString(7, user.username)
                            st.setString(8, DbSession.deviceId)
                            st.addBatch()
                        }
                        st.executeBatch()
                    }
                }
                generatedBoxes(conn, pallet)
            }
        }

    /**
     * Labels of generated boxes of the reserved pallet (before Save), from the reservation: the same Box Nos on every
     * reprint. Every box must be an OPEN generated box of this pallet, or nothing is printed. Reads only.
     * Any Supplier Boxes user can print and reprint box labels.
     */
    suspend fun generatedBoxPrints(palletNo: String, sessionKey: String, boxNos: List<String>): Pair<PalletReservation, List<GeneratedBox>> =
        withContext(Dispatchers.IO) {
            val user = DbSession.user ?: throw IllegalStateException("Not logged in")
            try {
                DbSession.connect().use { conn ->
                    requireAccess(conn, user, MENU_ID, "You have no access to Offloading - Supplier Boxes")
                    val r = openReservation(conn, palletNo, sessionKey)
                    val open = r.boxes.filter { it.status == OPEN }.associateBy { it.boxNo }
                    val wanted = boxNos.map { PalletNumbers.normalize(it) }.distinct()
                    if (wanted.isEmpty()) throw IllegalStateException("Please select at least one generated label")
                    val missing = wanted.filter { it !in open }
                    if (missing.isNotEmpty()) {
                        throw IllegalStateException("Not a generated label of pallet ${r.palletNo}: " + missing.take(5).joinToString())
                    }
                    r to wanted.map { open.getValue(it) }
                }
            } catch (e: SQLException) {
                throw setupError(e)
            }
        }

    /**
     * Print audit before Save: one OffloadingLabelPrintLog row per attempt ([boxNo] null = pallet sticker); a sent
     * label also counts on its reservation (later prints of it are reprints).
     */
    suspend fun logReservedPrints(palletNo: String, attempts: List<Triple<String?, Boolean, String?>>, printer: String) =
        withContext(Dispatchers.IO) {
            val user = DbSession.user ?: return@withContext
            if (attempts.isEmpty()) return@withContext
            DbSession.connect().use { conn ->
                conn.autoCommit = false
                try {
                    conn.prepareStatement(
                        "insert into BFLDATA.dbo.OffloadingLabelPrintLog " +
                            "(LabelType, PalletNo, BoxNo, UserId, UserName, Printer, IsReprint, Status, Error, DeviceId) " +
                            "values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                    ).use { st ->
                        attempts.forEach { (boxNo, reprint, error) ->
                            st.setString(1, if (boxNo == null) "PALLET" else "BOX")
                            st.setString(2, palletNo)
                            if (boxNo == null) st.setNull(3, java.sql.Types.VARCHAR) else st.setString(3, boxNo)
                            st.setInt(4, user.userId)
                            st.setString(5, user.username)
                            st.setString(6, printer.take(100))
                            st.setBoolean(7, reprint)
                            st.setString(8, if (error == null) "SENT" else "FAILED")
                            if (error == null) st.setNull(9, java.sql.Types.VARCHAR) else st.setString(9, error.take(500))
                            st.setString(10, DbSession.deviceId)
                            st.addBatch()
                        }
                        st.executeBatch()
                    }
                    val sent = attempts.filter { it.third == null }
                    if (sent.any { it.first == null }) {
                        conn.prepareStatement(
                            "update BFLDATA.dbo.OffloadingPalletReservation set PrintCount = PrintCount + 1, LastPrintedOn = getdate() where PalletNo = ?"
                        ).use { st ->
                            st.setString(1, palletNo)
                            st.executeUpdate()
                        }
                    }
                    val boxes = sent.mapNotNull { it.first }
                    if (boxes.isNotEmpty()) {
                        conn.prepareStatement(
                            "update BFLDATA.dbo.OffloadingBoxReservation set PrintCount = PrintCount + 1, LastPrintedOn = getdate() " +
                                "where PalletNo = ? and BoxNo = ?"
                        ).use { st ->
                            boxes.forEach { box ->
                                st.setString(1, palletNo)
                                st.setString(2, box)
                                st.addBatch()
                            }
                            st.executeBatch()
                        }
                    }
                    conn.commit()
                } catch (e: Exception) {
                    runCatching { conn.rollback() }
                    throw e
                }
            }
        }

    /**
     * Clear of an unsaved pallet: the reservation and its open generated labels become CANCELLED. A number proven never
     * printed may be given out again by Generate Pallet ([PalletReuse]); any other keeps its number for good (a printed
     * sticker of it must be removed). The row and its history stay. Nothing operational is touched.
     */
    suspend fun cancelReservation(palletNo: String, sessionKey: String) = withContext(Dispatchers.IO) {
        val user = DbSession.user ?: throw IllegalStateException("Not logged in")
        DbSession.connect().use { conn ->
            conn.autoCommit = false
            try {
                conn.prepareStatement(
                    "update b set Status = 'CANCELLED', ClosedOn = getdate() " +
                        "from BFLDATA.dbo.OffloadingBoxReservation b " +
                        "join BFLDATA.dbo.OffloadingPalletReservation p on p.PalletNo = b.PalletNo " +
                        "where b.PalletNo = ? and b.Status = 'OPEN' and p.Status = 'OPEN' and p.SessionKey = ?; " +
                        "update BFLDATA.dbo.OffloadingPalletReservation set Status = 'CANCELLED', ClosedOn = getdate(), ClosedBy = ? " +
                        "where PalletNo = ? and Status = 'OPEN' and SessionKey = ?"
                ).use { st ->
                    st.setString(1, palletNo)
                    st.setString(2, sessionKey)
                    st.setString(3, user.username)
                    st.setString(4, palletNo)
                    st.setString(5, sessionKey)
                    st.execute()
                }
                conn.commit()
            } catch (e: Exception) {
                runCatching { conn.rollback() }
                throw e
            }
        }
    }

    /** A reservation by a condition on alias r ([where] has one '?' per value of [values]), with its generated boxes. */
    private fun loadReservation(conn: Connection, where: String, vararg values: Any): PalletReservation? {
        val r = conn.prepareStatement(
            """
            select top 1 r.PalletNo, r.ContNo, r.PONo, r.GroupName, r.Remarks, r.Status, r.SessionKey, r.ReservedOn,
                   r.PrintCount, r.VerifiedOn,
                   LabelUser = coalesce((select top 1 u.username from FABSMAIN.dbo.[user] u where u.userid = r.MainUserId), r.UserName)
            from BFLDATA.dbo.OffloadingPalletReservation r
            where $where
            order by r.ReservedOn desc
            """.trimIndent()
        ).use { st ->
            values.forEachIndexed { i, v ->
                when (v) {
                    is Int -> st.setInt(i + 1, v)
                    else -> st.setString(i + 1, v.toString())
                }
            }
            st.executeQuery().use { rs ->
                if (!rs.next()) null else PalletReservation(
                    palletNo = rs.getString("PalletNo").orEmpty().trim(),
                    containerNo = rs.getString("ContNo").orEmpty().trim(),
                    poNo = rs.getString("PONo").orEmpty().trim(),
                    groupName = rs.getString("GroupName").orEmpty().trim(),
                    remarks = rs.getString("Remarks").orEmpty().trim(),
                    labelUser = rs.getString("LabelUser").orEmpty().trim(),
                    reservedOn = rs.getTimestamp("ReservedOn").toLocal(),
                    sessionKey = rs.getString("SessionKey").orEmpty().trim(),
                    status = rs.getString("Status").orEmpty().trim(),
                    printCount = rs.getInt("PrintCount"),
                    verified = rs.getTimestamp("VerifiedOn") != null,
                    boxes = emptyList()
                )
            }
        } ?: return null
        return r.copy(boxes = generatedBoxes(conn, r.palletNo))
    }

    /** Generated boxes of a reserved pallet, in sequence order. */
    private fun generatedBoxes(conn: Connection, palletNo: String): List<GeneratedBox> = conn.prepareStatement(
        "select BoxNo, Seq, PrintCount, Status from BFLDATA.dbo.OffloadingBoxReservation where PalletNo = ? order by Seq"
    ).use { st ->
        st.setString(1, palletNo)
        st.executeQuery().use { rs ->
            buildList {
                while (rs.next()) {
                    add(
                        GeneratedBox(
                            boxNo = rs.getString("BoxNo").orEmpty().trim(),
                            seq = rs.getInt("Seq"),
                            printCount = rs.getInt("PrintCount"),
                            status = rs.getString("Status").orEmpty().trim()
                        )
                    )
                }
            }
        }
    }

    private fun java.sql.Timestamp.toLocal(): LocalDateTime =
        Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDateTime()

    /**
     * Runs [block] in one transaction while holding the container's lock (the same lock as Save), so reserving pallet
     * numbers, generating box numbers and saving are one at a time per container. Rolled back on any error.
     */
    private suspend fun <T> inContainerTransaction(containerNo: String, block: (Connection) -> T): T = try {
        DbSession.connect().use { conn ->
            lockContainer(conn, containerNo)
            conn.autoCommit = false
            try {
                val result = block(conn)
                conn.commit()
                result
            } catch (e: Exception) {
                runCatching { conn.rollback() }
                throw e
            } finally {
                runCatching {
                    conn.autoCommit = true
                    unlockContainer(conn, containerNo)
                }
            }
        }
    } catch (e: SQLException) {
        throw setupError(e)
    }

    // ---------------------------------------------------------------- save

    /**
     * Saves the pallet: UsaPallets + KNBBoxes + OffloadingBoxHeader / Detail, all or nothing, under the reserved,
     * printed and verified Pallet No (never renumbered: its sticker is on the pallet). In the same transaction the
     * reservation and the scanned generated labels become SAVED and, when [PalletSaveRequest.cancelPendingLabels],
     * the unscanned generated labels CANCELLED.
     *
     * Under the container lock (sp_getapplock, the same lock as Generate) the reservation, the boxes and the pallet
     * number are checked again; USA.dbo.UsaPallets' primary key (PalletNo) stops a duplicate from any other program.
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

        val pallet = PalletNumbers.normalize(req.palletNo)
        if (pallet.isEmpty()) throw IllegalStateException("Please Generate Pallet first")
        saveOnce(req.copy(containerNo = container, poNo = po, remarks = remarks, palletNo = pallet), user)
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

                // The reservation: open, of this session, verified, and the same container / PO / remarks.
                val palletNo = req.palletNo
                val reservation = openReservation(conn, palletNo, req.saveKey)
                when {
                    reservation.containerNo != container || reservation.poNo != req.poNo ->
                        throw IllegalStateException("Pallet $palletNo is a pallet of ${reservation.containerNo} ${reservation.poNo}".trim())
                    reservation.remarks != req.remarks -> throw IllegalStateException("Remarks differ from pallet $palletNo sticker")
                    !reservation.verified -> throw IllegalStateException("Please scan the pallet sticker first")
                }
                PalletNumbers.palletProblem(palletNo)?.let { throw IllegalStateException(it) }

                // Generated labels: a box scanned as generated must be an open label of this pallet; a box number in
                // this pallet's generated form that is not one of them is refused.
                val openLabels = reservation.boxes.filter { it.status == OPEN }.map { it.boxNo }.toSet()
                req.boxes.forEach { box ->
                    val boxNo = PalletNumbers.normalize(box.boxNo)
                    val generatedForm = PalletNumbers.boxSequenceOf(palletNo, boxNo) != null
                    if (box.source == BoxSource.GENERATED && boxNo !in openLabels || box.source == BoxSource.EXISTING && generatedForm) {
                        throw IllegalStateException("Box ${box.boxNo} is not a generated label of pallet $palletNo. Delete it and Save again")
                    }
                }
                val scannedLabels = req.boxes.filter { it.source == BoxSource.GENERATED }.map { PalletNumbers.normalize(it.boxNo) }
                val pending = (openLabels - scannedLabels.toSet()).sorted()
                if (pending.isNotEmpty() && !req.cancelPendingLabels) throw PendingLabelsException(pending)

                // Boxes already saved, or generated for another pallet of the container.
                val saved = savedBoxes(conn, container, includeOffloading = true)
                val otherLabels = reservedBoxes(conn, container).filterValues { it.palletNo != palletNo }
                val conflicts = req.boxes.mapNotNull { box ->
                    val key = boxKey(box.boxNo, container)
                    saved[key]?.let { box.boxNo to it }
                        ?: otherLabels[key]?.let { box.boxNo to "${it.palletNo} (generated label)" }
                }.toMap()
                if (conflicts.isNotEmpty()) throw BoxConflictException(conflicts)

                val group = reservation.groupName
                val warehouse = scalar(conn, "select BFLDATA.dbo.getClientlocdetails('Warehouse')").orEmpty().trim()
                if (warehouse.isEmpty()) throw IllegalStateException("Warehouse / IP Changed, Contact IT")

                insertUsaPallet(conn, container, palletNo, user, group, req.remarks, warehouse)
                val offloadId = insertHeader(conn, req, palletNo, group, user)
                insertDetails(conn, offloadId, palletNo, req.boxes)
                insertKnbBoxes(conn, container, palletNo, user, req.remarks, warehouse, req.boxes)
                closeReservation(conn, reservation, offloadId, scannedLabels, user)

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

    /**
     * In the Save transaction: the scanned generated labels and the reservation become SAVED (with the OffloadId),
     * any other open label of the pallet CANCELLED (the user confirmed), and the pallet sticker's print count moves to
     * the saved pallet, so printing it again after Save is a reprint.
     */
    private fun closeReservation(
        conn: Connection, r: PalletReservation, offloadId: Int, scannedLabels: List<String>, user: User
    ) {
        if (scannedLabels.isNotEmpty()) {
            conn.prepareStatement(
                "update BFLDATA.dbo.OffloadingBoxReservation set Status = 'SAVED', ClosedOn = getdate() " +
                    "where PalletNo = ? and BoxNo = ? and Status = 'OPEN'"
            ).use { st ->
                scannedLabels.forEach { box ->
                    st.setString(1, r.palletNo)
                    st.setString(2, box)
                    st.addBatch()
                }
                st.executeBatch()
            }
        }
        conn.prepareStatement(
            "update BFLDATA.dbo.OffloadingBoxReservation set Status = 'CANCELLED', ClosedOn = getdate() " +
                "where PalletNo = ? and Status = 'OPEN'"
        ).use { st ->
            st.setString(1, r.palletNo)
            st.executeUpdate()
        }
        val closed = conn.prepareStatement(
            "update BFLDATA.dbo.OffloadingPalletReservation set Status = 'SAVED', OffloadId = ?, ClosedOn = getdate(), ClosedBy = ? " +
                "where PalletNo = ? and Status = 'OPEN' and SessionKey = ?"
        ).use { st ->
            st.setInt(1, offloadId)
            st.setString(2, user.username)
            st.setString(3, r.palletNo)
            st.setString(4, r.sessionKey)
            st.executeUpdate()
        }
        if (closed != 1) throw IllegalStateException("Pallet ${r.palletNo} reservation changed meanwhile, please Save again")
        conn.prepareStatement(
            "update h set PrintCount = r.PrintCount, LastPrintedOn = r.LastPrintedOn " +
                "from BFLDATA.dbo.OffloadingBoxHeader h join BFLDATA.dbo.OffloadingPalletReservation r on r.OffloadId = h.OffloadId " +
                "where h.OffloadId = ?"
        ).use { st ->
            st.setInt(1, offloadId)
            st.executeUpdate()
        }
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
            // Another program (desktop WMS) took the reserved number: never renumber, the sticker is printed.
            if (e.isDuplicateKey()) throw IllegalStateException(takenMessage(palletNo))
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
                "(OffloadId, SeqNo, BoxNo, ScanTime, BoxType, IsExcess, ExcessReason, ExcessBy, PalletNo, BoxSource) " +
                "values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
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
                st.setString(10, box.source.code)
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
        select h.OffloadId, h.ContNo, h.PONo, h.PalletNo, h.BoxCount, h.NormalCount, h.ExcessCount, h.PrintCount,
               CreatedOn = coalesce(r.ReservedOn, h.CreatedOn),
               GroupName = coalesce(p.GroupName, h.GroupName, ''),
               Remarks = coalesce(p.Remarks, h.Remarks, ''),
               LabelUser = coalesce((select top 1 u.username from FABSMAIN.dbo.[user] u where u.userid = h.MainUserId), h.UserName)
        from BFLDATA.dbo.OffloadingBoxHeader h
        left join USA.dbo.UsaPallets p on p.PalletNo = h.PalletNo
        left join BFLDATA.dbo.OffloadingPalletReservation r on r.OffloadId = h.OffloadId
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
        is BoxConflictException, is PendingLabelsException -> e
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
