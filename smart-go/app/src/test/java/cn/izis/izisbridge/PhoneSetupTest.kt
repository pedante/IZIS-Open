package cn.izis.izisbridge

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket
import java.net.URI
import java.nio.file.Paths
import java.security.KeyStore
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread

class PhoneSetupTest {
    @get:Rule val temporary = TemporaryFolder()
    private val loopback = InetAddress.getByName("127.0.0.1") as Inet4Address

    @Test fun servesPrivateFormOverTlsAndClosesAfterValidatedSave() {
        val (serverTls, clientTls) = tls()
        val submitted = mutableMapOf<String, String>()
        val server = PhoneSetupServer(::english, serverTls, loopback, 8, mapOf("host" to "computer<test>"), { provider, fields ->
            try {
                submitted[provider] = validateCloudCredential(fields.getValue("credential"))
                true
            } catch (_: IllegalArgumentException) { false }
        })
        val worker = thread(isDaemon = true) { assertTrue(server.serve()) }
        server.use {
            val path = URI(server.url).rawPath
            val authority = URI(server.url).rawAuthority
            assertTrue(server.url.startsWith("https://127.0.0.1:"))
            assertTrue(request(clientTls, server.port, "GET", "/setup/invalid", authority).contains("404 Not Found"))
            val form = request(clientTls, server.port, "GET", path, authority)
            assertTrue(form.contains("Cache-Control: no-store"))
            assertTrue(form.contains("computer&lt;test&gt;") && form.contains("Experimental — Not tested"))
            val invalid = request(clientTls, server.port, "POST", path, authority, "provider=cloud&credential=private-invalid")
            assertTrue(invalid.contains("400 Bad Request"))
            assertFalse(invalid.contains("private-invalid"))
            assertTrue(submitted.isEmpty())
            val success = request(clientTls, server.port, "POST", path, authority, "provider=cloud&credential=kg_live_synthetic")
            assertTrue(success.contains("Configuration saved"))
            assertFalse(success.contains("kg_live_synthetic"))
            worker.join(1500)
            assertFalse(worker.isAlive)
            assertEquals("kg_live_synthetic", submitted["cloud"])
            assertThrows(ConnectException::class.java) { Socket(loopback, server.port).close() }
        }
    }

    @Test fun cancellationExpiryAndExistingPairing() {
        val tls = SSLContext.getDefault()
        val cancelled = PhoneSetupServer(::english, tls, loopback, 8, emptyMap(), { _, _ -> false })
        val thread = thread(isDaemon = true) { cancelled.serve() }
        cancelled.close()
        thread.join(1500)
        assertFalse(thread.isAlive)
        assertThrows(ConnectException::class.java) { Socket(loopback, cancelled.port).close() }
        PhoneSetupServer(::english, tls, loopback, 8, emptyMap(), { _, _ -> false }, lifetimeMs = 20).use { expiring ->
            assertFalse(expiring.serve())
            assertThrows(ConnectException::class.java) { Socket(loopback, expiring.port).close() }
        }
        assertFalse(sameSubnet(InetAddress.getByName("192.168.1.1") as Inet4Address, InetAddress.getByName("192.168.2.1"), 24))
        val saved = JSONObject().put("fingerprint", "af".repeat(32)).put("token", "synthetic".repeat(5))
        val fields = mapOf("host" to "desktop", "port" to "8767", "fingerprint" to "AF:".repeat(31) + "AF", "token" to "")
        val pairing = phoneDesktopPairing(fields, saved)
        assertEquals(saved.getString("token"), pairing.getString("token"))
        assertThrows(IllegalArgumentException::class.java) { phoneDesktopPairing(fields + ("fingerprint" to "bc".repeat(32)), saved) }
    }

    @Test fun phoneDiscoverySelectsOnlyFoundHostsAndKeepsPairingSeparate() {
        val (serverTls, clientTls) = tls()
        var hosts = emptyList<String>()
        var saves = 0
        PhoneSetupServer(::english, serverTls, loopback, 8, mapOf("host" to "saved.local", "port" to "9000"),
            { _, _ -> saves++; true }, discover = { hosts }).use { server ->
            val worker = thread(isDaemon = true) { server.serve() }
            try {
                val url = URI(server.url)
                fun post(body: String) = request(clientTls, server.port, "POST", url.rawPath, url.rawAuthority, body)
                assertTrue(post("action=discover").contains("No computer found"))
                hosts = listOf("192.168.0.46")
                val found = post("action=discover")
                assertTrue(found.contains("name=\"host\" required value=\"192.168.0.46\""))
                assertTrue(found.contains("required value=\"8767\""))
                hosts = listOf("192.168.0.46", "192.168.0.54")
                val choices = post("action=discover")
                assertTrue(choices.contains("Choose the computer"))
                assertTrue(post("action=select_host&host=192.168.0.99").contains("400 Bad Request"))
                assertTrue(post("action=select_host&host=192.168.0.54").contains("name=\"host\" required value=\"192.168.0.54\""))
                assertTrue(post("action=discover&provider=desktop").contains("400 Bad Request"))
                assertEquals(0, saves)
                assertTrue(post("provider=desktop&host=192.168.0.54&port=8767").contains("Configuration saved"))
                worker.join(1500)
                assertEquals(1, saves)
                assertFalse(worker.isAlive)
            } finally {
                server.close()
                worker.join(1500)
            }
        }
    }

    @Test fun pairingMatchesCompanionAndChangesWithCertificateOrChallenge() {
        val transcript = "IZIS2:" + "a".repeat(64) + ":" + "b".repeat(64)
        val challenge = "c".repeat(64)
        assertEquals("80933280", pairingCode(transcript, challenge))
        assertNotEquals("80933280", pairingCode(transcript.replace('a', 'd'), challenge))
        assertNotEquals("80933280", pairingCode(transcript, "e".repeat(64)))
    }

    @Test fun discoveryUsesTheSelectedInterfaceSubnet() {
        val address = InetAddress.getByName("192.168.1.41") as Inet4Address
        assertEquals("192.168.1.63", discoveryBroadcast(address, 27).hostAddress)
        assertEquals("192.168.1.255", discoveryBroadcast(address, 24).hostAddress)
        assertEquals("255.255.255.255", discoveryBroadcast(address, 31).hostAddress)
    }

    private fun request(tls: SSLContext, port: Int, method: String, path: String, host: String, body: String = ""): String =
        (tls.socketFactory.createSocket(loopback, port) as SSLSocket).use { socket ->
            socket.soTimeout = 2500
            val entity = if (body.isEmpty()) "" else "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: ${body.length}\r\n"
            socket.outputStream.write("$method $path HTTP/1.1\r\nHost: $host\r\n$entity\r\n$body".toByteArray())
            socket.inputStream.bufferedReader(Charsets.UTF_8).readText()
        }

    private fun tls(): Pair<SSLContext, SSLContext> {
        val keyfile = temporary.root.resolve("setup.p12")
        val password = "test-only".toCharArray()
        val keytool = Paths.get(System.getProperty("java.home"), "bin", "keytool").toString()
        val process = ProcessBuilder(keytool, "-genkeypair", "-alias", "setup", "-keyalg", "RSA", "-dname", "CN=127.0.0.1",
            "-keystore", keyfile.path, "-storepass", "test-only", "-noprompt").redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(output, 0, process.waitFor())
        val keys = KeyStore.getInstance("PKCS12").apply { keyfile.inputStream().use { load(it, password) } }
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, password) }
        val trusted = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keys) }
        return SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) } to
            SSLContext.getInstance("TLS").apply { init(null, trusted.trustManagers, null) }
    }
}
