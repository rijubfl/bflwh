package com.bfl.bflwh.data

import com.bfl.bflwh.BuildConfig

/** Warehouse rules read at login (old Controls.getControlMain / getControl, kept in Global). */
data class WarehouseControl(
    /** BFLDATA.dbo.getClientlocdetails('Warehouse'), e.g. TECHNO / JAFZA / YOTO. */
    val warehouseCode: String = "",
    /** BFLDATA.dbo.getClientlocdetails('Country'), e.g. UAE / KSA. */
    val countryCode: String = "",

    // fabsmain.dbo.settings
    /** SKIPBATCHIN = 'Y'. */
    val skipBatchIn: Boolean = false,
    /** MAXTOTINBIN. */
    val maxTotInBin: Int = 1,
    /** BOXPREFIX (country-wise box prefix). */
    val boxPrefix: String = "U",
    /** GINCUSTOMCLEAR. */
    val validateGinCustomsClearance: String = "Y",
    /** LPMORAPOPALLETBUILD. */
    val lpmOrapoChecking: String = "N",
    /** Fixed in the old app: quantity entry off, keypad hidden. */
    val enterQty: Boolean = false,
    val hideKeyPad: Boolean = true,

    // BFLDATA.dbo.LocationMapping for [warehouseCode]
    val transferPrefixPda: String = "",
    val transferPrefixRobo: String = "",

    // bfldata.dbo.DataSettings export warehouse row (countries other than UAE)
    val exportCountryStoreName: String = "",
    val exportCountryCode: String = "",
    val exportCountryCostCode: String = "",
    val exportCountryLocCode: String = "",
    val countryDbName: String = "",

    val robo: RoboConfig = RoboConfig(),

    /** PdaMenuAccess menu ids the user may open (Access = 'Y' in PdaMenuAccess and PdaMenuMaster). */
    val activeMenus: Set<String> = emptySet()
)

/** Robot / sorter endpoints for the logged-in site; "" = not used there. */
data class RoboConfig(
    val serverIp: String = "",
    val chuteStatusApi: String = "",
    val chuteMappingApi: String = "",
    val sortTaskApi: String = "",
    val labelInfoApi: String = "",
    val chuteStatusApiToken: String = "",
    val chuteMappingApiToken: String = ""
) {
    companion object {
        private const val IQ_CHUTE_MAPPING = "https://api.iqhybrid.com/api/v3/wes/bfl/chutes/mapping/"

        /** Old getControlMain robo block: by country, and for UAE by warehouse code. */
        fun forSite(countryCode: String, warehouseCode: String, serverIp: String): RoboConfig = when (countryCode) {
            "UAE" -> when (warehouseCode) {
                "TECHNO" -> RoboConfig(
                    serverIp = "192.168.11.67",
                    chuteStatusApi = "http://192.168.8.13:8511/api/wms-send-chute-status-to-wcs/",
                    chuteMappingApi = "http://192.168.8.13:8511/api/wms-sort-plan/",
                    sortTaskApi = "http://192.168.8.14:18151/Conveyor/WCS151/",
                    labelInfoApi = "http://192.168.8.14:18153/Conveyor/WCS153/"
                )
                "JAFZA" -> RoboConfig(
                    serverIp = "10.23.8.251",
                    chuteStatusApi = "http://bfljbl.fortiddns.com:3001/api/v1/wms/chute/",
                    chuteMappingApi = IQ_CHUTE_MAPPING,
                    chuteStatusApiToken = BuildConfig.ROBO_CHUTE_STATUS_TOKEN,
                    chuteMappingApiToken = BuildConfig.ROBO_JAFZA_MAPPING_TOKEN
                )
                "YOTO" -> RoboConfig(serverIp = "192.168.11.67")
                else -> RoboConfig()
            }
            "KSA" -> RoboConfig(
                serverIp = "10.70.240.223",
                chuteStatusApi = "http://bflksawh1.fortiddns.com:3001/api/v1/wms/chute/",
                chuteMappingApi = IQ_CHUTE_MAPPING,
                sortTaskApi = "http://10.70.8.13:3001/api/v1/wms/tote/details/",
                labelInfoApi = "http://10.70.8.13:3001/api/v1/wms/print/",
                chuteStatusApiToken = BuildConfig.ROBO_CHUTE_STATUS_TOKEN,
                chuteMappingApiToken = BuildConfig.ROBO_KSA_MAPPING_TOKEN
            )
            else -> RoboConfig(serverIp = serverIp)
        }
    }
}
