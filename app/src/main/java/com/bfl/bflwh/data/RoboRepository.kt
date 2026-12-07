package com.bfl.bflwh.data

import com.bfl.bflwh.data.db.DbConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Robot database queries, on the logged-in site's robot connection (TECHNO -> TechnoRobo, ...). */
object RoboRepository {

    /** Shop names from DataSettings, sorted, without blanks or duplicates. */
    suspend fun shopNames(): List<String> = withContext(Dispatchers.IO) {
        DbConnection.connectRobo().use { conn ->
            conn.createStatement().use { st ->
                st.executeQuery(
                    "select distinct ShopName = ltrim(rtrim(ShopName)) from dbo.DataSettings " +
                        "where isnull(ltrim(rtrim(ShopName)), '') <> '' order by 1"
                ).use { rs ->
                    buildList { while (rs.next()) rs.getString(1)?.let(::add) }
                }
            }
        }
    }
}
