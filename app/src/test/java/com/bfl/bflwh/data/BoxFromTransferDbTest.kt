package com.bfl.bflwh.data

import com.bfl.bflwh.data.BoxFromTransferRepository.AlreadyBoxedException
import com.bfl.bflwh.data.BoxFromTransferRepository.Shop
import com.bfl.bflwh.data.BoxFromTransferRepository.Transfer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.time.LocalDate
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The real SQL of [BoxFromTransferRepository] on a local SQL Server. Skipped unless BFLWH_TEST_DB is a jTDS URL (with
 * user and password). It empties its tables, so it refuses any server that is not LocalDB.
 */
class BoxFromTransferDbTest {

    private val url: String? = System.getenv("BFLWH_TEST_DB")
    private lateinit var conn: Connection
    private val user = User(userId = 7, username = "11242", displayName = "Test")
    private val ksa = Shop("BFLKSAR1", "BFLKSA")
    private val dubai = Shop("WMALL", "BFLDUBAI")
    private val yy = "%02d".format(LocalDate.now().year % 100)

    private fun open() = DriverManager.getConnection(url).also { it.createStatement().use { s -> s.execute("set dateformat dmy") } }
    private fun exec(sql: String, c: Connection = conn) = c.createStatement().use { it.execute(sql); Unit }
    private fun value(sql: String): String? = conn.createStatement().use { s -> s.executeQuery(sql).use { if (it.next()) it.getString(1) else null } }
    private fun count(table: String) = value("select count(*) from USA.dbo.$table")!!.toInt()

    private fun save(t: Transfer, c: Connection = conn, u: User = user, retry: Boolean = false) =
        BoxFromTransferRepository.saveBox(c, t, u, "BFLKSAR1", "S", retry)
    private fun find(no: String, shop: Shop = ksa) = BoxFromTransferRepository.findTransfer(conn, shop, no)

    private fun transfer(no: String, vararg lines: Pair<String, String>, db: String = "BFLKSA", lpm: String = "'20270101'") {
        exec("insert into $db.dbo.TransferHeader (TrfNo, TrfDate, StoreIssue, LpmDt) values ('$no', getdate(), 'R26/334456', $lpm)")
        lines.forEach { (item, qty) -> exec("insert into $db.dbo.TransferDetail (TrfNo, ItemCode, Quantity) values ('$no', '$item', $qty)") }
    }

    @Before
    fun setUp() {
        assumeTrue("BFLWH_TEST_DB not set", !url.isNullOrBlank())
        conn = open()
        check(value("select cast(serverproperty('IsLocalDB') as int)") == "1") { "Only a LocalDB server may be used for this test" }
        listOf("USA.dbo.UPCBoxHead", "USA.dbo.UPCBoxDet", "BFLKSA.dbo.TransferHeader", "BFLKSA.dbo.TransferDetail",
            "BFLDUBAI.dbo.TransferHeader", "BFLDUBAI.dbo.TransferDetail").forEach { exec("delete from $it") }
    }

    @After
    fun tearDown() {
        if (::conn.isInitialized) conn.close()
    }

    @Test
    fun `saves header and every line as the existing auto boxes`() {
        transfer("FH0000001", "111" to "1", "222" to "1", "222" to "2")
        val t = find("FH0000001")
        assertEquals(2, t.items)
        assertEquals(4L, t.quantity)
        val box = save(t)
        assertEquals("S$yy/000001", box)
        val head = value(
            "select concat(NewPallet,'|',PreparedBy,'|',Remarks,'|',Userid,'|',PalletType,'|',Closed,'|',GroupCode,'|',OldBoxNo,'|'," +
                "Prepared1,'|',Prepared2,'|',WHouse,'|',FWType,'|',FPreparedBy,'|',FPalletType,'|',ISize,'|',Gender,'|',ToteID,'|'," +
                "convert(varchar,LPMDt,112),'|',isnull(OraPoNo,'null'),'|',case when TrnDate=cast(getdate() as date) then 'today' end,'|',len(Time1)) " +
                "from USA.dbo.UPCBoxHead"
        )
        assertEquals("|11242|KSA transfer AutoBox-Create|7|R1|N|||0|0|BFLKSAR1||FH0000001|R1|||R26/334456|20270101|null|today|8", head)
        assertEquals(3, count("UPCBoxDet"))
        assertEquals("3", value("select count(*) from USA.dbo.UPCBoxDet where BoxNo='$box' and UPC=ItemCode and QtyIssued=0 and Status='' " +
            "and imgfile is null and StoreId is null and PoNo is null"))
        val label = BoxFromTransferRepository.boxLabel(conn, box, "FH0000001", ksa.name)
        assertEquals(box, label.boxNo)
        assertEquals("FH0000001", label.containerNo)
        BoxFromTransferRepository.boxLabel(conn, box, "FH0000001", ksa.name)
        assertEquals("printing creates nothing", 1, count("UPCBoxHead"))
    }

