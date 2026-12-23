package com.example.data.hardware

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityWcdma
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import com.example.domain.engine.CellularBandMath
import com.example.domain.model.CellTowerInfo
import com.example.domain.model.CellularDataLink
import com.example.domain.model.CellularGeneration
import com.example.domain.model.CellularRfSample
import com.example.domain.model.MobileNetworkState
import com.example.domain.model.SimCellularInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Collects real per-SIM and per-eSIM cellular radio telemetry (4G LTE, 5G NR SA/NSA, 3G, 2G)
 * using Android's SubscriptionManager, TelephonyManager.createForSubscriptionId(), and ConnectivityManager.
 * Never fabricates signal metrics or bands when unavailable from the modem.
 */
class MobileNetworkManager(context: Context) {

    private val appContext = context.applicationContext
    private val telephonyManager = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val subscriptionManager = appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
    private val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val rfHistoryBySubId = mutableMapOf<Int, ArrayDeque<CellularRfSample>>()

    private val _state = MutableStateFlow(MobileNetworkState())
    val state: StateFlow<MobileNetworkState> = _state.asStateFlow()

    @SuppressLint("MissingPermission")
    fun refresh() {
        val hasHw = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) && telephonyManager != null
        val hasPhonePerm = PermissionHelper.hasPhoneStatePermission(appContext)
        val hasLocPerm = PermissionHelper.hasFineLocationPermission(appContext)
        val dataLink = readCellularDataLink()

        if (!hasHw || !hasPhonePerm) {
            _state.value = MobileNetworkState(
                hasTelephonyHardware = hasHw,
                hasPhoneStatePermission = hasPhonePerm,
                hasLocationPermission = hasLocPerm,
                activeSims = emptyList(),
                dataLink = dataLink,
                lastUpdatedMs = System.currentTimeMillis()
            )
            return
        }

        val defaultDataSubId = SubscriptionManager.getDefaultDataSubscriptionId()
        val defaultVoiceSubId = SubscriptionManager.getDefaultVoiceSubscriptionId()
        val subs: List<SubscriptionInfo> = runCatching {
            subscriptionManager?.activeSubscriptionInfoList.orEmpty()
        }.getOrDefault(emptyList())

        val now = System.currentTimeMillis()
        val simInfos = subs.map { sub ->
            buildSimCellularInfo(
                sub = sub,
                defaultDataSubId = defaultDataSubId,
                defaultVoiceSubId = defaultVoiceSubId,
                hasLocPerm = hasLocPerm,
                now = now
            )
        }.sortedBy { it.slotIndex }

