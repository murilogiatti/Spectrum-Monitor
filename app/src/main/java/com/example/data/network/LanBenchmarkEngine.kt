package com.example.data.network

import com.example.domain.engine.WifiChannelMath
import com.example.domain.model.BenchmarkDirection
import com.example.domain.model.BenchmarkLiveResult
import com.example.domain.model.BenchmarkProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.math.abs

/**
 * Local-network-only benchmark engine.
 * Supports:
 * 1. Native iperf3 wire protocol (compatible with standard `iperf3 -s` servers on TCP & UDP).
 * 2. Built-in Peer LAN TCP/UDP server & client for direct phone-to-phone testing without a PC.
 *
 * Strictly manually initiated against user-authorized local endpoints.
 */
class LanBenchmarkEngine {

    private val _liveResult = MutableStateFlow(BenchmarkLiveResult())
    val liveResult: StateFlow<BenchmarkLiveResult> = _liveResult.asStateFlow()

    private val _peerServerRunning = MutableStateFlow(false)
    val peerServerRunning: StateFlow<Boolean> = _peerServerRunning.asStateFlow()

    private var peerServerJob: Job? = null
    private var tcpServerSocket: ServerSocket? = null
    private var udpServerSocket: DatagramSocket? = null

    companion object {
        // iperf3 control channel state constants (iperf3 protocol specification)
        private const val IPERF_TEST_START: Byte = 1
        private const val IPERF_TEST_RUNNING: Byte = 2
        private const val IPERF_TEST_END: Byte = 4
        private const val IPERF_PARAM_EXCHANGE: Byte = 9
        private const val IPERF_CREATE_STREAMS: Byte = 10
        private const val IPERF_SERVER_TERMINATE: Byte = 11
        private const val IPERF_EXCHANGE_RESULTS: Byte = 13
        private const val IPERF_DISPLAY_RESULTS: Byte = 14
        private const val IPERF_DONE: Byte = 16
        private const val IPERF_ACCESS_DENIED: Byte = -1
        private const val IPERF_SERVER_ERROR: Byte = -2

        const val DEFAULT_IPERF3_PORT = 5201
        const val DEFAULT_PEER_PORT = 5209
        private const val PEER_MAGIC_UPLOAD: Byte = 0x55 // 'U'
        private const val PEER_MAGIC_DOWNLOAD: Byte = 0x44 // 'D'
    }

    fun resetResult() {
        _liveResult.value = BenchmarkLiveResult()
    }

    suspend fun runBenchmark(
        host: String,
        port: Int,
        protocol: BenchmarkProtocol,
        direction: BenchmarkDirection,
        durationSeconds: Int
    ): BenchmarkLiveResult = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        val safeDuration = durationSeconds.coerceIn(2, 60)

        if (cleanHost.isEmpty() || port !in 1..65535) {
            val err = BenchmarkLiveResult(
                isRunning = false,
                errorMessage = "IP ou porta inválida."
            )
            _liveResult.value = err
            return@withContext err
        }

        _liveResult.value = BenchmarkLiveResult(
            isRunning = true,
            statusMessage = "Conectando a $cleanHost:$port (${protocol.label})…",
            progressFraction = 0.05f
        )