    @Test
    fun `no LPM date gives the first day of this month`() {
        transfer("FH0000002", "111" to "1", lpm = "null")
        save(find("FH0000002"))
        assertEquals(LocalDate.now().withDayOfMonth(1).toString(), value("select convert(varchar(10), LPMDt, 120) from USA.dbo.UPCBoxHead"))
    }

    @Test
    fun `refuses missing transfers, no lines and lines that cannot be copied exactly`() {
        assertThrows(IllegalStateException::class.java) { find("NOPE") }
        transfer("FH0000003")
        assertTrue(assertThrows(IllegalStateException::class.java) { find("FH0000003") }.message!!.contains("no items"))
        transfer("FH0000004", "111" to "1.5")
        assertTrue(assertThrows(IllegalStateException::class.java) { find("FH0000004") }.message!!.contains("invalid"))
        assertThrows(IllegalStateException::class.java) { save(Transfer(ksa, "FH0000003", 1, 1)) }
        assertEquals(0, count("UPCBoxHead"))
    }

    @Test
    fun `only shops of the approved list reach a database`() {
        transfer("FH0000005", "111" to "1")
        listOf(Shop("BFLKSAR1", "BFLDUBAI"), Shop("X", "BFLKSA"), Shop("BFLKSAR1", "BFLKSA].dbo.x; drop table y--"),
            Shop("ONLINESHOP", "ONLINE"), Shop("CLOSED", "BFLKSA")).forEach { shop ->
            assertTrue(assertThrows(IllegalStateException::class.java) { find("FH0000005", shop) }.message!!.contains("not set up"))
        }
        assertEquals(listOf("BFLKSAR1", "WMALL"), BoxFromTransferRepository.shops(conn).map { it.name })
        assertThrows(IllegalStateException::class.java) { find("FH0000005' or '1'='1") }
    }

    @Test
    fun `a transfer is boxed once, whatever the shop`() {
        transfer("FB0000001", "111" to "1")
        transfer("FB0000001", "999" to "5", db = "BFLDUBAI")
        val t = find("FB0000001")
        val other = find("FB0000001", dubai)
        val box = save(t)
        assertEquals(box, assertThrows(AlreadyBoxedException::class.java) { find("FB0000001") }.boxNo)
        assertThrows(AlreadyBoxedException::class.java) { save(t) }
        assertThrows(AlreadyBoxedException::class.java) { save(other) }
        assertEquals(1, count("UPCBoxHead"))
    }

    @Test
    fun `save again after a lost answer returns the same box, only to its user`() {
        transfer("FH0000006", "111" to "1")
        val t = find("FH0000006")
        val box = save(t)
        assertEquals(box, save(t, retry = true))
        assertThrows(AlreadyBoxedException::class.java) { save(t, u = user.copy(userId = 8, username = "9"), retry = true) }
        assertEquals(1, count("UPCBoxHead"))
    }

    @Test
    fun `failing lines roll the header back`() {
        transfer("FH0000007", "111" to "1", "222" to "40000") // over smallint Qty (KSA server)
        val t = find("FH0000007")
        assertThrows(SQLException::class.java) { save(t) }
        assertEquals(0, count("UPCBoxHead"))
        assertEquals(0, count("UPCBoxDet"))
        // The connection and lock are usable again, and the number was not used up.
        transfer("FH0000008", "111" to "1")
        assertEquals("S$yy/000001", save(find("FH0000008")))
    }

