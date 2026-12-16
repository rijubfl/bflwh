package com.bfl.bflwh.data

/** Logged-in PDA user (pdausers on the warehouse server). */
data class User(
    val userId: Int,
    val username: String,
    /** Employee name from payroll (falls back to [username]). */
    val displayName: String,
    val empCode: String = "",
    val fcCode: String = "",
    /** pdausers.SealPrint. */
    val sealPrinterName: String = "",
    /** pdausers.PrntName. */
    val userPrinterName: String = "",
    /** pdausers.UserAllowMixCategoryBuild ('Y' / 'N'). */
    val allowMixCategoryBuild: Boolean = false,
    /**
     * pdausers.mainuserid: the user's fabsmain.dbo.[user] id, which the legacy WMS writes to USA.dbo.UsaPallets /
     * KNBBoxes.userid (0 = not linked).
     */
    val mainUserId: Int = 0,
    /** fabsmain.dbo.[user].username of [mainUserId] (the "User" on legacy pallet stickers), "" when not linked. */
    val mainUserName: String = ""
)

/** Abstraction over authentication so the UI does not care where users come from. */
interface AuthRepository {
    suspend fun login(warehouse: Warehouse, username: String, password: String, device: DeviceIdentity): Result<User>
    fun logout()
}
