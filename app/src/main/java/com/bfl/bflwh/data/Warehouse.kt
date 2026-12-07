package com.bfl.bflwh.data

import com.bfl.bflwh.BuildConfig

/**
 * Warehouse picked on the login screen and the SQL Server it uses (old LoginActivity.setLocate).
 * Every warehouse connects to BFLDATA with the same PDA SQL login; [countryDb] is the
 * country's own database (old Controls.getCountryDb).
 */
enum class Warehouse(val label: String, val serverIp: String, val countryDb: String) {
    UAE("UAE", "192.168.5.51", "BFLDATA"),
    OMAN("OMAN", "192.168.5.51", "BFLOMAN"),
    KUWAIT("KUWAIT", "10.40.240.2", "BFLKUWAIT"),
    QATAR("QATAR", "10.50.240.51", "BFLQATAR"),
    KSA("KSA", "10.70.240.51", "BFLKSA"),
    BAHRAIN("BAHRAIN", "10.60.240.51", "BFLBAHRAIN"),
    MALAYSIA("MALAYSIA", "10.90.240.51", "BFLMYS");

    val sqlUser: String get() = BuildConfig.WH_DB_USER
    val sqlPassword: String get() = BuildConfig.WH_DB_PASSWORD

    companion object {
        /** Database every warehouse connection opens on (old objGlobal.setDbName("BFLDATA")). */
        const val DB_NAME = "BFLDATA"

        fun fromLabel(label: String?): Warehouse? = entries.firstOrNull { it.label == label }
    }
}
