package com.example.domain.model

enum class WifiBand(val label: String, val minMhz: Int, val maxMhz: Int) {
    BAND_2_4_GHZ("2,4 GHz", 2400, 2500),
    BAND_5_GHZ("5 GHz", 5150, 5925),
    BAND_6_GHZ("6 GHz", 5925, 7125),
    UNKNOWN("Desconhecida", 0, 0)
}

enum class WifiStandard(val label: String, val generation: Int) {
    LEGACY("802.11a/b/g", 3),
    WIFI_4("Wi-Fi 4 (802.11n)", 4),
    WIFI_5("Wi-Fi 5 (802.11ac)", 5),
    WIFI_6("Wi-Fi 6 (802.11ax)", 6),
    WIFI_6E("Wi-Fi 6E (6 GHz)", 6),
    WIFI_7("Wi-Fi 7 (802.11be)", 7),
    UNKNOWN("Desconhecido", 0)
}

enum class RegulatoryDomain(val code: String, val displayNamePt: String, val displayNameEn: String) {
    BR("BR", "Brasil (Anatel)", "Brazil (Anatel)"),
    US("US", "Estados Unidos (FCC)", "United States (FCC)"),
    EU("EU", "União Europeia (ETSI)", "European Union (ETSI)"),
    JP("JP", "Japão (TELEC)", "Japan (TELEC)")
}

enum class ChannelGrade {
    EXCELLENT,
    GOOD,
    FAIR,
    CONGESTED
}

enum class WifiSortOption {
    SIGNAL_DESC,
    FREQUENCY_ASC,
    CHANNEL_ASC,
    NAME_ASC,
    LAST_SEEN_DESC
}

data class SignalSample(
    val timestampMs: Long,
    val rssiDbm: Int
)

data class WifiNetwork(
    val bssid: String,
    val ssid: String,
    val isHidden: Boolean,
    val manufacturer: String?,
    val isRandomizedMac: Boolean,
    val frequencyMhz: Int,
    val band: WifiBand,
    val primaryChannel: Int,
    val centerChannel: Int?,
    val centerFreqMhz: Int,
    val channelWidthMhz: Int?, // 20, 40, 80, 160, 320, or null if unavailable
    val spanStartMhz: Int,
    val spanEndMhz: Int,
    val isDfs: Boolean,
    val rssiDbm: Int,
    val qualityPercent: Int,
    val standard: WifiStandard,
    val security: String,
    val capabilitiesRaw: String,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val isConnected: Boolean,
    val rssiHistory: List<SignalSample>
)

data class SsidGroup(
    val ssidKey: String,
    val displaySsid: String,
    val isHidden: Boolean,
    val accessPoints: List<WifiNetwork>,
    val strongestRssiDbm: Int,
    val hasConnectedAp: Boolean
)

data class WifiHardwareCapabilities(
    val hasWifiHardware: Boolean = true,
    val isWifiEnabled: Boolean = false,
    val supports5GHz: Boolean? = null,
    val supports6GHz: Boolean? = null,
    val supportsWifi6: Boolean? = null,
    val supportsWifi7: Boolean? = null
)

data class ChannelRecommendation(
    val band: WifiBand,
    val channel: Int,
    val centerFreqMhz: Int,
    val recommendedWidthMhz: Int,
    val grade: ChannelGrade,
    val score: Int, // 0..100 higher is cleaner
    val overlappingNetworkCount: Int,
    val strongestInterfererDbm: Int?,
    val isDfs: Boolean,
    val interferenceIndex: Double,
    val stabilityPenalty: Double,
    val reasonPt: String,
    val reasonEn: String,
    val widthTradeoffPt: String,
    val widthTradeoffEn: String
)

enum class BluetoothTech(val label: String) {
    CLASSIC("Classic"),
    BLE("BLE"),
    DUAL("Dual Mode"),
    UNKNOWN("Desconhecido")
}

enum class BluetoothAddressType {
    PUBLIC,
    STATIC_RANDOM,
    RESOLVABLE_PRIVATE,
    NON_RESOLVABLE_PRIVATE,
    UNKNOWN
}

enum class BluetoothCategory {
    SMARTPHONE,
    HEADPHONES,
    SMARTWATCH,
    TV,
    COMPUTER,
    GAMEPAD,
    IOT,
    BEACON,
    UNKNOWN
}

enum class BondStatus {
    BONDED,
    BONDING,
    NONE,
    UNAVAILABLE
}

data class BluetoothDeviceInfo(
    val address: String,
    val addressType: BluetoothAddressType,
    val isRandomizedAddress: Boolean,
    val name: String?,
    val deviceTypeLabel: String?,
    val manufacturer: String?,
    val category: BluetoothCategory,
    val rssiDbm: Int?,
    val txPowerDbm: Int?,
    val technology: BluetoothTech,
    val serviceUuids: List<String>,
    val advertisingDataSummary: String?,
    val bondStatus: BondStatus,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val rssiHistory: List<SignalSample>
)

data class CoexistenceSummary(
    val wifi24Count: Int,
    val wifi24StrongCount: Int,
    val wifi24WideChannelCount: Int,
    val btClassicCount: Int,
    val bleCount: Int,
    val btStrongCount: Int,
    val riskLevel: ChannelGrade,
    val findingsPt: List<String>,
    val findingsEn: List<String>,
    val recommendationsPt: List<String>,
    val recommendationsEn: List<String>
)

data class LatencyStats(
    val targetHost: String,
    val samplesSent: Int,
    val samplesReceived: Int,
    val minMs: Double?,
    val avgMs: Double?,
    val maxMs: Double?,
    val jitterMs: Double?,
    val packetLossPercent: Double,
    val methodUsed: String,
    val timestampMs: Long
)

