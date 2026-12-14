package cn.izis.izisbridge

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

/** One HTTPS listener, tied to the setup dialog and closed before reporting completion. */
internal class PhoneSetupServer(
    private val text: (Int) -> String,
    tls: SSLContext,
    private val address: Inet4Address,
    private val prefix: Int,
    private val localFields: Map<String, String>,
    private val save: (String, Map<String, String>) -> Boolean,
    private val language: String = "en",
    private val lifetimeMs: Long = 300_000,
    private val discover: (() -> List<String>)? = null,
) : Closeable {
    private val listener = (tls.serverSocketFactory.createServerSocket() as SSLServerSocket).apply {
        try {
            enabledProtocols = arrayOf("TLSv1.2")
            // The ephemeral AndroidKeyStore RSA key can sign but cannot decrypt.
            enabledCipherSuites = enabledCipherSuites.filter { it.startsWith("TLS_ECDHE_RSA_WITH_") }.toTypedArray()
            bind(InetSocketAddress(address, 0), 4)
            soTimeout = 250
        } catch (e: Exception) {
            close()
            throw e
        }
    }
    private val authority = "${address.hostAddress}:${listener.localPort}"
    private val path = "/setup/${UUID.randomUUID()}"
    val url = "https://$authority$path"
    val port = listener.localPort
    private var active: SSLSocket? = null
    private var desktops = emptyList<String>()
    private var selectedDesktop: String? = null

    fun serve(): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(lifetimeMs)
        try {
            while (!listener.isClosed && System.nanoTime() < deadline) {
                val socket = try {
                    listener.accept() as SSLSocket
                } catch (_: SocketTimeoutException) {
                    continue
                }
                val success = socket.use {
                    synchronized(this) {
                        if (listener.isClosed) return false
                        active = socket
                    }
                    try {
                        if (!sameSubnet(address, socket.inetAddress, prefix)) false
                        else {
                            socket.soTimeout = 4000
                            socket.startHandshake()
                            respond(socket, deadline)
                        }
                    } catch (_: IOException) {
                        false
                    } finally {
                        synchronized(this) { active = null }
                    }
                }
                if (success) return true
            }
        } catch (_: IOException) {
            return false
        } finally { close() }
        return false
    }

    @Synchronized override fun close() {
        runCatching { listener.close() }
        runCatching { active?.close() }
    }

    private fun respond(socket: SSLSocket, deadline: Long): Boolean {
        val input = BufferedInputStream(socket.inputStream)
        fun page(message: String = "") = setupPage(text,
            selectedDesktop?.let { localFields + mapOf("host" to it, "port" to "8767") } ?: localFields,
            message, discover != null, desktops
        )
        fun fail(code: String, message: String): Boolean {
            reply(socket, code, page(message))
            return false
        }
        try {
            val request = readLine(input, deadline).split(' ')
            require(request.size == 3 && request[2] == "HTTP/1.1")
            val headers = mutableMapOf<String, String>()
            for (i in 0 until 40) {
                val line = readLine(input, deadline)
                if (line.isEmpty()) break
                require(i < 39 && ':' in line)
                val name = line.substringBefore(':').lowercase(Locale.ROOT)
                require(headers.put(name, line.substringAfter(':').trim()) == null)
            }
            val validPath = MessageDigest.isEqual(request[1].toByteArray(), path.toByteArray())
            if (!validPath || headers["host"] != authority) {
                reply(socket, "404 Not Found", "<h1>${html(text(R.string.setup_missing))}</h1>")
                return false
            }
            when (request[0]) {
                "GET" -> reply(socket, "200 OK", page(), localFields["fingerprint"])
                "POST" -> {
                    require(headers["origin"] == null || headers["origin"] == "https://$authority")
                    require(headers["transfer-encoding"] == null)
                    require(headers["content-type"]?.substringBefore(';') == "application/x-www-form-urlencoded")
                    val length = headers["content-length"]?.toIntOrNull()
                    require(length != null && length in 1..8192)
                    val payload = ByteArray(length) {
                        checkDeadline(deadline)
                        input.read().also { require(it >= 0) }.toByte()
                    }
                    val fields = parseSetupForm(payload.toString(Charsets.UTF_8))
                    checkDeadline(deadline)
                    val action = fields["action"]
                    if (action != null) {
                        require(discover != null)
                        val message = when (action) {
                            "discover" -> {
                                require(fields.keys == setOf("action"))
                                desktops = runCatching(discover).getOrDefault(emptyList()).distinct().take(8)
                                if (desktops.size == 1) selectedDesktop = desktops.single()
                                when (desktops.size) {
                                    0 -> text(R.string.setup_no_computer)
                                    1 -> text(R.string.setup_found)
                                    else -> text(R.string.setup_choose)
                                }
                            }
                            "select_host" -> {
                                val host = fields["host"]
                                require(fields.keys == setOf("action", "host") && host in desktops)
                                selectedDesktop = host
                                text(R.string.setup_check)
                            }
                            else -> return fail("400 Bad Request", text(R.string.setup_invalid))
                        }
                        checkDeadline(deadline)
                        reply(socket, "200 OK", page(message))
                        return false
                    }
                    val provider = fields["provider"]
                    require(provider in setOf("desktop", "cloud", "kifubara"))
                    if (!save(provider!!, fields)) return fail("400 Bad Request", text(R.string.setup_failed))
                    // A browser disconnect after a successful save must still close the session.
                    runCatching { reply(socket, "200 OK", "<main><h1>${html(text(R.string.setup_saved))}</h1><p>${html(text(R.string.setup_test))}</p></main>") }
                    return true
                }
                else -> return fail("405 Method Not Allowed", text(R.string.setup_open))
            }
        } catch (_: IllegalArgumentException) {
            return fail("400 Bad Request", text(R.string.setup_invalid))
        }
        return false
    }

    private fun reply(socket: SSLSocket, status: String, body: String, computer: String? = null) {
        val paired = computer?.replace(":", "")?.lowercase(Locale.ROOT)?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }?.let { "IZIS-Computer: $it\r\n" }.orEmpty()
        val html = ("""<!doctype html><html lang="${html(language)}"><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>${html(text(R.string.setup_title))}</title>
            <style>:root{color-scheme:light dark;--jade:#176451;--paper:#f1f5f0;--card:#fcfdf9;--ink:#1d2e29;--border:#809a8d}
            @media(prefers-color-scheme:dark){:root{--jade:#9ad9cd;--paper:#111920;--card:#1a252e;--ink:#edf3f4;--border:#638078}}
            body{font:1rem system-ui,sans-serif;margin:1.2rem auto;padding:0 1rem;max-width:36rem;background:var(--paper);color:var(--ink)}
            section{margin:1rem 0;padding:0 1rem 1rem;border:1px solid var(--border);border-radius:.7rem;background:var(--card)}
            a{color:var(--jade)}
            label{display:block;margin:.75rem 0}input{box-sizing:border-box;width:100%}
            input,button{font:inherit;padding:.6rem;min-height:44px}button{cursor:pointer;font-weight:600}
            .hosts{display:flex;gap:.5rem;flex-wrap:wrap;margin-top:.6rem}</style>
            $body</html>""").toByteArray(Charsets.UTF_8)
        socket.outputStream.apply {
            write(("HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.size}\r\n" +
                "${paired}Connection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n" +
                "X-Content-Type-Options: nosniff\r\nContent-Security-Policy: default-src 'none'; " +
                "style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'\r\n\r\n")
                .toByteArray(Charsets.US_ASCII))
            write(html)
            flush()
        }
    }

    private fun readLine(input: BufferedInputStream, deadline: Long): String {
        val line = ByteArrayOutputStream()
        while (line.size() < 4096) {
            checkDeadline(deadline)
            val byte = input.read()
            require(byte in 9..126)
            if (byte == 13) {
                require(input.read() == 10)
                return line.toString("US-ASCII")
            }
            require(byte >= 32 || byte == 9)
            line.write(byte)
        }
        throw IllegalArgumentException("Request line too long")
    }

    private fun checkDeadline(deadline: Long) {
        if (System.nanoTime() >= deadline) throw SocketTimeoutException()
    }
}

