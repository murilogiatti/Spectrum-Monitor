package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.BenchmarkResultEntity
import com.example.data.db.MonitoringSessionEntity
import com.example.data.db.SpectrumDatabase
import com.example.data.export.ExportFormat
import com.example.data.export.ReportExporter
import com.example.data.hardware.BluetoothMonitorManager
import com.example.data.hardware.BluetoothScannerState
import com.example.data.hardware.ConnectionDiagnosticsManager
import com.example.data.hardware.WifiScannerManager
import com.example.data.hardware.WifiScannerState
import com.example.data.network.LanBenchmarkEngine
import com.example.data.preferences.PreferencesRepository
import com.example.data.repository.SessionAnalytics
import com.example.data.repository.SpectrumRepository
import com.example.domain.engine.ChannelRecommendationEngine
import com.example.domain.engine.CoexistenceAnalyzer
import com.example.domain.engine.WifiPerformanceCalculator
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppPreferences
import com.example.domain.model.AppThemeMode
import com.example.domain.model.BenchmarkDirection
import com.example.domain.model.BenchmarkLiveResult
import com.example.domain.model.BenchmarkProtocol
import com.example.domain.model.CalculatorResult
import com.example.domain.model.ChannelRecommendation
import com.example.domain.model.CoexistenceSummary
import com.example.domain.model.ConnectionDiagnostics
import com.example.domain.model.NetworkTopology
import com.example.domain.model.RegulatoryDomain
import com.example.domain.model.WifiBand
import com.example.service.SpectrumMonitorService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CalculatorUiState(
    val phyAMbps: Float = 866f,
    val phyBMbps: Float = 866f,
    val wifiEfficiencyPercent: Int = 58,
    val fileSizeMB: Float = 1000f,
    val selectedTopology: NetworkTopology = NetworkTopology.SAME_WIFI_CHANNEL,
    val result: CalculatorResult = WifiPerformanceCalculator.calculate(
        phyAMbps = 866.0,
        phyBMbps = 866.0,
        wifiEfficiencyPercent = 58,
        fileSizeMB = 1000.0,
        selectedTopology = NetworkTopology.SAME_WIFI_CHANNEL
    )
)

class SpectrumViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val database = SpectrumDatabase.getInstance(appContext)
    private val repository = SpectrumRepository(database.spectrumDao())
    private val preferencesRepo = PreferencesRepository(appContext)

    private val wifiManager = WifiScannerManager(appContext)
    private val bluetoothManager = BluetoothMonitorManager(appContext)
    private val diagnosticsManager = ConnectionDiagnosticsManager(appContext)
    private val benchmarkEngine = LanBenchmarkEngine()

    val preferences: StateFlow<AppPreferences> = preferencesRepo.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val wifiState: StateFlow<WifiScannerState> = wifiManager.state
    val bluetoothState: StateFlow<BluetoothScannerState> = bluetoothManager.state
    val connectionDiagnostics: StateFlow<ConnectionDiagnostics> = diagnosticsManager.diagnostics
    val benchmarkLiveResult: StateFlow<BenchmarkLiveResult> = benchmarkEngine.liveResult
    val peerServerRunning: StateFlow<Boolean> = benchmarkEngine.peerServerRunning

    val sessions: StateFlow<List<MonitoringSessionEntity>> = repository.allSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedBenchmarks: StateFlow<List<BenchmarkResultEntity>> = repository.allBenchmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recommendationsByBand: StateFlow<Map<WifiBand, List<ChannelRecommendation>>> =
        combine(wifiState, preferences) { wifi, prefs ->
            val connectedBssid = wifi.networks.firstOrNull { it.isConnected }?.bssid
            mapOf(
                WifiBand.BAND_2_4_GHZ to ChannelRecommendationEngine.recommendForBand(
                    WifiBand.BAND_2_4_GHZ, wifi.networks, prefs.regulatoryDomain, wifi.hardware, connectedBssid
                ),
                WifiBand.BAND_5_GHZ to ChannelRecommendationEngine.recommendForBand(
                    WifiBand.BAND_5_GHZ, wifi.networks, prefs.regulatoryDomain, wifi.hardware, connectedBssid
                ),
                WifiBand.BAND_6_GHZ to ChannelRecommendationEngine.recommendForBand(
                    WifiBand.BAND_6_GHZ, wifi.networks, prefs.regulatoryDomain, wifi.hardware, connectedBssid
                )
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val coexistenceSummary: StateFlow<CoexistenceSummary> =
        combine(wifiState, bluetoothState) { wifi, bt ->
            CoexistenceAnalyzer.analyze(wifi.networks, bt.devices)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            CoexistenceAnalyzer.analyze(emptyList(), emptyList())
        )

    private val _calculatorState = MutableStateFlow(CalculatorUiState())
    val calculatorState: StateFlow<CalculatorUiState> = _calculatorState.asStateFlow()

    private val _isProbingLatency = MutableStateFlow(false)
    val isProbingLatency: StateFlow<Boolean> = _isProbingLatency.asStateFlow()

    private val _activeSessionId = MutableStateFlow<Long?>(null)
    val activeSessionId: StateFlow<Long?> = _activeSessionId.asStateFlow()

    private val _activeSessionElapsedSec = MutableStateFlow(0L)
    val activeSessionElapsedSec: StateFlow<Long> = _activeSessionElapsedSec.asStateFlow()

    private val _selectedSessionAnalytics = MutableStateFlow<SessionAnalytics?>(null)
    val selectedSessionAnalytics: StateFlow<SessionAnalytics?> = _selectedSessionAnalytics.asStateFlow()

    private val _comparisonAnalytics = MutableStateFlow<Pair<SessionAnalytics, SessionAnalytics>?>(null)
    val comparisonAnalytics: StateFlow<Pair<SessionAnalytics, SessionAnalytics>?> = _comparisonAnalytics.asStateFlow()

    private val _exportFeedback = MutableStateFlow<String?>(null)
    val exportFeedback: StateFlow<String?> = _exportFeedback.asStateFlow()

    private var refreshTickerJob: Job? = null
    private var sessionJob: Job? = null
    private var benchmarkJob: Job? = null

    init {
        wifiManager.register()
        bluetoothManager.register()
        diagnosticsManager.refresh(wifiState.value.networks)
        startLightweightTicker()
    }

    private fun startLightweightTicker() {
        refreshTickerJob?.cancel()
        refreshTickerJob = viewModelScope.launch {
            while (isActive) {
                delay(5000L)
                wifiManager.updateHardwareAndPermissions()
                bluetoothManager.updateHardwareAndPermissions()
                diagnosticsManager.refresh(wifiState.value.networks)
            }
        }
    }

    fun onPermissionsUpdated() {
        wifiManager.updateHardwareAndPermissions()
        wifiManager.refreshCachedResults(scanSuccess = true)
        bluetoothManager.updateHardwareAndPermissions()
        diagnosticsManager.refresh(wifiState.value.networks)
    }

    fun requestWifiScan() {
        wifiManager.requestScan()
        diagnosticsManager.refresh(wifiState.value.networks)
    }

    fun refreshWifiCached() {
        wifiManager.refreshCachedResults(scanSuccess = true)
        diagnosticsManager.refresh(wifiState.value.networks)
    }

    fun toggleBleScan() {
        if (bluetoothState.value.isBleScanning) {
            bluetoothManager.stopBleScan()
        } else {
            bluetoothManager.startBleScan()
        }
    }

    fun toggleClassicDiscovery() {
        if (bluetoothState.value.isClassicDiscovering) {
            bluetoothManager.stopClassicDiscovery()
        } else {
            bluetoothManager.startClassicDiscovery()
        }
    }

    fun stopAllBluetoothScans() {
        bluetoothManager.stopBleScan()
        bluetoothManager.stopClassicDiscovery()
    }

    fun probeGatewayLatency(customHost: String? = null, tcpFallbackPort: Int = 80) {
        val target = customHost?.takeIf { it.isNotBlank() } ?: connectionDiagnostics.value.gatewayIp ?: return
        if (_isProbingLatency.value) return
        viewModelScope.launch {
            _isProbingLatency.value = true
            try {
                diagnosticsManager.measureLatency(target, samples = 8, tcpFallbackPort = tcpFallbackPort)
                diagnosticsManager.refresh(wifiState.value.networks)
            } finally {
                _isProbingLatency.value = false
            }
        }
    }

    fun runLanBenchmark(
        host: String,
        port: Int,
        protocol: BenchmarkProtocol,
        direction: BenchmarkDirection,
        durationSec: Int
    ) {
        benchmarkJob?.cancel()
        benchmarkJob = viewModelScope.launch {
            val latency = runCatching {
                diagnosticsManager.measureLatency(host, samples = 4, tcpFallbackPort = port)
            }.getOrNull()

            val result = benchmarkEngine.runBenchmark(host, port, protocol, direction, durationSec)
            if (result.errorMessage == null && (result.uploadMbps != null || result.downloadMbps != null)) {
                val diag = connectionDiagnostics.value
                repository.saveBenchmark(
                    BenchmarkResultEntity(
                        timestampMs = System.currentTimeMillis(),
                        targetHost = host.trim(),
                        targetPort = port,
                        protocol = protocol.label,
                        direction = direction.name,
                        durationSec = durationSec,
                        ssid = diag.ssid,
                        band = diag.band.label,
                        primaryChannel = diag.primaryChannel,
                        channelWidthMhz = diag.channelWidthMhz,
                        phyRateMbps = diag.txLinkSpeedMbps ?: diag.rxLinkSpeedMbps,
                        uploadMbps = result.uploadMbps,
                        downloadMbps = result.downloadMbps,
                        latencyMs = latency?.avgMs,
                        jitterMs = result.jitterMs ?: latency?.jitterMs,
                        packetLossPercent = result.packetLossPercent ?: latency?.packetLossPercent
                    )
                )
            }
        }
    }

    fun cancelLanBenchmark() {
        benchmarkJob?.cancel()
        benchmarkEngine.resetResult()
    }

    fun togglePeerServer(port: Int = LanBenchmarkEngine.DEFAULT_PEER_PORT) {
        if (peerServerRunning.value) {
            benchmarkEngine.stopPeerServer()
        } else {
            benchmarkEngine.startPeerServer(viewModelScope, port)
        }
    }

    fun deleteBenchmark(id: Long) {
        viewModelScope.launch { repository.deleteBenchmark(id) }
    }

    fun updateCalculator(
        phyA: Float = _calculatorState.value.phyAMbps,
        phyB: Float = _calculatorState.value.phyBMbps,
        efficiency: Int = _calculatorState.value.wifiEfficiencyPercent,
        fileSizeMB: Float = _calculatorState.value.fileSizeMB,
        topology: NetworkTopology = _calculatorState.value.selectedTopology
    ) {
        val calcResult = WifiPerformanceCalculator.calculate(
            phyAMbps = phyA.toDouble(),
            phyBMbps = phyB.toDouble(),
            wifiEfficiencyPercent = efficiency,
            fileSizeMB = fileSizeMB.toDouble(),
            selectedTopology = topology
        )
        _calculatorState.value = CalculatorUiState(
            phyAMbps = phyA,
            phyBMbps = phyB,
            wifiEfficiencyPercent = efficiency,
            fileSizeMB = fileSizeMB,
            selectedTopology = topology,
            result = calcResult
        )
    }

    // --- Monitoring Sessions ---

    fun startMonitoringSession(
        name: String,
        environmentTag: String,
        durationMinutes: Int,
        enableBackgroundService: Boolean
    ) {
        if (_activeSessionId.value != null) return
        sessionJob?.cancel()
        sessionJob = viewModelScope.launch {
            val sessionId = repository.startSession(name, environmentTag, durationMinutes, enableBackgroundService)
            _activeSessionId.value = sessionId
            _activeSessionElapsedSec.value = 0L

            if (enableBackgroundService) {
                runCatching { SpectrumMonitorService.start(appContext, name.ifBlank { "Sessão #$sessionId" }) }
            }

            val totalSeconds = durationMinutes.coerceIn(1, 480) * 60L
            var elapsed = 0L
            // Initial snapshot immediately
            recordSnapshot(sessionId)

            while (isActive && elapsed < totalSeconds && _activeSessionId.value == sessionId) {
                delay(1000L)
                elapsed++
                _activeSessionElapsedSec.value = elapsed
                // Sample every 15s using cached + throttle-safe scan every 35s to protect battery & OS limits
                if (elapsed % 35L == 0L) {
                    wifiManager.requestScan()
                }
                if (elapsed % 15L == 0L) {
                    wifiManager.refreshCachedResults(scanSuccess = true)
                    recordSnapshot(sessionId)
                }
            }
            stopMonitoringSession()
        }
    }

    fun captureManualSessionSnapshot() {
        val sid = _activeSessionId.value ?: return
        viewModelScope.launch {
            wifiManager.refreshCachedResults(scanSuccess = true)
            recordSnapshot(sid)
        }
    }

    private suspend fun recordSnapshot(sessionId: Long) {
        repository.recordWifiSnapshot(sessionId, wifiState.value.networks)
        repository.recordBluetoothSnapshot(sessionId, bluetoothState.value.devices)
    }

    fun stopMonitoringSession() {
        val sid = _activeSessionId.value ?: return
        _activeSessionId.value = null
        sessionJob?.cancel()
        sessionJob = null
        SpectrumMonitorService.stop(appContext)
        viewModelScope.launch {
            repository.finishSession(sid)
        }
    }

    fun openSessionDetails(session: MonitoringSessionEntity) {
        viewModelScope.launch {
            _selectedSessionAnalytics.value = repository.getSessionAnalytics(session)
        }
    }

    fun closeSessionDetails() {
        _selectedSessionAnalytics.value = null
    }

    fun compareSessions(first: MonitoringSessionEntity, second: MonitoringSessionEntity) {
        viewModelScope.launch {
            val a = repository.getSessionAnalytics(first)
            val b = repository.getSessionAnalytics(second)
            _comparisonAnalytics.value = a to b
        }
    }

    fun closeSessionComparison() {
        _comparisonAnalytics.value = null
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            if (_activeSessionId.value == sessionId) stopMonitoringSession()
            repository.deleteSession(sessionId)
            if (_selectedSessionAnalytics.value?.session?.id == sessionId) {
                _selectedSessionAnalytics.value = null
            }
        }
    }

    fun eraseAllLocalData() {
        viewModelScope.launch {
            stopMonitoringSession()
            repository.eraseAllLocalData()
            _selectedSessionAnalytics.value = null
            _comparisonAnalytics.value = null
        }
    }

    fun exportSessionToUri(uri: Uri, format: ExportFormat, analytics: SessionAnalytics) {
        viewModelScope.launch {
            val anonymize = preferences.value.anonymizeMacOnExport
            val result = withContext(Dispatchers.IO) {
                ReportExporter.exportToUri(appContext, uri, format, analytics, anonymize)
            }
            _exportFeedback.value = if (result.isSuccess) {
                "Relatório ${format.name} exportado com sucesso."
            } else {
                "Erro ao exportar: ${result.exceptionOrNull()?.message ?: "desconhecido"}"
            }
        }
    }

    fun clearExportFeedback() {
        _exportFeedback.value = null
    }

    // --- Preferences ---

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { preferencesRepo.setLanguage(language) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { preferencesRepo.setThemeMode(mode) }
    }

    fun setRegulatoryDomain(domain: RegulatoryDomain) {
        viewModelScope.launch { preferencesRepo.setRegulatoryDomain(domain) }
    }

    fun setAnonymizeMacOnExport(enabled: Boolean) {
        viewModelScope.launch { preferencesRepo.setAnonymizeMacOnExport(enabled) }
    }

    override fun onCleared() {
        super.onCleared()
        refreshTickerJob?.cancel()
        sessionJob?.cancel()
        benchmarkJob?.cancel()
        benchmarkEngine.stopPeerServer()
        wifiManager.unregister()
        bluetoothManager.unregister()
        SpectrumMonitorService.stop(appContext)
    }
}
