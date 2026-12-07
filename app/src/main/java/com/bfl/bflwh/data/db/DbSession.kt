package com.bfl.bflwh.data.db

import com.bfl.bflwh.data.DeviceIdentity
import com.bfl.bflwh.data.User
import com.bfl.bflwh.data.Warehouse
import com.bfl.bflwh.data.WarehouseControl
import java.sql.Connection

/**
 * Values the old app kept in its Global object, set after a successful login
 * and used by later screens (DB connections, profile).
 */
object DbSession {
    /** Warehouse (country) chosen at login; its server is where every query runs. */
    @Volatile var warehouse: Warehouse? = null
    @Volatile var user: User? = null

    /** Warehouse rules and menus read at login (old getControlMain / getControl). */
    @Volatile var control: WarehouseControl = WarehouseControl()

    /** This PDA's identity, captured at login. */
    @Volatile var device: DeviceIdentity? = null

    /** First open usa.dbo.usacountchk DelDate (dd/MM/yyyy) at login, "" when none. */
    @Volatile var delDate: String = ""

    val serverIp: String get() = warehouse?.serverIp.orEmpty()

    /** Old global.getDbName(): always BFLDATA. */
    val dbName: String get() = Warehouse.DB_NAME

    /** Device id written to LoginUserPda / WHPdaUserVersion (old objGlobal.getDeviceName() = ANDROID_ID). */
    val deviceId: String get() = device?.androidId.orEmpty()

    /** New connection to the logged-in warehouse server on BFLDATA (old objGlobal.getConnection()). */
    suspend fun connect(): Connection {
        val wh = warehouse ?: throw IllegalStateException("Not logged in")
        return DbConnection.connectWarehouse(wh)
    }

    fun clear() {
        warehouse = null
        user = null
        control = WarehouseControl()
        device = null
        delDate = ""
    }
}
