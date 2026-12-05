package com.arstarcom.mobile.auth

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * RFC 8252 §7.3 loopback redirect receiver for native OAuth clients.
 *
 * Production ARSTARCOM only accepts `https` or `localhost` redirect URIs (a
 * custom scheme such as `arstarcom://` is rejected at client registration), so
 * the app follows the OAuth 2.0 for Native Apps recommendation instead: it binds
 * an ephemeral loopback listener, uses `http://127.0.0.1:<port>/callback` as the
 * redirect URI, and hands the captured query string back to the flow.
 *
 * The listener accepts exactly one request, replies with a tiny terminal page so
 * the browser tab can be closed, and shuts itself down.
 */
class LoopbackRedirectServer(
    private val host: String = "127.0.0.1",
    private val preferredPorts: List<Int> = DEFAULT_PORTS,
    private val acceptTimeoutMs: Int = ACCEPT_TIMEOUT_MS
) {
    data class Captured(val rawCallbackUrl: String)

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var thread: Thread? = null

    val port: Int get() = serverSocket?.localPort ?: -1

    /** The redirect URI that must be registered before authorization starts. */
    fun redirectUri(port: Int): String = "http://$host:$port/callback"

    /** Binds the first free port and returns it. Throws when none is available. */
    fun start(): Int {
        check(!running.get()) { "redirect server already running" }
        val socket = bindFirstAvailable()
        serverSocket = socket
        running.set(true)
        return socket.localPort
    }

    private fun bindFirstAvailable(): ServerSocket {
        var lastError: Exception? = null
        for (candidate in preferredPorts) {
            try {
                return ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(host, candidate), 1)
                }
            } catch (error: Exception) {
                lastError = error
            }
        }
        // No preferred port free — fall back to an ephemeral port. Registration
        // happens after start(), so the ephemeral port is still registered exactly.
        return runCatching { ServerSocket(0, 1, java.net.InetAddress.getByName(host)) }
            .getOrElse { throw IllegalStateException("Cannot bind loopback redirect listener", lastError) }
    }

    /**
     * Blocks (on a background thread) until the browser hits the callback or the
     * timeout elapses. Returns null on timeout/close so callers can surface a
     * "sign-in was cancelled" state without hanging.
     */
    fun awaitCallback(onCaptured: (Captured?) -> Unit) {
        val socket = serverSocket ?: run { onCaptured(null); return }
        thread(name = "arstarcom-oauth-loopback", isDaemon = true) {
            socket.soTimeout = acceptTimeoutMs
            try {
                socket.accept().use { client ->
                    client.soTimeout = 5_000
                    val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
                    val requestLine = reader.readLine().orEmpty()
                    val path = requestLine.split(' ').getOrNull(1).orEmpty()
                    writeResponse(client.getOutputStream(), path)
                    val callback = if (path.startsWith("/callback")) {
                        Captured("http://$host:${socket.localPort}$path")
                    } else {
                        null
                    }
                    onCaptured(callback)
                }
            } catch (_: Exception) {
                onCaptured(null)
            } finally {
                stop()
            }
        }
    }

    private fun writeResponse(out: java.io.OutputStream, path: String) {
        val ok = path.startsWith("/callback")
        val body = if (ok) {
            """
            <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>ARSTARCOM</title></head>
            <body style="font-family:system-ui;background:#F4F6FA;color:#12233D;display:grid;place-items:center;height:100vh;margin:0">
            <div style="text-align:center;padding:24px">
              <div style="font-size:22px;font-weight:800;color:#6500D4">ARSTARCOM</div>
              <p style="font-size:15px">Authorization received.</p>
              <p style="font-size:13px;color:#53657E">You can close this tab and return to the app.</p>
            </div></body></html>
            """.trimIndent()
        } else {
            "<html><body>Not found</body></html>"
        }
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers = "HTTP/1.1 ${if (ok) "200 OK" else "404 Not Found"}\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        thread = null
    }

    companion object {
        /**
         * Production registers the exact redirect URI, so an ephemeral port is
         * safe and avoids "port already in use" on devices with other apps bound.
         */
        val DEFAULT_PORTS = listOf(0)
        const val ACCEPT_TIMEOUT_MS = 5 * 60 * 1000
    }
}