data class ConnectionDiagnostics(
    val isConnectedWifi: Boolean,
    val ssid: String?,
    val bssid: String?,
    val apManufacturer: String?,
    val localIpAddresses: List<String>,
    val gatewayIp: String?,
    val dnsServers: List<String>,
    val frequencyMhz: Int?,
    val primaryChannel: Int?,
    val band: WifiBand,
    val channelWidthMhz: Int?,
    val rssiDbm: Int?,
    val qualityPercent: Int?,
    val txLinkSpeedMbps: Int?,
    val rxLinkSpeedMbps: Int?,
    val maxSupportedTxMbps: Int?,
    val maxSupportedRxMbps: Int?,
    val wifiStandard: WifiStandard,
    val latencyStats: LatencyStats?,
    val qualityHistory: List<ConnectionQualityPoint>
)

data class ConnectionQualityPoint(
    val timestampMs: Long,
    val rssiDbm: Int,
    val txMbps: Int?,
    val rxMbps: Int?,
    val latencyMs: Double?
)

enum class BenchmarkProtocol(val label: String) {
    IPERF3_TCP("iperf3 TCP"),
    IPERF3_UDP("iperf3 UDP"),
    PEER_TCP("Peer LAN TCP"),
    PEER_UDP("Peer LAN UDP")
}

enum class BenchmarkDirection(val labelPt: String, val labelEn: String) {
    UPLOAD("Upload", "Upload"),
    DOWNLOAD("Download", "Download"),
    BIDIRECTIONAL("Bidirecional", "Bidirectional")
}

data class BenchmarkLiveResult(
    val isRunning: Boolean = false,
    val statusMessage: String = "",
    val progressFraction: Float = 0f,
    val uploadMbps: Double? = null,
    val downloadMbps: Double? = null,
    val latencyMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPercent: Double? = null,
    val bytesTransferred: Long = 0L,
    val errorMessage: String? = null
)

enum class NetworkTopology {
    SAME_WIFI_CHANNEL,
    INDEPENDENT_WIFI_BANDS,
    ONE_ETHERNET_ONE_WIFI,
    BOTH_ETHERNET
}

data class TopologyEstimate(
    val topology: NetworkTopology,
    val theoreticalCombinedMbps: Double,
    val estimatedRealMbps: Double,
    val estimatedRealMBps: Double,
    val estimatedRealMiBps: Double,
    val estimatedTransferSeconds: Double
)

data class CalculatorResult(
    val selectedEstimate: TopologyEstimate,
    val comparisons: List<TopologyEstimate>,
    val recommendationsPt: List<String>,
    val recommendationsEn: List<String>
)

enum class AppLanguage(val code: String) {
    PT_BR("pt"),
    EN("en")
}

enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class AppPreferences(
    val language: AppLanguage = AppLanguage.PT_BR,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val regulatoryDomain: RegulatoryDomain = RegulatoryDomain.BR
)

enum class CellularGeneration(val label: String) {
    NR_5G_SA("5G SA"),
    NR_5G_NSA("5G NSA"),
    LTE_4G_PLUS("4G+ (LTE-A)"),
    LTE_4G("4G (LTE)"),
    WCDMA_3G("3G (UMTS/HSPA)"),
    GSM_2G("2G (GSM/EDGE)"),
    UNKNOWN("Desconhecido")
}

data class CellularRfSample(
    val timestampMs: Long,
    val rsrpDbm: Int?,
    val rsrqDb: Int?,
    val sinrDb: Int?
)

data class CellTowerInfo(
    val isRegistered: Boolean,
    val technology: String, // "5G NR", "4G LTE", "3G WCDMA", "2G GSM"
    val pci: Int?,
    val arfcn: Int?,
    val bandLabel: String?,
    val frequencyMhz: Double?,
    val bandwidthKhz: Int?,
    val rsrpDbm: Int?,
    val rsrqDb: Int?,
    val sinrDb: Int?,
    val cqi: Int?,
    val timingAdvance: Int?,
    val tac: Int?,
    val cellId: Long?
)

data class CellularDataLink(
    val isActiveCellularData: Boolean,
    val localIps: List<String>,
    val dnsServers: List<String>,
    val downstreamKbps: Int?,
    val upstreamKbps: Int?,
    val isMetered: Boolean
)

data class SimCellularInfo(
    val subscriptionId: Int,
    val slotIndex: Int, // 0-based -> Slot 1, Slot 2
    val isEmbeddedEsim: Boolean,
    val displayName: String,
    val carrierName: String,
    val mcc: String?,
    val mnc: String?,
    val isDefaultData: Boolean,
    val isDefaultVoice: Boolean,
    val isRoaming: Boolean,
    val generation: CellularGeneration,
    val dataNetworkTypeName: String,
    val rsrpDbm: Int?,
    val rsrqDb: Int?,
    val sinrDb: Int?,
    val signalLevel0To4: Int?,
    val servingCell: CellTowerInfo?,
    val neighborCells: List<CellTowerInfo>,
    val rfHistory: List<CellularRfSample>
)

data class MobileNetworkState(
    val hasTelephonyHardware: Boolean = true,
    val hasPhoneStatePermission: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val activeSims: List<SimCellularInfo> = emptyList(),
    val dataLink: CellularDataLink = CellularDataLink(
        isActiveCellularData = false,
        localIps = emptyList(),
        dnsServers = emptyList(),
        downstreamKbps = null,
        upstreamKbps = null,
        isMetered = true
    ),
    val lastUpdatedMs: Long = 0L
)