        try {
            when (protocol) {
                BenchmarkProtocol.IPERF3_TCP -> runIperf3Flow(cleanHost, port, isUdp = false, direction, safeDuration)
                BenchmarkProtocol.IPERF3_UDP -> runIperf3Flow(cleanHost, port, isUdp = true, direction, safeDuration)
                BenchmarkProtocol.PEER_TCP -> runPeerTcpFlow(cleanHost, port, direction, safeDuration)
                BenchmarkProtocol.PEER_UDP -> runPeerUdpFlow(cleanHost, port, direction, safeDuration)
            }
        } catch (ce: CancellationException) {
            val cancelled = _liveResult.value.copy(isRunning = false, statusMessage = "Cancelado")
            _liveResult.value = cancelled
            throw ce
        } catch (e: Exception) {
            val failed = BenchmarkLiveResult(
                isRunning = false,
                statusMessage = "Falha no teste",
                errorMessage = e.message ?: e.javaClass.simpleName
            )
            _liveResult.value = failed
            failed
        }
    }

    private suspend fun runIperf3Flow(
        host: String,
        port: Int,
        isUdp: Boolean,
        direction: BenchmarkDirection,
        durationSec: Int
    ): BenchmarkLiveResult {
        return when (direction) {
            BenchmarkDirection.UPLOAD -> {
                val up = runSingleIperf3Test(host, port, isUdp, reverse = false, durationSec, 0f, 1f)
                val final = up.copy(isRunning = false, progressFraction = 1f, statusMessage = "Concluído (iperf3)")
                _liveResult.value = final
                final
            }
            BenchmarkDirection.DOWNLOAD -> {
                val down = runSingleIperf3Test(host, port, isUdp, reverse = true, durationSec, 0f, 1f)
                val final = down.copy(isRunning = false, progressFraction = 1f, statusMessage = "Concluído (iperf3)")
                _liveResult.value = final
                final
            }
            BenchmarkDirection.BIDIRECTIONAL -> {
                val halfDur = (durationSec / 2).coerceAtLeast(2)
                val up = runSingleIperf3Test(host, port, isUdp, reverse = false, halfDur, 0f, 0.5f)
                val down = runSingleIperf3Test(host, port, isUdp, reverse = true, halfDur, 0.5f, 1f)
                val combined = BenchmarkLiveResult(
                    isRunning = false,
                    statusMessage = "Concluído (iperf3 bidirecional)",
                    progressFraction = 1f,
                    uploadMbps = up.uploadMbps,
                    downloadMbps = down.downloadMbps,
                    jitterMs = down.jitterMs ?: up.jitterMs,
                    packetLossPercent = down.packetLossPercent ?: up.packetLossPercent,
                    bytesTransferred = up.bytesTransferred + down.bytesTransferred
                )
                _liveResult.value = combined
                combined
            }
        }
    }

    /**
     * Implements standard iperf3 client state machine (control TCP + data TCP/UDP stream).
     */
    private fun runSingleIperf3Test(
        host: String,
        port: Int,
        isUdp: Boolean,
        reverse: Boolean,
        durationSec: Int,
        progressStart: Float,
        progressEnd: Float
    ): BenchmarkLiveResult {
        val cookieStr = UUID.randomUUID().toString().replace("-", "") + "0000" // 36 chars
        val cookieBytes = ByteArray(37).apply {
            System.arraycopy(cookieStr.toByteArray(Charsets.US_ASCII), 0, this, 0, 36)
            this[36] = 0
        }

        var dataTcp: Socket? = null
        var dataUdp: DatagramSocket? = null
        var measuredMbps = 0.0
        var totalBytes = 0L
        var jitterMs: Double? = null
        var lossPercent: Double? = null

        Socket().use { ctrl ->
            ctrl.connect(InetSocketAddress(host, port), 5000)
            ctrl.soTimeout = 10_000
            val ctrlIn = DataInputStream(ctrl.getInputStream())
            val ctrlOut = DataOutputStream(ctrl.getOutputStream())

            // Step 1: Send 37-byte cookie
            ctrlOut.write(cookieBytes)
            ctrlOut.flush()

            var done = false
            while (!done) {
                val state = ctrlIn.readByte()
                when (state) {
                    IPERF_PARAM_EXCHANGE -> {
                        val params = JSONObject().apply {
                            if (isUdp) {
                                put("udp", true)
                                put("len", 1400)
                                put("bandwidth", 50_000_000L) // 50 Mbps UDP target
                            } else {
                                put("tcp", true)
                                put("len", 65536)
                            }
                            put("omit", 0)
                            put("time", durationSec)
                            put("parallel", 1)
                            if (reverse) put("reverse", true)
                            put("client_version", "3.14")
                        }.toString().toByteArray(Charsets.UTF_8)

                        ctrlOut.writeInt(params.size)
                        ctrlOut.write(params)
                        ctrlOut.flush()
                    }

                    IPERF_CREATE_STREAMS -> {
                        if (isUdp) {
                            val udp = DatagramSocket()
                            udp.connect(InetAddress.getByName(host), port)
                            udp.soTimeout = 1500
                            // iperf3 UDP stream handshake: send 4-byte connect packet (0x39383736)
                            val initBuf = ByteBuffer.allocate(4).putInt(0x36373839).array()
                            udp.send(DatagramPacket(initBuf, initBuf.size))
                            val ack = ByteArray(4)
                            runCatching { udp.receive(DatagramPacket(ack, ack.size)) }
                            dataUdp = udp
                        } else {
                            val sock = Socket()
                            sock.connect(InetSocketAddress(host, port), 5000)
                            sock.tcpNoDelay = true
                            sock.soTimeout = 3000
                            sock.getOutputStream().write(cookieBytes)
                            sock.getOutputStream().flush()
                            dataTcp = sock
                        }
                    }

                    IPERF_TEST_START -> {
                        _liveResult.value = _liveResult.value.copy(
                            statusMessage = if (reverse) "Recebendo dados (Download)…" else "Enviando dados (Upload)…"
                        )
                    }

                    IPERF_TEST_RUNNING -> {
                        val endAtNs = System.nanoTime() + durationSec * 1_000_000_000L
                        val startNs = System.nanoTime()
                        val buf = ByteArray(if (isUdp) 1400 else 65536)
                        var seq = 1L
                        var prevTransitMs: Double? = null
                        var jitterAccum = 0.0
                        var packetsRecv = 0L
                        var maxSeqSeen = 0L

                        if (!isUdp && dataTcp != null) {
                            val sock = dataTcp!!
                            if (reverse) {
                                val input = sock.getInputStream()
                                while (System.nanoTime() < endAtNs) {
                                    val n = runCatching { input.read(buf) }.getOrDefault(-1)
                                    if (n <= 0) break
                                    totalBytes += n
                                    updateTransferProgress(startNs, durationSec, totalBytes, reverse, progressStart, progressEnd)
                                }
                            } else {
                                val output = sock.getOutputStream()
                                while (System.nanoTime() < endAtNs) {
                                    output.write(buf)
                                    totalBytes += buf.size
                                    updateTransferProgress(startNs, durationSec, totalBytes, reverse, progressStart, progressEnd)
                                }
                                output.flush()
                            }
                        } else if (isUdp && dataUdp != null) {
                            val udp = dataUdp!!
                            if (reverse) {
                                val pkt = DatagramPacket(buf, buf.size)
                                while (System.nanoTime() < endAtNs) {
                                    val ok = runCatching { udp.receive(pkt); true }.getOrDefault(false)
                                    if (!ok) continue
                                    totalBytes += pkt.length
                                    packetsRecv++
                                    if (pkt.length >= 12) {
                                        val bb = ByteBuffer.wrap(pkt.data, 0, 12)
                                        val sec = bb.int.toLong()
                                        val usec = bb.int.toLong()
                                        val pSeq = bb.int.toLong() and 0xFFFFFFFFL
                                        if (pSeq > maxSeqSeen) maxSeqSeen = pSeq
                                        val sendTimeMs = sec * 1000.0 + usec / 1000.0
                                        val arrivalMs = System.currentTimeMillis().toDouble()
                                        val transit = arrivalMs - sendTimeMs
                                        prevTransitMs?.let { prev ->
                                            jitterAccum += (abs(transit - prev) - jitterAccum) / 16.0
                                        }
                                        prevTransitMs = transit
                                    }
                                    updateTransferProgress(startNs, durationSec, totalBytes, reverse, progressStart, progressEnd)
                                }
                                jitterMs = WifiChannelMath.roundOneDecimal(jitterAccum)
                                if (maxSeqSeen > 0) {
                                    val lost = (maxSeqSeen - packetsRecv).coerceAtLeast(0)
                                    lossPercent = WifiChannelMath.roundOneDecimal((lost.toDouble() / maxSeqSeen.toDouble()) * 100.0)
                                }
                            } else {
                                while (System.nanoTime() < endAtNs) {
                                    val nowMs = System.currentTimeMillis()
                                    val bb = ByteBuffer.wrap(buf, 0, 12)
                                    bb.putInt((nowMs / 1000L).toInt())
                                    bb.putInt(((nowMs % 1000L) * 1000L).toInt())
                                    bb.putInt(seq.toInt())
                                    seq++
                                    udp.send(DatagramPacket(buf, buf.size))
                                    totalBytes += buf.size
                                    updateTransferProgress(startNs, durationSec, totalBytes, reverse, progressStart, progressEnd)
                                }
                            }
                        }

                        val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                        measuredMbps = WifiChannelMath.roundOneDecimal((totalBytes * 8.0) / (elapsedSec * 1_000_000.0))

                        // Signal server TEST_END
                        ctrlOut.writeByte(IPERF_TEST_END.toInt())
                        ctrlOut.flush()
                    }

                    IPERF_EXCHANGE_RESULTS -> {
                        val clientStats = JSONObject().apply {
                            put("cpu_util_total", 0.0)
                            put("cpu_util_user", 0.0)
                            put("cpu_util_system", 0.0)
                            put("sender_has_retransmits", 0)
                            put("streams", org.json.JSONArray().put(JSONObject().apply {
                                put("id", 1)
                                put("bytes", totalBytes)
                                put("retransmits", 0)
                                put("jitter", jitterMs ?: 0.0)
                                put("errors", 0)
                                put("packets", 0)
                            }))
                        }.toString().toByteArray(Charsets.UTF_8)

                        ctrlOut.writeInt(clientStats.size)
                        ctrlOut.write(clientStats)
                        ctrlOut.flush()

                        // Read server stats JSON (contains authoritative UDP jitter/loss on upload)
                        val serverLen = ctrlIn.readInt()
                        if (serverLen in 1..262144) {
                            val serverBytes = ByteArray(serverLen)
                            ctrlIn.readFully(serverBytes)
                            runCatching {
                                val json = JSONObject(String(serverBytes, Charsets.UTF_8))
                                val streams = json.optJSONArray("streams")
                                if (streams != null && streams.length() > 0) {
                                    val st = streams.getJSONObject(0)
                                    val srvJitter = st.optDouble("jitter", Double.NaN)
                                    val srvErrors = st.optLong("errors", -1L)
                                    val srvPackets = st.optLong("packets", -1L)
                                    if (!srvJitter.isNaN() && isUdp && !reverse) {
                                        jitterMs = WifiChannelMath.roundOneDecimal(srvJitter)
                                    }
                                    if (srvPackets > 0 && srvErrors >= 0 && isUdp && !reverse) {
                                        lossPercent = WifiChannelMath.roundOneDecimal((srvErrors.toDouble() / srvPackets.toDouble()) * 100.0)
                                    }
                                }
                            }
                        }
                    }

                    IPERF_DISPLAY_RESULTS -> {
                        ctrlOut.writeByte(IPERF_DONE.toInt())
                        ctrlOut.flush()
                        done = true
                    }

                    IPERF_DONE, IPERF_SERVER_TERMINATE -> done = true
                    IPERF_ACCESS_DENIED -> throw IllegalStateException("Servidor iperf3 ocupado (outro teste em andamento).")
                    IPERF_SERVER_ERROR -> throw IllegalStateException("Servidor iperf3 reportou erro interno.")
                    else -> {
                        // Unknown intermediate state; stop cleanly
                        done = true
                    }
                }
            }
        }

        runCatching { dataTcp?.close() }
        runCatching { dataUdp?.close() }

        return BenchmarkLiveResult(
            isRunning = true,
            progressFraction = progressEnd,
            uploadMbps = if (!reverse) measuredMbps else _liveResult.value.uploadMbps,
            downloadMbps = if (reverse) measuredMbps else _liveResult.value.downloadMbps,
            jitterMs = jitterMs,
            packetLossPercent = lossPercent,
            bytesTransferred = totalBytes
        )
    }

    private fun updateTransferProgress(
        startNs: Long,
        durationSec: Int,
        bytes: Long,
        reverse: Boolean,
        pStart: Float,
        pEnd: Float
    ) {
        val elapsedSec = (System.nanoTime() - startNs) / 1_000_000_000.0
        val frac = (elapsedSec / durationSec).toFloat().coerceIn(0f, 1f)
        val overall = pStart + (pEnd - pStart) * frac
        val mbps = if (elapsedSec > 0.1) WifiChannelMath.roundOneDecimal((bytes * 8.0) / (elapsedSec * 1_000_000.0)) else 0.0
        val prev = _liveResult.value
        if (abs(overall - prev.progressFraction) >= 0.03f) {
            _liveResult.value = prev.copy(
                progressFraction = overall,
                uploadMbps = if (!reverse) mbps else prev.uploadMbps,
                downloadMbps = if (reverse) mbps else prev.downloadMbps,
                bytesTransferred = bytes
            )
        }
    }

    // --- Built-in Local Peer TCP/UDP Client ---

    private fun runPeerTcpFlow(
        host: String,
        port: Int,
        direction: BenchmarkDirection,
        durationSec: Int
    ): BenchmarkLiveResult {
        var upMbps: Double? = null
        var downMbps: Double? = null
        var totalBytes = 0L

        if (direction == BenchmarkDirection.UPLOAD || direction == BenchmarkDirection.BIDIRECTIONAL) {
            val dur = if (direction == BenchmarkDirection.BIDIRECTIONAL) (durationSec / 2).coerceAtLeast(2) else durationSec
            val (mbps, bytes) = runPeerTcpSingle(host, port, upload = true, dur, 0f, if (direction == BenchmarkDirection.BIDIRECTIONAL) 0.5f else 1f)
            upMbps = mbps
            totalBytes += bytes
        }
        if (direction == BenchmarkDirection.DOWNLOAD || direction == BenchmarkDirection.BIDIRECTIONAL) {
            val dur = if (direction == BenchmarkDirection.BIDIRECTIONAL) (durationSec / 2).coerceAtLeast(2) else durationSec
            val (mbps, bytes) = runPeerTcpSingle(host, port, upload = false, dur, if (direction == BenchmarkDirection.BIDIRECTIONAL) 0.5f else 0f, 1f)
            downMbps = mbps
            totalBytes += bytes
        }

        val final = BenchmarkLiveResult(
            isRunning = false,
            statusMessage = "Concluído (Peer LAN TCP)",
            progressFraction = 1f,
            uploadMbps = upMbps,
            downloadMbps = downMbps,
            bytesTransferred = totalBytes
        )
        _liveResult.value = final
        return final
    }

    private fun runPeerTcpSingle(
        host: String,
        port: Int,
        upload: Boolean,
        durationSec: Int,
        pStart: Float,
        pEnd: Float
    ): Pair<Double, Long> {
        var bytes = 0L
        val startNs = System.nanoTime()
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 5000)
            socket.soTimeout = 3000
            socket.tcpNoDelay = true
            val out = DataOutputStream(socket.getOutputStream())
            val inp = DataInputStream(socket.getInputStream())

            out.writeByte(if (upload) PEER_MAGIC_UPLOAD.toInt() else PEER_MAGIC_DOWNLOAD.toInt())
            out.writeInt(durationSec)
            out.flush()

            val buf = ByteArray(65536)
            val endNs = System.nanoTime() + durationSec * 1_000_000_000L
            if (upload) {
                while (System.nanoTime() < endNs) {
                    out.write(buf)
                    bytes += buf.size
                    updateTransferProgress(startNs, durationSec, bytes, false, pStart, pEnd)
                }
                out.flush()
            } else {
                while (System.nanoTime() < endNs) {
                    val n = runCatching { inp.read(buf) }.getOrDefault(-1)
                    if (n <= 0) break
                    bytes += n
                    updateTransferProgress(startNs, durationSec, bytes, true, pStart, pEnd)
                }
            }
        }
        val elapsed = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
        val mbps = WifiChannelMath.roundOneDecimal((bytes * 8.0) / (elapsed * 1_000_000.0))
        return mbps to bytes
    }

    private fun runPeerUdpFlow(
        host: String,
        port: Int,
        direction: BenchmarkDirection,
        durationSec: Int
    ): BenchmarkLiveResult {
        val address = InetAddress.getByName(host)
        val startNs = System.nanoTime()
        val endNs = startNs + durationSec * 1_000_000_000L
        var sentCount = 0L
        var recvCount = 0L
        var bytes = 0L
        var prevTransitMs: Double? = null
        var jitterAccum = 0.0

        DatagramSocket().use { sock ->
            sock.soTimeout = 300
            val payload = ByteArray(1200)
            val recvBuf = ByteArray(1200)
            val recvPkt = DatagramPacket(recvBuf, recvBuf.size)

            while (System.nanoTime() < endNs) {
                val bb = ByteBuffer.wrap(payload, 0, 16)
                bb.putLong(sentCount)
                bb.putLong(System.nanoTime())
                sock.send(DatagramPacket(payload, payload.size, address, port))
                sentCount++
                bytes += payload.size

                // Attempt non-blocking echo receive to compute real UDP jitter & loss
                val got = runCatching { sock.receive(recvPkt); true }.getOrDefault(false)
                if (got && recvPkt.length >= 16) {
                    recvCount++
                    val rbb = ByteBuffer.wrap(recvPkt.data, 0, 16)
                    rbb.long // seq
                    val origNs = rbb.long
                    val rttMs = (System.nanoTime() - origNs) / 1_000_000.0
                    prevTransitMs?.let { prev ->
                        jitterAccum += (abs(rttMs - prev) - jitterAccum) / 16.0
                    }
                    prevTransitMs = rttMs
                }
                updateTransferProgress(startNs, durationSec, bytes, direction == BenchmarkDirection.DOWNLOAD, 0f, 1f)
            }
        }

        val elapsed = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
        val mbps = WifiChannelMath.roundOneDecimal((bytes * 8.0) / (elapsed * 1_000_000.0))
        val loss = if (sentCount > 0) WifiChannelMath.roundOneDecimal(((sentCount - recvCount).coerceAtLeast(0).toDouble() / sentCount) * 100.0) else 0.0
        val final = BenchmarkLiveResult(
            isRunning = false,
            statusMessage = "Concluído (Peer LAN UDP)",
            progressFraction = 1f,
            uploadMbps = if (direction != BenchmarkDirection.DOWNLOAD) mbps else null,
            downloadMbps = if (direction != BenchmarkDirection.UPLOAD) mbps else null,
            jitterMs = if (recvCount >= 2) WifiChannelMath.roundOneDecimal(jitterAccum) else null,
            packetLossPercent = loss,
            bytesTransferred = bytes
        )
        _liveResult.value = final
        return final
    }

    // --- Built-in Local Peer LAN Server (Manually Toggled) ---

    fun startPeerServer(scope: CoroutineScope, port: Int = DEFAULT_PEER_PORT) {
        if (_peerServerRunning.value) return
        _peerServerRunning.value = true
        peerServerJob = scope.launch(Dispatchers.IO) {
            val tcpJob = launch {
                runCatching {
                    val srv = ServerSocket(port)
                    tcpServerSocket = srv
                    while (isActive && !srv.isClosed) {
                        val client = srv.accept()
                        launch { handlePeerTcpClient(client) }
                    }
                }
            }
            val udpJob = launch {
                runCatching {
                    val udp = DatagramSocket(port)
                    udpServerSocket = udp
                    val buf = ByteArray(1500)
                    val pkt = DatagramPacket(buf, buf.size)
                    while (isActive && !udp.isClosed) {
                        udp.receive(pkt)
                        // Echo packet back for RTT/jitter/loss measurement
                        val echo = DatagramPacket(pkt.data, pkt.length, pkt.address, pkt.port)
                        udp.send(echo)
                    }
                }
            }
            tcpJob.join()
            udpJob.join()
        }
    }

    private fun handlePeerTcpClient(client: Socket) {
        client.use { s ->
            s.soTimeout = 5000
            val inp = DataInputStream(s.getInputStream())
            val out = DataOutputStream(s.getOutputStream())
            val mode = inp.readByte()
            val durationSec = inp.readInt().coerceIn(1, 60)
            val buf = ByteArray(65536)
            if (mode == PEER_MAGIC_UPLOAD) {
                while (inp.read(buf) > 0) {
                    // sink bytes cleanly
                }
            } else if (mode == PEER_MAGIC_DOWNLOAD) {
                val endNs = System.nanoTime() + durationSec * 1_000_000_000L
                while (System.nanoTime() < endNs) {
                    out.write(buf)
                }
                out.flush()
            }
        }
    }

    fun stopPeerServer() {
        _peerServerRunning.value = false
        runCatching { tcpServerSocket?.close() }
        runCatching { udpServerSocket?.close() }
        tcpServerSocket = null
        udpServerSocket = null
        peerServerJob?.cancel()
        peerServerJob = null
    }
}
