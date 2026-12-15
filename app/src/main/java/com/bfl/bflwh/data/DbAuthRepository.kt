package com.bfl.bflwh.data

import com.bfl.bflwh.BuildConfig
import com.bfl.bflwh.data.db.DbConnection
import com.bfl.bflwh.data.db.DbSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection

/** Login failure whose message is shown to the user as-is. */
class LoginException(message: String) : Exception(message)

/**
 * Login on the selected warehouse's SQL Server (port of the old warehouse LoginActivity):
 * 1. App version check on the cloud (see [VersionCheck]), before anything else.
 * 2. Connect to the warehouse server (BFLDATA).
 * 3. Warehouse rules (old getControlMain): site, country, settings, transfer prefixes, robot APIs.
 * 4. pdausers check (+ employee code and payroll name).
 * 5. WHPdaUserVersion login log.
 * 6. LoginUserPda: one active device per user per day.
 * 7. The user's menus (old getControl) and the next open DelDate from usa.dbo.usacountchk.
 */
class DbAuthRepository : AuthRepository {

    override suspend fun login(
        warehouse: Warehouse,
        username: String,
        password: String,
        device: DeviceIdentity
    ): Result<User> = withContext(Dispatchers.IO) {
        try {
            if (device.androidId.isBlank()) throw LoginException("Device id (ANDROID_ID) is empty")

            checkAppVersion()

            val conn = try {
                DbConnection.connectWarehouse(warehouse)
            } catch (e: Exception) {
                throw LoginException("Cannot connect to the ${warehouse.label} server (${warehouse.serverIp}):\n${e.message}")
            }
            conn.use {
                val controlMain = readControlMain(conn, warehouse)
                val user = readUser(conn, username, password)

                logUserVersion(conn, user, controlMain.warehouseCode, device)
                claimDevice(conn, user, device)
                val control = controlMain.copy(activeMenus = readMenus(conn, user.userId))
                val delDate = readDelDate(conn)

                DbSession.warehouse = warehouse
                DbSession.user = user
                DbSession.control = control
                DbSession.device = device
                DbSession.delDate = delDate
                Result.success(user)
            }
        } catch (e: LoginException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(Exception("Unable to sign in: ${e.message}", e))
        }
    }

    private suspend fun checkAppVersion() {
        val row = try {
            DbConnection.readAppVersion(VersionCheck.APP_NAME)
        } catch (e: Exception) {
            throw LoginException("Cannot check the app version (cloud server):\n${e.message}")
        }
        when (val result = VersionCheck.evaluate(BuildConfig.VERSION_NAME, row?.first, row?.second)) {
            VersionCheck.Result.Allowed -> Unit
            is VersionCheck.Result.UpdateRequired -> throw LoginException(
                "This app version (${result.installed}) is old.\nPlease update to version ${result.required} or later."
            )
            is VersionCheck.Result.InvalidSetup -> throw LoginException(
                "App version setup for ${VersionCheck.APP_NAME} is invalid ('${result.value}').\nPlease contact IT."
            )
        }
    }

