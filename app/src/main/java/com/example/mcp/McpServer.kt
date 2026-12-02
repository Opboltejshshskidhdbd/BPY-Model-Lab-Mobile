package com.example.mcp

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A small HTTP + JSON-RPC 2.0 server that speaks the Model Context Protocol.
 *
 * This is what turns the phone into a tool any MCP-aware client can call — Claude Code,
 * DeepSeek Harness, Cursor, or a desktop running a connector. The client sends JSON-RPC
 * POSTs to `/mcp`; this server answers them by driving the phone's real Blender engine.
 *
 * Two protocol generations are accepted, because clients in the wild use both:
 *  - the 2025 revisions, where the client calls `initialize` and then sends the returned
 *    `Mcp-Session-Id` header on later requests;
 *  - the 2026 revision, which is stateless — there is no handshake and no session id, and
 *    every request names its protocol version.
 * A session id is issued on `initialize` and accepted when supplied, but it is never
 * required, so a stateless client works unchanged.
 *
 * No HTTP framework is pulled in. MCP over HTTP is a JSON-RPC POST with a few headers, so
 * a ServerSocket and org.json (both already present) are enough. An APK already shipping
 * three hundred megabytes of native libraries does not need a web server dependency.
 */
class McpServer(
    private val context: Context,
    private val authToken: String
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val pool = Executors.newCachedThreadPool()
    private val sessions = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val tools by lazy { McpTools(context) }

    val port: Int get() = serverSocket?.localPort ?: 0

    /** Starts listening on [port], or on a system-chosen port when it is 0. */
    fun start(port: Int = DEFAULT_PORT): Boolean {
        if (running.getAndSet(true)) return true
        return try {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress("0.0.0.0", port))
            serverSocket = socket
            acceptThread = Thread({ acceptLoop() }, "mcp-accept").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "MCP listening on port ${socket.localPort}")
            true
        } catch (e: IOException) {
            Log.e(TAG, "could not bind the MCP port", e)
            running.set(false)
            false
        }
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        runCatching { serverSocket?.close() }
        pool.shutdownNow()
        acceptThread = null
        serverSocket = null
    }

    /**
     * The URL to hand a client.
     *
     * A phone on Wi-Fi gets its LAN address; a phone with no Wi-Fi gets localhost, and
     * the settings screen says so. This must never come back empty while the server is
     * listening, because the settings screen reads "off" from an empty address, and a
     * server that is up with nothing to show for it is worse than one that is off.
     */
    fun localUrl(): String {
        val ip = address()
        return if (ip != null) {
            "http://${ip.hostAddress}:$port/mcp"
        } else {
            "http://127.0.0.1:$port/mcp"
        }
    }

    /** True when the address is a real network one rather than this phone alone. */
    fun isReachableFromOtherDevices(): Boolean = address() != null

    private fun acceptLoop() {
        val socket = serverSocket ?: return
        while (running.get()) {
            try {
                val client = socket.accept()
                // No read timeout: a heavy model can take minutes, and the request/response
                // pair has to stay open for the whole run. The engine's own ten-minute
                // timeout is the real bound, and the worker pool is unbounded, so a slow
                // caller never starves another.
                client.soTimeout = 0
                pool.execute {
                    runCatching { handleClient(client) }
                    runCatching { client.close() }
                }
            } catch (e: IOException) {
                if (running.get()) Log.w(TAG, "accept failed", e)
                // A closed socket while stopping is the normal way out of this loop.
                if (!running.get()) break
            }
        }
    }

    // -------------------------------------------------------------------------
    // HTTP
    // -------------------------------------------------------------------------

    private fun handleClient(client: java.net.Socket) {
        val reader = client.getInputStream().bufferedReader()
        val out = client.getOutputStream()

        val requestLine = reader.readLine() ?: return
        val headers = LinkedHashMap<String, String>()
        var line = reader.readLine()
        while (!line.isNullOrEmpty()) {
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
            line = reader.readLine()
        }
        val parts = requestLine.split(' ')
        val method = parts.getOrNull(0) ?: return
        val path = parts.getOrNull(1) ?: "/"

        // Browser-based clients preflight with OPTIONS. Answer it openly; the bearer token
        // still protects every real call.
        if (method.equals("OPTIONS", ignoreCase = true)) {
            respond(out, 204, "", cors = true)
            return
        }
        if (!method.equals("POST", ignoreCase = true)) {
            respond(out, 405, """{"error":"use POST"}""")
            return
        }
        if (!path.startsWith("/mcp")) {
            respond(out, 404, """{"error":"unknown path"}""")
            return
        }
        if (authToken.isNotBlank()) {
            val supplied = headers["authorization"]?.removePrefix("Bearer")?.trim()
            if (supplied != authToken) {
                respond(out, 401, """{"error":"unauthorised: send Authorization: Bearer <token>"}""")
                return
            }
        }

        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length <= 0) {
            respond(out, 400, """{"error":"empty body"}""")
            return
        }
        // A single JSON-RPC message is small. A huge body is a mistake, not a request.
        val body = CharArray(length.coerceAtMost(MAX_BODY))
        var read = 0
        while (read < body.size) {
            val n = reader.read(body, read, body.size - read)
            if (n < 0) break
            read += n
        }
        val text = String(body, 0, read)
        val extraHeaders = mutableMapOf<String, String>()
        val (status, payload) = dispatch(text, headers, extraHeaders)
        respond(out, status, payload, cors = true, extra = extraHeaders)
    }

    private fun respond(
        out: java.io.OutputStream,
        status: Int,
        body: String,
        cors: Boolean = false,
        extra: Map<String, String> = emptyMap()
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reason(status)).append("\r\n")
            append("Content-Type: application/json\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Connection: close\r\n")
            if (cors) {
                append("Access-Control-Allow-Origin: *\r\n")
                append("Access-Control-Allow-Methods: POST, OPTIONS\r\n")
                append("Access-Control-Allow-Headers: Content-Type, Authorization, Mcp-Session-Id, MCP-Protocol-Version\r\n")
            }
            extra.forEach { (k, v) -> append(k).append(": ").append(v).append("\r\n") }
            append("\r\n")
        }
        out.write(head.toByteArray(Charsets.US_ASCII))
        if (bytes.isNotEmpty()) out.write(bytes)
        out.flush()
    }

    private fun reason(code: Int) = when (code) {
        200 -> "OK"; 202 -> "Accepted"; 204 -> "No Content"
        400 -> "Bad Request"; 401 -> "Unauthorized"; 404 -> "Not Found"
        405 -> "Method Not Allowed"; else -> "OK"
    }

    // -------------------------------------------------------------------------
    // JSON-RPC
    // -------------------------------------------------------------------------

    private fun dispatch(
        text: String,
        headers: Map<String, String>,
        extraHeaders: MutableMap<String, String>
    ): Pair<Int, String> {
        val request = try { JSONObject(text) } catch (e: Exception) {
            return 400 to error(null, -32700, "parse error: ${e.message}")
        }
        val id = if (request.isNull("id")) null else request.get("id")
        val method = request.optString("method", "")
        val params = request.optJSONObject("params") ?: JSONObject()

        // Notifications have no id and must not be answered with a body.
        if (method.startsWith("notifications/")) return 202 to ""

        return try {
            when (method) {
                "initialize" -> {
                    val session = UUID.randomUUID().toString()
                    sessions.add(session)
                    extraHeaders["Mcp-Session-Id"] = session
                    val requested = params.optString("protocolVersion", PROTOCOL_VERSION)
                    200 to result(id, JSONObject()
                        .put("protocolVersion", requested.ifBlank { PROTOCOL_VERSION })
                        .put("capabilities", JSONObject()
                            .put("tools", JSONObject().put("listChanged", false))
                            .put("resources", JSONObject().put("subscribe", false).put("listChanged", false)))
                        .put("serverInfo", JSONObject()
                            .put("name", SERVER_NAME)
                            .put("version", SERVER_VERSION))
                        .put("instructions", tools.instructions()))
                }
                "ping" -> 200 to result(id, JSONObject())
                "tools/list" -> 200 to result(id, JSONObject().put("tools", tools.list()))
                "tools/call" -> {
                    val name = params.optString("name", "")
                    val args = params.optJSONObject("arguments") ?: JSONObject()
                    val call = tools.call(name, args)
                    200 to result(id, call)
                }
                "resources/list" -> 200 to result(id, JSONObject().put("resources", tools.resourceList()))
                "resources/read" -> {
                    val uri = params.optString("uri", "")
                    200 to result(id, JSONObject().put("contents", tools.readResource(uri)))
                }
                "prompts/list" -> 200 to result(id, JSONObject().put("prompts", JSONArray()))
                "resources/templates/list" -> 200 to result(id, JSONObject().put("resourceTemplates", JSONArray()))
                else -> 200 to error(id, -32601, "method not found: $method")
            }
        } catch (e: Exception) {
            Log.e(TAG, "tool call failed", e)
            200 to error(id, -32603, "internal error: ${e.message}")
        }
    }

    private fun result(id: Any?, payload: JSONObject) =
        JSONObject().put("jsonrpc", "2.0").put("id", id ?: JSONObject.NULL).put("result", payload).toString()

    private fun error(id: Any?, code: Int, message: String) =
        JSONObject().put("jsonrpc", "2.0").put("id", id ?: JSONObject.NULL)
            .put("error", JSONObject().put("code", code).put("message", message)).toString()

    companion object {
        private const val TAG = "McpServer"
        private const val MAX_BODY = 2 * 1024 * 1024
        const val DEFAULT_PORT = 8765
        const val SERVER_NAME = "bpy-model-lab"
        const val SERVER_VERSION = "1.3.0"
        const val PROTOCOL_VERSION = "2025-11-25"

        /**
         * The phone's address on the network.
         *
         * A Wi-Fi address is preferred because that is the normal case and the address
         * other devices can actually reach. When there is no Wi-Fi, a tunnel address —
         * a VPN, or a hotspot — is used instead: peers on that network can reach it, and
         * showing it is more useful than showing nothing.
         */
        fun address(): InetAddress? {
            val candidates = try {
                // java.util.Collections.list is used rather than an extension on
                // Enumeration, so this compiles on every Kotlin version.
                java.util.Collections.list(NetworkInterface.getNetworkInterfaces())
                    .filter { it.isUp && !it.isLoopback }
                    .flatMap { java.util.Collections.list(it.inetAddresses) }
                    .filter { it is Inet4Address && !it.isLoopbackAddress }
            } catch (_: Throwable) {
                emptyList()
            }
            return candidates.firstOrNull { it.isSiteLocalAddress } ?: candidates.firstOrNull()
        }

        /** The phone's Wi-Fi address, so the settings screen can show the URL to copy. */
        fun lanAddress(): InetAddress? = address()
    }
}
