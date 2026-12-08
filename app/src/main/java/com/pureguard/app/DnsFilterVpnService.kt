package com.pureguard.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** MVP: intercepts DNS packets routed to the VPN's private DNS address and forwards allowed queries. */
class DnsFilterVpnService : VpnService() {
    private var tunnel: ParcelFileDescriptor? = null
    private val active = AtomicBoolean(false)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, notification())
        if (active.compareAndSet(false, true)) startTunnel()
        isRunning = true
        return START_STICKY
    }

    private fun startTunnel() {
        thread(name = "PureGuard-DNS-VPN") {
            try {
                val builder = Builder()
                    .setSession("PureGuard DNS Filter")
                    .setMtu(1500)
                    .addAddress(VPN_ADDRESS, 32)
                    .addDnsServer(VPN_DNS)
                    .addRoute(VPN_DNS, 32)
                tunnel = builder.establish()
                val fd = tunnel?.fileDescriptor ?: return@thread
                val input = FileInputStream(fd)
                val output = FileOutputStream(fd)
                val packetBuffer = ByteArray(32767)
                while (active.get()) {
                    val length = input.read(packetBuffer)
                    if (length <= 0) continue
                    val packet = packetBuffer.copyOf(length)
                    val parsed = parseDnsIpv4(packet) ?: continue
                    val domain = readQuestionName(parsed.dns, parsed.dnsLength) ?: continue
                    val response = if (DomainStore.isBlocked(this, domain)) {
                        recordBlocked(domain)
                        makeDnsResponse(parsed.dns, parsed.dnsLength, blocked = true)
                    } else {
                        forwardDns(parsed.dns, parsed.dnsLength)
                    }
                    val responsePacket = buildIpv4UdpResponse(packet, parsed, response)
                    output.write(responsePacket)
                }
            } catch (_: Exception) {
                // Service may be stopped by Android or VPN permission revoked.
            } finally {
                active.set(false)
                isRunning = false
                try { tunnel?.close() } catch (_: Exception) {}
                tunnel = null
            }
        }
    }


    private fun recordBlocked(domain: String) {
        val prefs = getSharedPreferences("pureguard_stats", MODE_PRIVATE)
        prefs.edit().putLong("blocked_total", prefs.getLong("blocked_total", 0L) + 1L)
            .putString("last_blocked_domain", domain).putLong("last_blocked_at", System.currentTimeMillis()).apply()
    }

    private fun forwardDns(query: ByteArray, length: Int): ByteArray {
        val upstreams = listOf("1.1.1.1", "8.8.8.8")
        for (upstream in upstreams) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket()
                protect(socket)
                socket.soTimeout = 4000
                val server = InetAddress.getByName(upstream)
                socket.send(DatagramPacket(query, length, server, 53))
                val buffer = ByteArray(4096)
                val response = DatagramPacket(buffer, buffer.size)
                socket.receive(response)
                if (response.length >= 12) return buffer.copyOf(response.length)
            } catch (_: Exception) {
                // Try the next resolver before returning a DNS failure.
            } finally {
                socket?.close()
            }
        }
        // Do not falsely classify every website as blocked if upstream DNS is unavailable.
        return makeDnsServFail(query, length)
    }

    private fun makeDnsServFail(query: ByteArray, length: Int): ByteArray {
        val response = query.copyOf(length)
        if (length >= 12) {
            response[2] = 0x81.toByte() // QR + preserve RD
            response[3] = 0x82.toByte() // SERVFAIL (rcode 2)
            response[6] = 0; response[7] = 0
            response[8] = 0; response[9] = 0
            response[10] = 0; response[11] = 0
        }
        return response
    }

    private fun notification(): Notification {
        val channelId = "pureguard_protection"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "PureGuard protection", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val launch = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("PureGuard is protecting DNS")
            .setContentText("Adult-domain filtering is active")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(launch)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        active.set(false)
        isRunning = false
        try { tunnel?.close() } catch (_: Exception) {}
        super.onDestroy()
    }

    private data class ParsedDns(val dns: ByteArray, val dnsLength: Int, val ipHeaderLength: Int, val sourcePort: Int, val destinationPort: Int, val sourceIp: ByteArray, val destinationIp: ByteArray)

    private fun parseDnsIpv4(packet: ByteArray): ParsedDns? {
        if (packet.size < 28) return null
        val version = (packet[0].toInt() ushr 4) and 0xF
        val ihl = (packet[0].toInt() and 0xF) * 4
        if (version != 4 || ihl < 20 || packet.size < ihl + 8 || packet[9].toInt() != 17) return null
        val sourcePort = u16(packet, ihl)
        val destPort = u16(packet, ihl + 2)
        if (destPort != 53) return null
        val udpLength = u16(packet, ihl + 4)
        val dnsLength = udpLength - 8
        if (dnsLength < 12 || packet.size < ihl + 8 + dnsLength) return null
        return ParsedDns(packet.copyOfRange(ihl + 8, ihl + 8 + dnsLength), dnsLength, ihl, sourcePort, destPort, packet.copyOfRange(12, 16), packet.copyOfRange(16, 20))
    }

    private fun readQuestionName(dns: ByteArray, length: Int): String? {
        if (length < 17) return null
        var i = 12
        val labels = mutableListOf<String>()
        while (i < length) {
            val size = dns[i].toInt() and 0xFF
            i++
            if (size == 0) break
            if (size > 63 || i + size > length) return null
            labels += String(dns, i, size, Charsets.US_ASCII)
            i += size
        }
        return labels.joinToString(".").lowercase().takeIf { it.contains('.') }
    }

    private fun makeDnsResponse(query: ByteArray, length: Int, blocked: Boolean): ByteArray {
        val response = query.copyOf(length)
        if (length >= 12) {
            response[2] = 0x81.toByte()
            response[3] = if (blocked) 0x83.toByte() else 0x80.toByte() // NXDOMAIN for blocked host
            response[6] = 0; response[7] = 0
            response[8] = 0; response[9] = 0
            response[10] = 0; response[11] = 0
        }
        return response
    }

    private fun buildIpv4UdpResponse(original: ByteArray, parsed: ParsedDns, dns: ByteArray): ByteArray {
        val ihl = parsed.ipHeaderLength
        val total = ihl + 8 + dns.size
        val out = ByteArray(total)
        System.arraycopy(original, 0, out, 0, ihl)
        out[2] = (total shr 8).toByte(); out[3] = total.toByte()
        out[8] = 64
        // swap IPv4 source and destination
        System.arraycopy(parsed.destinationIp, 0, out, 12, 4)
        System.arraycopy(parsed.sourceIp, 0, out, 16, 4)
        out[10] = 0; out[11] = 0
        put16(out, ihl, 53); put16(out, ihl + 2, parsed.sourcePort)
        put16(out, ihl + 4, 8 + dns.size); put16(out, ihl + 6, 0)
        System.arraycopy(dns, 0, out, ihl + 8, dns.size)
        put16(out, 10, checksum(out, 0, ihl))
        val pseudo = ByteArray(12 + 8 + dns.size)
        System.arraycopy(out, 12, pseudo, 0, 8)
        pseudo[9] = 17
        put16(pseudo, 10, 8 + dns.size)
        System.arraycopy(out, ihl, pseudo, 12, 8 + dns.size)
        put16(out, ihl + 6, checksum(pseudo, 0, pseudo.size))
        return out
    }

    private fun checksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        while (i + 1 < offset + length) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < offset + length) sum += (data[i].toInt() and 0xFF) shl 8
        while ((sum shr 16) != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun u16(data: ByteArray, offset: Int) = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
    private fun put16(data: ByteArray, offset: Int, value: Int) { data[offset] = (value shr 8).toByte(); data[offset + 1] = value.toByte() }

    companion object {
        @Volatile var isRunning: Boolean = false
            private set
        private const val NOTIFICATION_ID = 4107
        private const val VPN_ADDRESS = "10.77.0.2"
        private const val VPN_DNS = "10.77.0.1"
    }
}