    /** Old Controls.getControlMain(): warehouse rules for the server's site. */
    private fun readControlMain(conn: Connection, warehouse: Warehouse): WarehouseControl {
        fun scalar(sql: String): String? = conn.createStatement().use { st ->
            st.executeQuery(sql).use { rs -> if (rs.next()) rs.getString(1).orEmpty().trim() else null }
        }

        val warehouseCode = scalar("select BFLDATA.dbo.getClientlocdetails('Warehouse')")
            ?: throw LoginException("Invalid Warehouse, Contact IT")
        if (warehouseCode.isEmpty()) throw LoginException("Warehouse / IP Changed, Contact IT")
        val countryCode = scalar("select BFLDATA.dbo.getClientlocdetails('Country')")
            ?: throw LoginException("Invalid Country, Contact IT")
        if (countryCode.isEmpty()) throw LoginException("Warehouse / Country Code / IP Changed, Contact IT")

        var c = WarehouseControl(warehouseCode = warehouseCode, countryCode = countryCode)

        // Export warehouse of the country (all but UAE).
        if (countryCode != "UAE") {
            c = conn.prepareStatement(
                "select ShopName, ExportCountryCode, Dataname, CostCodeTo, LocCodeTo from bfldata.dbo.DataSettings " +
                    "where countrycode = ? and ExportWH = 'Y'"
            ).use { st ->
                st.setString(1, countryCode)
                st.executeQuery().use { rs ->
                    if (!rs.next()) throw LoginException("Invalid ExportCountryCode, Contact IT")
                    fun col(name: String) = rs.getString(name).orEmpty().trim()
                    c.copy(
                        exportCountryStoreName = col("ShopName"),
                        exportCountryCode = col("ExportCountryCode"),
                        exportCountryCostCode = col("CostCodeTo"),
                        exportCountryLocCode = col("LocCodeTo"),
                        countryDbName = col("Dataname")
                    )
                }
            }
        }

        conn.createStatement().use { st ->
            st.executeQuery("select descr, status from fabsmain.dbo.settings").use { rs ->
                while (rs.next()) {
                    val status = rs.getString("status").orEmpty().trim()
                    c = when (rs.getString("descr")?.trim()?.uppercase()) {
                        "SKIPBATCHIN" -> if (status == "Y") c.copy(skipBatchIn = true) else c
                        "MAXTOTINBIN" -> c.copy(maxTotInBin = status.toIntOrNull() ?: c.maxTotInBin)
                        "BOXPREFIX" -> c.copy(boxPrefix = status)
                        "GINCUSTOMCLEAR" -> c.copy(validateGinCustomsClearance = status)
                        "LPMORAPOPALLETBUILD" -> c.copy(lpmOrapoChecking = status)
                        else -> c
                    }
                }
            }
        }

        conn.prepareStatement(
            "select distinct TransferPrefixPda, TransferPrefixRobo from BFLDATA.dbo.LocationMapping where Warehouse = ?"
        ).use { st ->
            st.setString(1, warehouseCode)
            st.executeQuery().use { rs ->
                if (rs.next()) c = c.copy(
                    transferPrefixPda = rs.getString("TransferPrefixPda").orEmpty().trim(),
                    transferPrefixRobo = rs.getString("TransferPrefixRobo").orEmpty().trim()
                )
            }
        }
        if (c.transferPrefixPda.isEmpty() || c.transferPrefixRobo.isEmpty()) {
            throw LoginException("Transfer Prefix not set, Please Contact IT")
        }

        return c.copy(robo = RoboConfig.forSite(countryCode, warehouseCode, warehouse.serverIp))
    }

    /** Old Controls.getControl(): menu ids the user may open. */
    private fun readMenus(conn: Connection, userId: Int): Set<String> = conn.prepareStatement(
        "select menuid from bfldata.dbo.PdaMenuAccess where Access = 'Y' and UserId = ? " +
            "and MenuId in (select MenuId from bfldata.dbo.PdaMenuMaster where Access = 'Y')"
    ).use { st ->
        st.setInt(1, userId)
        st.executeQuery().use { rs ->
            buildSet { while (rs.next()) rs.getString("menuid")?.trim()?.let(::add) }
        }
    }

    /** pdausers + employee code (fabsmain user) + name (payroll). */
    private fun readUser(conn: Connection, username: String, password: String): User {
        val sql = """
            select userid, username, SealPrint, FcCode, PrntName,
                   allB = isnull(UserAllowMixCategoryBuild, 'N'),
                   empCode = (select RecStartingNo from fabsmain.dbo.[user] where userid = a.mainuserid),
                   mainUserId = isnull(a.mainuserid, 0),
                   mainUserName = (select top 1 username from fabsmain.dbo.[user] where userid = a.mainuserid)
            from pdausers a
            where username = ? and pass = ?
        """.trimIndent()
        val user = conn.prepareStatement(sql).use { st ->
            st.setString(1, username)
            st.setString(2, password)
            st.executeQuery().use { rs ->
                if (!rs.next()) throw LoginException("Invalid username or password")
                val name = rs.getString("username").orEmpty().trim()
                User(
                    userId = rs.getInt("userid"),
                    username = name,
                    displayName = name,
                    empCode = rs.getString("empCode").orEmpty().trim(),
                    fcCode = rs.getString("FcCode").orEmpty().trim(),
                    sealPrinterName = rs.getString("SealPrint").orEmpty().trim(),
                    userPrinterName = rs.getString("PrntName").orEmpty().trim(),
                    allowMixCategoryBuild = rs.getString("allB")?.trim() == "Y",
                    mainUserId = rs.getInt("mainUserId"),
                    mainUserName = rs.getString("mainUserName").orEmpty().trim()
                )
            }
        }
        val empName = conn.prepareStatement("select empname from payroll.dbo.employee where empcode = ?").use { st ->
            st.setString(1, user.empCode)
            st.executeQuery().use { rs -> if (rs.next()) rs.getString(1).orEmpty().trim() else "" }
        }
        return user.copy(displayName = empName.ifBlank { user.username })
    }

