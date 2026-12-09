package com.nova.productivity

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Consent-based, DNS-only ad/tracker filtering.
 *
 * Only packets routed to the synthetic DNS server are captured. Normal app traffic
 * continues on the device's normal network route. This is not a full-tunnel VPN.
 */
object AdBlockVpnState {
    @Volatile
    var running: Boolean = false
        private set

    @Volatile
    var lastError: String? = null
        private set

    private val listeners = CopyOnWriteArraySet<(Boolean) -> Unit>()

    fun subscribe(listener: (Boolean) -> Unit) {
        listeners.add(listener)
        listener(running)
    }

    fun unsubscribe(listener: (Boolean) -> Unit) {
        listeners.remove(listener)
    }

    fun setRunning(value: Boolean) {
        running = value
        if (value) lastError = null
        listeners.forEach { listener -> runCatching { listener(value) } }
    }

    fun setError(message: String?) {
        lastError = message
    }
}

class NovaDnsVpnService : VpnService() {
    companion object {
        const val ACTION_START = "com.nova.productivity.action.START_DNS_BLOCKER"
        const val ACTION_STOP = "com.nova.productivity.action.STOP_DNS_BLOCKER"

        private const val CHANNEL_ID = "nova_dns_ad_blocker"
        private const val NOTIFICATION_ID = 9107
        private const val VPN_ADDRESS = "10.111.222.1"
        private const val DNS_ADDRESS = "10.111.222.2"
        private const val UPSTREAM_DNS = "1.1.1.1"
        private const val DNS_PORT = 53
        private const val MAX_DNS_PACKET = 4096
    }

    private val active = AtomicBoolean(false)
    @Volatile private var tunnel: ParcelFileDescriptor? = null
    @Volatile private var tunnelThread: Thread? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (active.get()) return START_NOT_STICKY

