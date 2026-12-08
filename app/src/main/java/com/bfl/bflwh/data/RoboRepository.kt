package com.bfl.bflwh.data

import com.bfl.bflwh.data.db.DbConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Robot database queries, on the logged-in site's robot connection (TECHNO -> TechnoRobo, ...). */
object RoboRepository {

    /** Shops from DataSettings as "RoboShopId - ShopName", sorted by name, without blanks or duplicates. */
    suspend fun shops(): List<String> = withContext(Dispatchers.IO) {
        DbConnection.connectRobo().use { conn ->
            conn.createStatement().use { st ->
                // RoboShopId is the ShopId used in ROBOTICS.dbo.ChuteConfiguration.
                st.executeQuery(
                    "select distinct RoboShopId, ShopName = ltrim(rtrim(ShopName)) from dbo.DataSettings " +
                        "where isnull(ltrim(rtrim(ShopName)), '') <> '' order by 2"
                ).use { rs ->
                    buildList {
                        while (rs.next()) {
                            shopDisplay(rs.getString(1).clean(), rs.getString(2).clean())
                                .takeIf { it.isNotEmpty() }?.let(::add)
                        }
                    }
                }
            }
        }
    }

    /**
     * A chute's Status from ROBOTICS.dbo.ChuteIdMaster, and its ShopId, ShopName and TotId from
     * ROBOTICS.dbo.ChuteConfiguration (blank when it has no configuration row).
     * All values trimmed, "" when null.
     */
    data class ChuteDetails(
        val status: String,
        val shopId: String,
        val shopName: String,
        val toteId: String
    ) {
        /** Shop shown as "shopid - shopname" (either part alone when the other is blank). */
        val shopDisplay: String get() = shopDisplay(shopId, shopName)
    }

    /** The chute's details, or null when the chute is not in ChuteIdMaster. */
    suspend fun chuteDetails(chuteId: String): ChuteDetails? = withContext(Dispatchers.IO) {
        DbConnection.connectRobo().use { conn ->
            val status = conn.prepareStatement(
                "select top 1 Status from ROBOTICS.dbo.ChuteIdMaster where ChuteId = ?"
            ).use { st ->
                st.setString(1, chuteId)
                st.executeQuery().use { rs -> if (rs.next()) rs.getString(1).clean() else null }
            } ?: return@withContext null

            conn.prepareStatement(
                "select top 1 ShopId, ShopName, TotId from ROBOTICS.dbo.ChuteConfiguration where ChuteId = ?"
            ).use { st ->
                st.setString(1, chuteId)
                st.executeQuery().use { rs ->
                    if (rs.next()) {
                        ChuteDetails(status, rs.getString("ShopId").clean(), rs.getString("ShopName").clean(), rs.getString("TotId").clean())
                    } else {
                        ChuteDetails(status, "", "", "")
                    }
                }
            }
        }
    }

    /** Shop as "shopid - shopname" (either part alone when the other is blank). */
    fun shopDisplay(shopId: String, shopName: String): String =
        listOf(shopId, shopName).filter { it.isNotEmpty() }.joinToString(" - ")

    private fun String?.clean(): String = this?.trim().orEmpty()
}