    /** Login log: WHPdaUserVersion with the server's date and time and the site code (getClientlocdetails). */
    private fun logUserVersion(conn: Connection, user: User, warehouseCode: String, device: DeviceIdentity) {
        val sql = """
            insert into bfldata.dbo.WHPdaUserVersion
                (userid, username, DeviceVersion, loginDate, Logintime, warehouse, devicename, macid, bluetoothid, serialnumber)
            values (?, ?, ?, convert(varchar(10), getdate(), 103), convert(varchar(8), getdate(), 108), ?, ?, ?, ?, ?)
        """.trimIndent()
        conn.prepareStatement(sql).use { st ->
            st.setInt(1, user.userId)
            st.setString(2, user.username)
            st.setString(3, BuildConfig.VERSION_NAME)
            st.setString(4, warehouseCode)
            st.setString(5, device.androidId)
            st.setString(6, device.macAddress.ifBlank { "N/A" })
            st.setString(7, device.bluetoothMac.ifBlank { "N/A" })
            st.setString(8, device.deviceName)
            st.executeUpdate()
        }
    }

    /**
     * LoginUserPda: a user may be active on one PDA per day. Logged in today on this PDA -> row renewed;
     * logged in today on another PDA -> refused; not logged in today -> new row.
     */
    private fun claimDevice(conn: Connection, user: User, device: DeviceIdentity) {
        val activeToday = conn.prepareStatement(
            "select Trndate from bfldata..LoginUserPda where Username = ? and Active = 'Y' " +
                "and CONVERT(DATE, trndate) = CONVERT(DATE, getdate())"
        ).use { st ->
            st.setString(1, user.username)
            st.executeQuery().use { rs -> if (rs.next()) (rs.getString("Trndate") ?: "") else null }
        }
        if (activeToday != null) {
            val onThisDevice = conn.prepareStatement(
                "select 1 from bfldata..LoginUserPda where Username = ? and PDADevicename = ? and Active = 'Y'"
            ).use { st ->
                st.setString(1, user.username)
                st.setString(2, device.androidId)
                st.executeQuery().use { it.next() }
            }
            if (!onThisDevice) throw LoginException("User Already logged In to another Device on - $activeToday")
            conn.prepareStatement("delete from bfldata.dbo.LoginUserPda where Username = ? and Active = 'Y'").use { st ->
                st.setString(1, user.username)
                st.executeUpdate()
            }
        }
        conn.prepareStatement(
            "insert into bfldata.dbo.LoginUserPda (userid, Username, PDADevicename, Trndate, Active) values (?, ?, ?, getdate(), 'Y')"
        ).use { st ->
            st.setInt(1, user.userId)
            st.setString(2, user.username)
            st.setString(3, device.androidId)
            st.executeUpdate()
        }
    }

    /** Old getDelDate(): first open count date (dd/MM/yyyy), "" when none or on error. */
    private fun readDelDate(conn: Connection): String = runCatching {
        conn.createStatement().use { st ->
            st.executeQuery(
                "select top 1 DelDate = convert(varchar, DelDate, 103) from usa.dbo.usacountchk " +
                    "where closed = 'N' and deldate >= convert(varchar, getdate(), 103) order by deldate"
            ).use { rs -> if (rs.next()) rs.getString("DelDate").orEmpty() else "" }
        }
    }.getOrDefault("")

    override fun logout() = DbSession.clear()

}