        try {
            val descriptor = Builder()
                .setSession("NOVA DNS Ad Blocker")
                .setMtu(1500)
                .addAddress(VPN_ADDRESS, 32)
                .addDnsServer(DNS_ADDRESS)
                // Capture DNS requests only. Do not add a default route: normal
                // app traffic must continue over the phone's regular connection.
                .addRoute(DNS_ADDRESS, 32)
                .establish() ?: throw IOException("Android did not establish the VPN interface.")

            tunnel = descriptor
            startAsForeground()
            active.set(true)
            AdBlockVpnState.setRunning(true)
            AdBlockVpnState.setError(null)

            tunnelThread = Thread({ runTunnel(descriptor) }, "NOVA-DNS-Tunnel").apply {
                isDaemon = true
                start()
            }
        } catch (error: Exception) {
            AdBlockVpnState.setRunning(false)
            AdBlockVpnState.setError(error.message ?: "Could not start DNS protection.")
            runCatching { tunnel?.close() }
            tunnel = null
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("NOVA DNS protection is active")
            .setContentText("Filtering ad and tracker domains. Tap NOVA to manage protection.")
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            // An established, user-approved VPN is an eligible system-exempted use case.
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun runTunnel(descriptor: ParcelFileDescriptor) {
        val input = FileInputStream(descriptor.fileDescriptor)
        val output = FileOutputStream(descriptor.fileDescriptor)
        val buffer = ByteArray(32767)

        try {
            while (active.get()) {
                val length = input.read(buffer)
                if (length <= 0) continue

                val responsePacket = processPacket(buffer, length) ?: continue
                output.write(responsePacket)
                output.flush()
            }
        } catch (_: IOException) {
            // Closing the descriptor is the normal way to stop the blocking read.
        } catch (_: Exception) {
            if (active.get()) {
                AdBlockVpnState.setError("DNS filtering stopped after a packet-processing error.")
            }
        } finally {
            runCatching { input.close() }
            runCatching { output.close() }
        }
    }

    private fun processPacket(packet: ByteArray, length: Int): ByteArray? {
        if (length < 28) return null
        if ((packet[0].toInt() and 0xF0) != 0x40) return null

        val ipHeaderLength = (packet[0].toInt() and 0x0F) * 4
        if (ipHeaderLength < 20 || length < ipHeaderLength + 8) return null
        if ((packet[9].toInt() and 0xFF) != 17) return null // UDP only.

        val destination = packet.copyOfRange(16, 20)
        if (!destination.contentEquals(DNS_ADDRESS_BYTES)) return null

        val udpOffset = ipHeaderLength
        val sourcePort = readU16(packet, udpOffset)
        val destinationPort = readU16(packet, udpOffset + 2)
        val udpLength = readU16(packet, udpOffset + 4)
        if (destinationPort != DNS_PORT || udpLength < 8) return null
        if (udpOffset + udpLength > length) return null

        val dnsOffset = udpOffset + 8
        val dnsLength = udpLength - 8
        if (dnsLength < 12 || dnsLength > MAX_DNS_PACKET) return null

        val query = packet.copyOfRange(dnsOffset, dnsOffset + dnsLength)
        val question = parseQuestion(query) ?: return null

        val dnsResponse = if (NovaBlocklist.isBlocked(question.host)) {
            NovaBlocklist.recordBlocked(applicationContext)
            makeDnsErrorResponse(query, question.endOffset, 3) // NXDOMAIN
        } else {
            forwardDns(query) ?: makeDnsErrorResponse(query, question.endOffset, 2) // SERVFAIL
        }
        // Keep each UDP response below the tunnel MTU. Very large DNS answers
        // receive SERVFAIL instead of a malformed, partially copied DNS message.
        val safeResponse = if (dnsResponse.size > 1400) {
            makeDnsErrorResponse(query, question.endOffset, 2)
        } else {
            dnsResponse
        }

        val clientAddress = packet.copyOfRange(12, 16)
        return buildIpv4UdpResponse(
            sourceAddress = DNS_ADDRESS_BYTES,
            destinationAddress = clientAddress,
            sourcePort = DNS_PORT,
            destinationPort = sourcePort,
            payload = safeResponse
        )
    }

    private fun forwardDns(query: ByteArray): ByteArray? {
        return try {
            DatagramSocket().use { socket ->
                if (!protect(socket)) return null
                socket.soTimeout = 4000
                socket.connect(InetSocketAddress(InetAddress.getByName(UPSTREAM_DNS), DNS_PORT))
                socket.send(DatagramPacket(query, query.size))
                val buffer = ByteArray(MAX_DNS_PACKET)
                val reply = DatagramPacket(buffer, buffer.size)
                socket.receive(reply)
                buffer.copyOf(reply.length)
            }
        } catch (_: Exception) {
            null
        }
    }

    private data class DnsQuestion(val host: String, val endOffset: Int)

    private fun parseQuestion(query: ByteArray): DnsQuestion? {
        if (query.size < 17 || readU16(query, 4) != 1) return null

        var offset = 12
        val labels = ArrayList<String>()
        while (offset < query.size) {
            val labelLength = query[offset].toInt() and 0xFF
            offset++
            if (labelLength == 0) break
            // A question name should not use compression pointers.
            if ((labelLength and 0xC0) != 0 || labelLength > 63) return null
            if (offset + labelLength > query.size) return null
            labels.add(String(query, offset, labelLength, Charsets.US_ASCII))
            offset += labelLength
        }

        if (labels.isEmpty() || offset + 4 > query.size) return null
        val host = labels.joinToString(".").trimEnd('.').lowercase()
        if (host.isBlank()) return null
        return DnsQuestion(host, offset + 4)
    }

    private fun makeDnsErrorResponse(query: ByteArray, questionEnd: Int, responseCode: Int): ByteArray {
        val safeEnd = questionEnd.coerceIn(12, query.size)
        val response = query.copyOf(safeEnd)
        val queryFlags = readU16(query, 2)
        // Preserve opcode, recursion-desired and checking-disabled; set QR + RA + RCODE.
        val responseFlags = (queryFlags and 0x7910) or 0x8080 or (responseCode and 0x0F)
        writeU16(response, 2, responseFlags)
        writeU16(response, 4, 1) // QDCOUNT
        writeU16(response, 6, 0) // ANCOUNT
        writeU16(response, 8, 0) // NSCOUNT
        writeU16(response, 10, 0) // ARCOUNT
        return response
    }

    private fun buildIpv4UdpResponse(
        sourceAddress: ByteArray,
        destinationAddress: ByteArray,
        sourcePort: Int,
        destinationPort: Int,
        payload: ByteArray
    ): ByteArray {
        val dnsPayload = payload
        val packet = ByteArray(20 + 8 + dnsPayload.size)

        packet[0] = 0x45
        packet[1] = 0
        writeU16(packet, 2, packet.size)
        writeU16(packet, 4, 0)
        writeU16(packet, 6, 0x4000)
        packet[8] = 64
        packet[9] = 17
        packet[10] = 0
        packet[11] = 0
        System.arraycopy(sourceAddress, 0, packet, 12, 4)
        System.arraycopy(destinationAddress, 0, packet, 16, 4)
        writeU16(packet, 10, internetChecksum(packet, 0, 20))

        val udpOffset = 20
        writeU16(packet, udpOffset, sourcePort)
        writeU16(packet, udpOffset + 2, destinationPort)
        writeU16(packet, udpOffset + 4, 8 + dnsPayload.size)
        writeU16(packet, udpOffset + 6, 0) // Optional checksum for IPv4 UDP.
        System.arraycopy(dnsPayload, 0, packet, udpOffset + 8, dnsPayload.size)
        return packet
    }

    private fun readU16(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
    }

    private fun writeU16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }

    private fun internetChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var index = offset
        val end = offset + length
        while (index + 1 < end) {
            sum += ((data[index].toInt() and 0xFF) shl 8) or (data[index + 1].toInt() and 0xFF)
            index += 2
        }
        if (index < end) sum += (data[index].toInt() and 0xFF) shl 8
        while ((sum ushr 16) != 0L) sum = (sum and 0xFFFFL) + (sum ushr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun stopTunnel() {
        active.set(false)
        runCatching { tunnel?.close() }
        tunnel = null
        tunnelThread?.interrupt()
        tunnelThread = null
        AdBlockVpnState.setRunning(false)
    }

    override fun onRevoke() {
        stopTunnel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "NOVA DNS protection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when NOVA's optional DNS ad blocker is active."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private val DNS_ADDRESS_BYTES: ByteArray
        get() = byteArrayOf(10, 111, -34, 2)
}