        _state.value = MobileNetworkState(
            hasTelephonyHardware = true,
            hasPhoneStatePermission = true,
            hasLocationPermission = hasLocPerm,
            activeSims = simInfos,
            dataLink = dataLink,
            lastUpdatedMs = now
        )
    }

    @SuppressLint("MissingPermission")
    private fun buildSimCellularInfo(
        sub: SubscriptionInfo,
        defaultDataSubId: Int,
        defaultVoiceSubId: Int,
        hasLocPerm: Boolean,
        now: Long
    ): SimCellularInfo {
        val subId = sub.subscriptionId
        val subTm = telephonyManager?.createForSubscriptionId(subId) ?: telephonyManager!!

        val isEsim = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { sub.isEmbedded }.getOrDefault(false)
        } else false

        val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) sub.mccString else null
        val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) sub.mncString else null
        val carrier = sub.carrierName?.toString()?.takeIf { it.isNotBlank() }
            ?: runCatching { subTm.networkOperatorName }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: "SIM ${sub.simSlotIndex + 1}"
        val display = sub.displayName?.toString()?.takeIf { it.isNotBlank() } ?: carrier

        val dataNetType = runCatching { subTm.dataNetworkType }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)
        val isRoaming = runCatching { subTm.isNetworkRoaming }.getOrDefault(sub.dataRoaming == SubscriptionManager.DATA_ROAMING_ENABLE)

        // Read allCellInfo for this subscription when location permission is granted
        val allCells: List<CellTowerInfo> = if (hasLocPerm) {
            val rawCells = runCatching { subTm.allCellInfo.orEmpty() }.getOrDefault(emptyList())
            rawCells.mapNotNull { parseCellInfo(it) }
        } else emptyList()

        val servingCell = allCells.firstOrNull { it.isRegistered }
        val neighborCells = allCells.filterNot { it.isRegistered }
            .sortedByDescending { it.rsrpDbm ?: Int.MIN_VALUE }

        // Fallback to SignalStrength API if allCellInfo wasn't granted or returned empty
        val sigStrength = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { subTm.signalStrength }.getOrNull()
        } else null

        var rsrp = servingCell?.rsrpDbm
        var rsrq = servingCell?.rsrqDb
        var sinr = servingCell?.sinrDb
        val level0To4 = sigStrength?.level?.takeIf { it in 0..4 }

        if (rsrp == null && sigStrength != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val nrSig = sigStrength.getCellSignalStrengths(CellSignalStrengthNr::class.java).firstOrNull()
            val lteSig = sigStrength.getCellSignalStrengths(CellSignalStrengthLte::class.java).firstOrNull()
            if (nrSig != null) {
                rsrp = validDbm(nrSig.ssRsrp) ?: validDbm(nrSig.csiRsrp)
                rsrq = validDb(nrSig.ssRsrq) ?: validDb(nrSig.csiRsrq)
                sinr = validSinr(nrSig.ssSinr) ?: validSinr(nrSig.csiSinr)
            } else if (lteSig != null) {
                rsrp = validDbm(lteSig.rsrp)
                rsrq = validDb(lteSig.rsrq)
                sinr = validSinr(lteSig.rssnr)
            }
        }

        val hasNrCell = allCells.any { it.technology == "5G NR" } ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                sigStrength?.getCellSignalStrengths(CellSignalStrengthNr::class.java)?.isNotEmpty() == true)

        val generation = resolveGeneration(dataNetType, hasNrCell)
        val typeName = networkTypeName(dataNetType, generation)

        // Append to per-SIM live history (bounded to 40 samples)
        val history = rfHistoryBySubId.getOrPut(subId) { ArrayDeque() }
        if (rsrp != null || rsrq != null || sinr != null) {
            if (history.isEmpty() || now - history.last().timestampMs >= 2000L) {
                history.addLast(CellularRfSample(now, rsrp, rsrq, sinr))
                while (history.size > 40) history.removeFirst()
            }
        }

        return SimCellularInfo(
            subscriptionId = subId,
            slotIndex = sub.simSlotIndex,
            isEmbeddedEsim = isEsim,
            displayName = display,
            carrierName = carrier,
            mcc = mcc,
            mnc = mnc,
            isDefaultData = subId == defaultDataSubId,
            isDefaultVoice = subId == defaultVoiceSubId,
            isRoaming = isRoaming,
            generation = generation,
            dataNetworkTypeName = typeName,
            rsrpDbm = rsrp,
            rsrqDb = rsrq,
            sinrDb = sinr,
            signalLevel0To4 = level0To4,
            servingCell = servingCell,
            neighborCells = neighborCells,
            rfHistory = history.toList()
        )
    }

    private fun parseCellInfo(cell: CellInfo): CellTowerInfo? {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cell is CellInfoNr -> {
                val id = cell.cellIdentity as? CellIdentityNr ?: return null
                val ss = cell.cellSignalStrength as? CellSignalStrengthNr ?: return null
                val nrarfcn = id.nrarfcn.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 }
                val bands = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) id.bands else intArrayOf()
                val bandFreq = nrarfcn?.let { CellularBandMath.nrArfcnToBandAndFreq(it, bands) }
                CellTowerInfo(
                    isRegistered = cell.isRegistered,
                    technology = "5G NR",
                    pci = id.pci.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
                    arfcn = nrarfcn,
                    bandLabel = bandFreq?.bandName ?: bands.takeIf { it.isNotEmpty() }?.joinToString("/") { "n$it" },
                    frequencyMhz = bandFreq?.frequencyMhz,
                    bandwidthKhz = null,
                    rsrpDbm = validDbm(ss.ssRsrp) ?: validDbm(ss.csiRsrp),
                    rsrqDb = validDb(ss.ssRsrq) ?: validDb(ss.csiRsrq),
                    sinrDb = validSinr(ss.ssSinr) ?: validSinr(ss.csiSinr),
                    cqi = null,
                    timingAdvance = null,
                    tac = id.tac.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
                    cellId = id.nci.takeIf { it != CellInfo.UNAVAILABLE_LONG && it >= 0L }
                )
            }

            cell is CellInfoLte -> {
                val id: CellIdentityLte = cell.cellIdentity
                val ss: CellSignalStrengthLte = cell.cellSignalStrength
                val earfcn = id.earfcn.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 }
                val bandFreq = earfcn?.let { CellularBandMath.earfcnToBandAndFreq(it) }
                val bwKhz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    id.bandwidth.takeIf { it != CellInfo.UNAVAILABLE && it > 0 }
                } else null
                CellTowerInfo(
                    isRegistered = cell.isRegistered,
                    technology = "4G LTE",
                    pci = id.pci.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
                    arfcn = earfcn,
                    bandLabel = bandFreq?.bandName,
                    frequencyMhz = bandFreq?.frequencyMhz,
                    bandwidthKhz = bwKhz,
                    rsrpDbm = validDbm(ss.rsrp),
                    rsrqDb = validDb(ss.rsrq),
                    sinrDb = validSinr(ss.rssnr),
                    cqi = ss.cqi.takeIf { it != CellInfo.UNAVAILABLE && it in 0..15 },
                    timingAdvance = ss.timingAdvance.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
                    tac = id.tac.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
                    cellId = id.ci.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 }?.toLong()
                )
            }

            cell is CellInfoWcdma -> {
                val id: CellIdentityWcdma = cell.cellIdentity
                val ss = cell.cellSignalStrength
                CellTowerInfo(
                    isRegistered = cell.isRegistered,
                    technology = "3G WCDMA",
                    pci = id.psc.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
                    arfcn = id.uarfcn.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
                    bandLabel = "UMTS",
                    frequencyMhz = null,
                    bandwidthKhz = 5000,
                    rsrpDbm = validDbm(ss.dbm),
                    rsrqDb = null,
                    sinrDb = null,
                    cqi = null,
                    timingAdvance = null,
                    tac = id.lac.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
                    cellId = id.cid.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 }?.toLong()
                )
            }

            cell is CellInfoGsm -> {
                val id: CellIdentityGsm = cell.cellIdentity
                val ss = cell.cellSignalStrength
                CellTowerInfo(
                    isRegistered = cell.isRegistered,
                    technology = "2G GSM",
                    pci = null,
                    arfcn = id.arfcn.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
                    bandLabel = "GSM",
                    frequencyMhz = null,
                    bandwidthKhz = 200,
                    rsrpDbm = validDbm(ss.dbm),
                    rsrqDb = null,
                    sinrDb = null,
                    cqi = null,
                    timingAdvance = null,
                    tac = id.lac.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
                    cellId = id.cid.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 }?.toLong()
                )
            }

            else -> null
        }
    }

    @SuppressLint("MissingPermission")
    private fun readCellularDataLink(): CellularDataLink {
        val cm = connectivityManager ?: return CellularDataLink(false, emptyList(), emptyList(), null, null, true)
        val active = cm.activeNetwork
        val caps = active?.let { cm.getNetworkCapabilities(it) }
        val isCell = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        if (!isCell) {
            return CellularDataLink(false, emptyList(), emptyList(), null, null, true)
        }
        val lp = cm.getLinkProperties(active)
        val ips = lp?.linkAddresses?.mapNotNull { it.address?.hostAddress }.orEmpty()
        val dns = lp?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
        val down = caps.linkDownstreamBandwidthKbps.takeIf { it > 0 }
        val up = caps.linkUpstreamBandwidthKbps.takeIf { it > 0 }
        val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return CellularDataLink(
            isActiveCellularData = true,
            localIps = ips,
            dnsServers = dns,
            downstreamKbps = down,
            upstreamKbps = up,
            isMetered = metered
        )
    }

    private fun resolveGeneration(networkType: Int, hasNrCell: Boolean): CellularGeneration {
        return when (networkType) {
            TelephonyManager.NETWORK_TYPE_NR -> CellularGeneration.NR_5G_SA
            TelephonyManager.NETWORK_TYPE_LTE -> if (hasNrCell) CellularGeneration.NR_5G_NSA else CellularGeneration.LTE_4G
            19 -> if (hasNrCell) CellularGeneration.NR_5G_NSA else CellularGeneration.LTE_4G_PLUS // NETWORK_TYPE_LTE_CA
            TelephonyManager.NETWORK_TYPE_UMTS,
            TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSPAP -> CellularGeneration.WCDMA_3G
            TelephonyManager.NETWORK_TYPE_GPRS,
            TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_GSM -> CellularGeneration.GSM_2G
            else -> if (hasNrCell) CellularGeneration.NR_5G_NSA else CellularGeneration.UNKNOWN
        }
    }

    private fun networkTypeName(networkType: Int, gen: CellularGeneration): String = when (networkType) {
        TelephonyManager.NETWORK_TYPE_NR -> "NR (5G Standalone)"
        TelephonyManager.NETWORK_TYPE_LTE -> if (gen == CellularGeneration.NR_5G_NSA) "LTE + NR (5G NSA)" else "LTE (4G)"
        19 -> if (gen == CellularGeneration.NR_5G_NSA) "LTE-A + NR (5G NSA)" else "LTE-CA (4G+)"
        TelephonyManager.NETWORK_TYPE_HSPAP -> "HSPA+ (3G+)"
        TelephonyManager.NETWORK_TYPE_HSPA -> "HSPA (3G)"
        TelephonyManager.NETWORK_TYPE_UMTS -> "UMTS (3G)"
        TelephonyManager.NETWORK_TYPE_EDGE -> "EDGE (2G)"
        TelephonyManager.NETWORK_TYPE_GPRS -> "GPRS (2G)"
        else -> gen.label
    }

    private fun validDbm(v: Int): Int? = v.takeIf { it != CellInfo.UNAVAILABLE && it in -150..-30 }
    private fun validDb(v: Int): Int? = v.takeIf { it != CellInfo.UNAVAILABLE && it in -35..0 }
    private fun validSinr(v: Int): Int? = v.takeIf { it != CellInfo.UNAVAILABLE && it in -25..50 }
}
