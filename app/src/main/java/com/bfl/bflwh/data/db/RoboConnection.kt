package com.bfl.bflwh.data.db

import com.bfl.bflwh.BuildConfig
import com.bfl.bflwh.data.Warehouse
import com.bfl.bflwh.data.WarehouseControl

/**
 * Robot SQL Server of a site: TechnoRobo, JafzaRobo, KsaRobo.
 * The one used is picked from the logged-in site (Settings > Warehouse Control > Warehouse code):
 * TECHNO -> TechnoRobo, JAFZA -> JafzaRobo, country KSA -> KsaRobo.
 * Opened like the old tmpConnectDb(serverName, dbName): the PDA SQL login (BFLPDA, same as the warehouse).
 * local.properties wh.robo.<site>.db.* can override each part; blank = default
 * (host: the site's robo server IP, database: BFLDATA, login: the warehouse login).
 */
enum class RoboConnection(
    val label: String,
    private val defaultHost: String,
    private val hostOverride: String,
    private val dbNameOverride: String,
    private val userOverride: String,
    private val passwordOverride: String
) {
    TECHNO(
        "TechnoRobo", "192.168.11.67",
        BuildConfig.ROBO_TECHNO_DB_HOST, BuildConfig.ROBO_TECHNO_DB_NAME,
        BuildConfig.ROBO_TECHNO_DB_USER, BuildConfig.ROBO_TECHNO_DB_PASSWORD
    ),
    JAFZA(
        "JafzaRobo", "10.23.8.251",
        BuildConfig.ROBO_JAFZA_DB_HOST, BuildConfig.ROBO_JAFZA_DB_NAME,
        BuildConfig.ROBO_JAFZA_DB_USER, BuildConfig.ROBO_JAFZA_DB_PASSWORD
    ),
    KSA(
        "KsaRobo", "10.70.240.223",
        BuildConfig.ROBO_KSA_DB_HOST, BuildConfig.ROBO_KSA_DB_NAME,
        BuildConfig.ROBO_KSA_DB_USER, BuildConfig.ROBO_KSA_DB_PASSWORD
    );

    val host: String get() = hostOverride.trim().ifEmpty { defaultHost }
    val dbName: String get() = dbNameOverride.trim().ifEmpty { Warehouse.DB_NAME }
    val user: String get() = userOverride.trim().ifEmpty { BuildConfig.WH_DB_USER }
    val password: String get() = if (userOverride.isBlank()) BuildConfig.WH_DB_PASSWORD else passwordOverride

    /** A SQL login is available (own or the warehouse one). */
    val isConfigured: Boolean get() = user.isNotBlank()

    companion object {
        /** The robot connection of the logged-in site, or null when the site has none. */
        fun forSite(control: WarehouseControl): RoboConnection? = when {
            control.countryCode.equals("KSA", ignoreCase = true) -> KSA
            control.warehouseCode.equals("TECHNO", ignoreCase = true) -> TECHNO
            control.warehouseCode.equals("JAFZA", ignoreCase = true) -> JAFZA
            else -> null
        }
    }
}
