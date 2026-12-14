package cn.izis.izisbridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

class PhoneSetupDeviceTest {
    @Test fun localDiscoveryAcceptsTheCompanionReply() {
        val source = InetAddress.getByName("127.0.0.1") as Inet4Address
        // A /30 loopback fixture exercises discovery without using the desktop or real LAN.
        val target = InetAddress.getByName("127.0.0.3")
        DatagramSocket(InetSocketAddress(target, 8767)).use { companion ->
            companion.soTimeout = 3000
            val worker = thread(isDaemon = true) {
                val request = DatagramPacket(ByteArray(128), 128)
                repeat(2) {
                    companion.receive(request)
                    val nonce = String(request.data, 0, request.length, Charsets.US_ASCII)
                    if (nonce.startsWith("IZIS_DISCOVER_1 ")) {
                        val invalid = "invalid 8767".toByteArray(Charsets.US_ASCII)
                        companion.send(DatagramPacket(invalid, invalid.size, request.socketAddress))
                        val reply = "$nonce 8767".toByteArray(Charsets.US_ASCII)
                        companion.send(DatagramPacket(reply, reply.size, request.socketAddress))
                    }
                }
            }
            assertEquals(listOf("127.0.0.3"), DesktopConnection.discover(source, 30))
            worker.join(3500)
        }
    }

    @Test fun namedComputersAreDistinctAndLegacyRepliesDoNotOverwriteThem() {
        val source = InetAddress.getByName("127.0.0.1") as Inet4Address
        DatagramSocket(InetSocketAddress("127.0.0.3", 8767)).use { first ->
            DatagramSocket(InetSocketAddress("127.0.0.2", 8767)).use { second ->
                first.soTimeout = 3000
                val worker = thread(isDaemon = true) {
                    repeat(2) {
                        val packet = DatagramPacket(ByteArray(128), 128)
                        first.receive(packet)
                        val nonce = String(packet.data, 0, packet.length)
                        fun reply(socket: DatagramSocket, suffix: String) {
                            val data = "$nonce 8767$suffix".toByteArray()
                            socket.send(DatagramPacket(data, data.size, packet.socketAddress))
                        }
                        if (nonce.startsWith("IZIS_DISCOVER_2 ")) {
                            reply(first, " Office " + "a".repeat(64))
                            reply(second, " Home " + "b".repeat(64))
                        } else reply(first, "")
                    }
                }
                assertEquals(listOf(Computer("127.0.0.2", "Home", "b".repeat(64)),
                    Computer("127.0.0.3", "Office", "a".repeat(64))), DesktopConnection.computers(source, 30))
                worker.join(3500)
            }
        }
    }

    @Test fun opensSetupFormWithAndroidKeystoreCertificate() {
        val loopback = InetAddress.getByName("127.0.0.1") as Inet4Address
        val (serverTls, fingerprint, cleanup) = phoneSetupTls("127.0.0.1")
        try {
            val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
            val chinese = context.createConfigurationContext(android.content.res.Configuration(context.resources.configuration).apply {
                setLocale(java.util.Locale.forLanguageTag("zh-Hans"))
            })
            val computer = "ab".repeat(32)
            val synthetic = "kg_live_" + java.util.UUID.randomUUID()
            PhoneSetupServer(chinese::getString, serverTls, loopback, 8, mapOf("fingerprint" to computer),
                { provider, fields -> provider == "cloud" && fields["computer"] == computer &&
                    fields["replace"] == "yes" && fields["credential"] == synthetic }, "zh-Hans").use { server ->
                val worker = thread(isDaemon = true) { server.serve() }
                try {
                    val trust = object : X509TrustManager {
                        override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
                        override fun checkClientTrusted(chain: Array<X509Certificate>, auth: String) = throw CertificateException()
                        override fun checkServerTrusted(chain: Array<X509Certificate>, auth: String) {
                            chain[0].checkValidity()
                            val peer = MessageDigest.getInstance("SHA-256").digest(chain[0].encoded)
                                .joinToString(":") { "%02X".format(it) }
                            if (peer != fingerprint) throw CertificateException("Wrong QR certificate")
                        }
                    }
                    val tls = SSLContext.getInstance("TLSv1.2").apply { init(null, arrayOf(trust), null) }
                    val url = URI(server.url)
                    fun exchange(method: String, data: String = ""): String =
                        (tls.socketFactory.createSocket(loopback, server.port) as SSLSocket).use { client ->
                            client.soTimeout = 4000
                            client.enabledCipherSuites = arrayOf("TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256")
                            client.startHandshake()
                            val request = "$method ${url.rawPath} HTTP/1.1\r\nHost: ${url.rawAuthority}\r\n" +
                                "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: ${data.length}\r\n\r\n$data"
                            client.outputStream.write(request.toByteArray())
                            client.inputStream.bufferedReader().readText()
                        }
                    val form = exchange("GET")
                    assertTrue(form.startsWith("HTTP/1.1 200 OK"))
                    assertTrue(form.contains("IZIS-Computer: $computer"))
                    assertTrue(form.contains("设置 IZIS Open Go"))
                    val response = exchange("POST", "provider=cloud&computer=$computer&replace=yes&credential=$synthetic")
                    assertTrue(response.startsWith("HTTP/1.1 200 OK"))
                    assertTrue(response.contains("已保存设置") && !response.contains(synthetic))
                } finally {
                    server.close()
                    worker.join(2000)
                }
            }
        } finally {
            cleanup()
        }
    }
}