internal fun sameSubnet(local: Inet4Address, peer: InetAddress, prefix: Int): Boolean {
    if (peer !is Inet4Address || prefix !in 1..32 || (!peer.isSiteLocalAddress && !peer.isLoopbackAddress)) return false
    val left = local.address
    val right = peer.address
    return (0 until prefix).all { i ->
        val mask = 128 shr (i % 8)
        (left[i / 8].toInt() and mask) == (right[i / 8].toInt() and mask)
    }
}

internal fun parseSetupForm(body: String): Map<String, String> = buildMap {
    for (pair in body.split('&', limit = 9)) {
        val pieces = pair.split('=', limit = 2)
        require(pieces.size == 2)
        val key = URLDecoder.decode(pieces[0], "UTF-8")
        require(key in setOf("provider", "host", "port", "fingerprint", "token", "credential", "action", "replace", "computer") && key !in this)
        put(key, URLDecoder.decode(pieces[1], "UTF-8").trim())
    }
}

private fun html(value: String) = value.replace("&", "&amp;").replace("<", "&lt;")
    .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

private fun replaceCheck(label: String) =
    """<label><input type="checkbox" name="replace" value="yes" style="width:auto"> ${html(label)}</label>"""

private fun setupPage(text: (Int) -> String, fields: Map<String, String>, message: String, canDiscover: Boolean, desktops: List<String>) = """
    <main><h1>${html(text(R.string.setup_heading))}</h1>
    <p>${html(text(R.string.setup_intro))}</p>
    ${if (message.isEmpty()) "" else "<p role=\"alert\">${html(message)}</p>"}
    <section>
    <form method="post" autocomplete="off">
    <h2>Read19</h2>
    <p>${html(text(R.string.read19_instructions))}
    <a href="https://read19.com/en/developers" rel="noreferrer">${html(text(R.string.read19_link))}</a></p>
    <input type="hidden" name="provider" value="cloud">
    <label>${html(text(R.string.analysis_key_or_wss_url))}<input name="credential" type="password" required autocomplete="new-password"></label>
    ${replaceCheck(text(R.string.replace_read19))}
    <button>${html(text(R.string.read19_save))}</button></form></section>
    <section>
    <form method="post" autocomplete="off">
    <h2>Kifubara</h2>
    <p><strong>${html(text(R.string.web_experimental))}</strong></p>
    <p>${html(text(R.string.kifubara_instructions))}
    <a href="https://kifubara.app/katrain" rel="noreferrer">${html(text(R.string.kifubara_link))}</a></p>
    <input type="hidden" name="provider" value="kifubara">
    <label>${html(text(R.string.personal_wss_url))}<input name="credential" type="password" required autocomplete="new-password"></label>
    ${replaceCheck(text(R.string.replace_kifubara))}
    <button>${html(text(R.string.kifubara_save))}</button></form></section>
    <details><summary>${html(text(R.string.setup_legacy))}</summary>
    <h2>${html(text(R.string.local_computer_detail))}</h2>
    <p>${html(text(R.string.setup_computer_help))}</p>
    ${if (canDiscover) """<form method="post">
    <button type="submit" name="action" value="discover">${html(text(R.string.find_local_computer))}</button>
    </form>""" else ""}
    ${if (desktops.size > 1) """<form method="post" class="hosts">
    <input type="hidden" name="action" value="select_host">
    ${desktops.joinToString("") { "<button name=\"host\" value=\"${html(it)}\">${html(it)}</button>" }}
    </form>""" else ""}
    <form method="post" autocomplete="off">
    <input type="hidden" name="provider" value="desktop">
    <label>${html(text(R.string.setup_host))}<input name="host" required value="${html(fields["host"].orEmpty())}" autocapitalize="none" spellcheck="false"></label>
    <label>${html(text(R.string.setup_port))}<input name="port" type="number" min="1024" max="65535" required value="${html(fields["port"] ?: "8767")}"></label>
    <label>${html(text(R.string.certificate_fingerprint))}<input name="fingerprint" required value="${html(fields["fingerprint"].orEmpty())}" autocapitalize="none" spellcheck="false"></label>
    <label>${html(text(R.string.pairing_key))}<input name="token" type="password" autocomplete="new-password"></label>
    <p>${html(text(R.string.setup_keep))}</p>
    <button>${html(text(R.string.setup_save_computer))}</button></form></details>
    </main>
""".trimIndent()