    @Test
    fun `transfer changed after the scan is refused`() {
        transfer("FH0000009", "111" to "1")
        val t = find("FH0000009")
        exec("insert into BFLKSA.dbo.TransferDetail (TrfNo, ItemCode, Quantity) values ('FH0000009', '333', 1)")
        assertTrue(assertThrows(IllegalStateException::class.java) { save(t) }.message!!.contains("changed"))
        assertEquals(0, count("UPCBoxHead"))
    }

    @Test
    fun `new year starts at 1, other number formats are ignored`() {
        val last = "%02d".format((LocalDate.now().year - 1) % 100)
        listOf("S$last/999999", "S$yy-900000", "S$yy/9ABCDE", "U$yy/500000").forEach { exec("insert into USA.dbo.UPCBoxHead (BoxNo) values ('$it')") }
        transfer("FH0000010", "111" to "1")
        assertEquals("S$yy/000001", save(find("FH0000010")))
    }

    @Test
    fun `menu access is checked on the server`() {
        BoxFromTransferRepository.requireAccess(conn, user)
        assertThrows(IllegalStateException::class.java) { BoxFromTransferRepository.requireAccess(conn, user.copy(userId = 8)) }
        assertThrows(IllegalStateException::class.java) { BoxFromTransferRepository.requireAccess(conn, user.copy(userId = 99)) }
    }

    private fun <T> together(n: Int, work: (Int, Connection) -> T): List<Result<T>> {
        val pool = Executors.newFixedThreadPool(n)
        val start = CountDownLatch(1)
        try {
            val jobs = (0 until n).map { i ->
                pool.submit(Callable { open().use { c -> start.await(); runCatching { work(i, c) } } })
            }
            start.countDown()
            return jobs.map { it.get() }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `eight PDAs saving at once get different consecutive numbers`() {
        val transfers = (0 until 40).map { i -> "FI%07d".format(i).also { transfer(it, "111" to "1", "222" to "2") } }.map { find(it) }
        val boxes = together(8) { i, c -> transfers.filterIndexed { n, _ -> n % 8 == i }.map { save(it, c) } }.flatMap { it.getOrThrow() }
        assertEquals((1..40).map { "S$yy/%06d".format(it) }, boxes.sorted())
        assertEquals(80, count("UPCBoxDet"))
    }

    @Test
    fun `eight PDAs saving the same transfer make one box`() {
        transfer("FI1000000", "111" to "1")
        val t = find("FI1000000")
        val results = together(8) { _, c -> save(t, c) }
        assertEquals(1, results.count { it.isSuccess })
        assertTrue(results.filter { it.isFailure }.all { it.exceptionOrNull() is AlreadyBoxedException })
        assertEquals(1, count("UPCBoxHead"))
    }

    @Test
    fun `another application numbering without our lock does not break a save`() {
        val transfers = (0 until 60).map { i -> "FV%07d".format(i).also { transfer(it, "111" to "1") } }.map { find(it) }
        val done = AtomicBoolean(false)
        val results = together(2) { i, c ->
            if (i == 0) try { transfers.map { save(it, c) }.size } finally { done.set(true) }
            else {
                var made = 0
                while (!done.get()) {
                    // Old style: max + 1 read first, inserted a moment later.
                    val next = c.createStatement().use { s ->
                        s.executeQuery("select max(BoxNo) from USA.dbo.UPCBoxHead where BoxNo like 'S$yy/%'").use { it.next(); it.getString(1) }
                    }
                    runCatching { exec("insert into USA.dbo.UPCBoxHead (BoxNo, FPreparedBy) values ('${BoxFromTransferRepository.nextBoxNo("S", LocalDate.now().year, next)}', '9599')", c) }
                        .onSuccess { made++ }
                }
                made
            }
        }
        assertEquals(60, results[0].getOrThrow())
        println("other application boxes: ${results[1].getOrThrow()}")
        assertTrue(results[1].getOrThrow() > 0)
        assertEquals("60", value("select count(*) from USA.dbo.UPCBoxHead where FPreparedBy like 'FV%'"))
        assertEquals(60, count("UPCBoxDet"))
    }
}
