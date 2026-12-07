package com.bfl.bflwh.data.db

import com.bfl.bflwh.BuildConfig
import com.bfl.bflwh.data.Warehouse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.sql.DriverManager
import java.util.Properties

/**
 * SQL Server access over jTDS (port of the old Java DBConnection class).
 * All calls run on Dispatchers.IO, so no StrictMode workaround is needed.
 */
object DbConnection {

    private const val DRIVER = "net.sourceforge.jtds.jdbc.Driver"
    private const val LOGIN_TIMEOUT_SECONDS = "10"

    /** Old connectDb(): the warehouse's server on BFLDATA with its PDA SQL login. */
    suspend fun connectWarehouse(warehouse: Warehouse): Connection =
        open(warehouse.serverIp, Warehouse.DB_NAME, warehouse.sqlUser, warehouse.sqlPassword)

    /**
     * Robot SQL Server of the logged-in site (TechnoRobo / JafzaRobo / KsaRobo, see [RoboConnection]).
     * Throws with a message for the user when the site has no robot or its connection is not set up.
     */
    suspend fun connectRobo(): Connection {
        val control = DbSession.control
        val robo = RoboConnection.forSite(control)
            ?: throw IllegalStateException("No robot connection for warehouse ${control.warehouseCode.ifBlank { "-" }}")
        if (!robo.isConfigured) throw IllegalStateException("${robo.label} connection is not set up, Please Contact IT")
        return try {
            open(robo.host, robo.dbName, robo.user, robo.password)
        } catch (e: Exception) {
            throw IllegalStateException("Cannot connect to ${robo.label} (${robo.host}):\n${e.message}", e)
        }
    }

    /** Cloud database from local.properties db.cloud.name (null = the cloud login's default database). */
    private val cloudDbName: String? get() = BuildConfig.DB_CLOUD_NAME.trim().ifEmpty { null }

    /** Old connectCloudDb(): AWS RDS SQL Server (cloud) with the BFL login. */
    suspend fun connectCloud(dbName: String? = cloudDbName): Connection =
        open(BuildConfig.DB_CLOUD_HOST, dbName, BuildConfig.DB_CLOUD_USER, BuildConfig.DB_CLOUD_PASSWORD)

    /** The app's row in the cloud BFLDATA.dbo.appversion: (active, version), or null when there is no row. */
    suspend fun readAppVersion(app: String): Pair<String?, String?>? = withContext(Dispatchers.IO) {
        connectCloud().use { c ->
            c.prepareStatement("select active, version from BFLDATA.dbo.appversion where app = ?").use { st ->
                st.setString(1, app)
                st.executeQuery().use { rs ->
                    if (rs.next()) rs.getString("active") to rs.getString("version") else null
                }
            }
        }
    }

    /**
     * Menu ids switched on for [shopName] + [userName] in the cloud database's AppMenuAccess.
     * Shop and UserName may be 'ALL'. For each menu the most specific row wins
     * (shop + user, then ALL shops + user, then shop + ALL users, then ALL + ALL), and the menu is shown
     * only when that row's Active = 'Y'. A menu with no row is hidden.
     */
    suspend fun allowedMenus(app: String, shopName: String, userName: String): Set<String> = withContext(Dispatchers.IO) {
        val sql = """
            select MenuId, Active = upper(ltrim(rtrim(isnull(Active, 'N')))),
                   Rank = case when Shop <> 'ALL' and UserName <> 'ALL' then 1
                               when Shop = 'ALL' and UserName <> 'ALL' then 2
                               when Shop <> 'ALL' and UserName = 'ALL' then 3
                               else 4 end
            from AppMenuAccess
            where App = ? and Shop in (?, 'ALL') and UserName in (?, 'ALL')
        """.trimIndent()
        connectCloud().use { c ->
            c.prepareStatement(sql).use { st ->
                st.setString(1, app)
                st.setString(2, shopName.trim())
                st.setString(3, userName.trim())
                st.executeQuery().use { rs ->
                    // menu id -> (rank, active) of its most specific row
                    val best = mutableMapOf<String, Pair<Int, Boolean>>()
                    while (rs.next()) {
                        val id = rs.getString("MenuId")?.trim()?.lowercase() ?: continue
                        val rank = rs.getInt("Rank")
                        val active = rs.getString("Active") == "Y"
                        val current = best[id]
                        if (current == null || rank < current.first) best[id] = rank to active
                    }
                    best.filterValues { it.second }.keys
                }
            }
        }
    }


    private suspend fun open(serverIp: String, dbName: String?, user: String, password: String): Connection =
        withContext(Dispatchers.IO) {
            Class.forName(DRIVER)
            // serverIp may be "host" or "host:port" (jTDS defaults to 1433).
            val url = "jdbc:jtds:sqlserver://$serverIp" + (dbName?.takeIf { it.isNotBlank() }?.let { "/$it" } ?: "")
            // Credentials go in Properties, not the URL, so characters like ';' or '%' are safe.
            val props = Properties().apply {
                setProperty("user", user)
                setProperty("password", password)
                setProperty("loginTimeout", LOGIN_TIMEOUT_SECONDS)
            }
            DriverManager.getConnection(url, props).also { conn ->
                // The app sends dates as dd/MM/yyyy text (as the old app). Read them day-first on every server,
                // whatever the SQL login's language.
                runCatching { conn.createStatement().use { it.execute("set dateformat dmy") } }
            }
        }
}
