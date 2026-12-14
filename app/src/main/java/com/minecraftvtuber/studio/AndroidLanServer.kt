package com.minecraftvtuber.studio

import android.content.Context
import android.util.Base64
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.delete
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSocketServerSession
import io.ktor.server.websocket.webSocket
import io.ktor.server.websocket.WebSockets
import io.ktor.server.application.install
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.send
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.consumeEach
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

object AndroidLanServer {
    const val PORT = 8417
    private const val PREFS = "minecraft_vtuber"
    private const val TOKEN_KEY = "pairing_token"
    private const val MAX_BACKGROUND = 200L * 1024L * 1024L
    @Volatile private var engine: EmbeddedServer<*, *>? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var pairingToken: String = ""
    private val peers = ConcurrentHashMap.newKeySet<Peer>()

    private class Peer(val session: WebSocketServerSession) { @Volatile var role: String = "unknown" }

    @Synchronized
    fun start(context: Context) {
        if (engine != null) return
        appContext = context.applicationContext
        pairingToken = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(TOKEN_KEY, null) ?: newToken().also {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(TOKEN_KEY, it).apply()
            }
        engine = embeddedServer(CIO, host = "0.0.0.0", port = PORT) {
            install(WebSockets)
            routes()
        }.start(wait = false)
    }

    fun token(): String = pairingToken

    fun rotateToken(context: Context): String {
        pairingToken = newToken()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(TOKEN_KEY, pairingToken).apply()
        peers.toList().forEach { peer -> CoroutineScope(Dispatchers.IO).launch {
            runCatching { peer.session.close(CloseReason(CloseReason.Codes.NORMAL, "Pairing token rotated")) }
        } }
        peers.clear()
        return pairingToken
    }

    fun localUrl(context: Context): String {
        val ip = wifiAddress()
        return "http://" + ip + ":" + PORT + "/overlay?token=" + token()
    }

    private fun newToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun wifiAddress(): String {
        return runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress ?: "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }

    private fun Application.routes() {
        routing {
            get("/") {
                if (!call.isLoopback()) {
                    call.respondText("Use the paired OBS overlay URL.", status = HttpStatusCode.Forbidden)
                } else call.respondIndex()
            }
            get("/overlay") {
                if (!call.authorized()) {
                    call.respondText("Invalid or missing pairing token.", status = HttpStatusCode.Unauthorized)
                } else call.respondIndex()
            }
            get("/config.js") {
                call.respondText("export default { version: '0.1.0-android' };", ContentType.Application.JavaScript)
            }
            get("/api/state") {
                if (!call.authorized()) return@get call.respondText("Unauthorized", status = HttpStatusCode.Unauthorized)
                val file = File(requireContext().filesDir, "state.json")
                if (!file.isFile) call.respondText("{}", ContentType.Application.Json, HttpStatusCode.OK)
                else call.respondText(file.readText(), ContentType.Application.Json)
            }
            get("/api/background") {
                if (!call.authorized()) return@get call.respondText("Unauthorized", status = HttpStatusCode.Unauthorized)
                val file = File(requireContext().filesDir, "background.bin")
                val meta = File(requireContext().filesDir, "background-type.txt")
                if (!file.isFile || !meta.isFile) return@get call.respondText("No background", status = HttpStatusCode.NotFound)
                call.respondBytes(file.readBytes(), ContentType.parse(meta.readText()))
            }
            put("/api/background") {
                if (!call.authorized()) return@put call.respondText("Unauthorized", status = HttpStatusCode.Unauthorized)
                val type = call.request.headers["Content-Type"] ?: "application/octet-stream"
                if (!type.startsWith("image/") && !type.startsWith("video/")) {
                    return@put call.respondText("Only images and videos are supported", status = HttpStatusCode.UnsupportedMediaType)
                }
                val bytes = call.receiveChannel().toInputStream().use { it.readBytes() }
                if (bytes.size.toLong() > MAX_BACKGROUND) return@put call.respondText("Background too large", status = HttpStatusCode.PayloadTooLarge)
                val dir = requireContext().filesDir
                File(dir, "background.bin").writeBytes(bytes)
                File(dir, "background-type.txt").writeText(type)
                broadcast(JSONObject().put("type", "background").toString(), "overlay")
                call.respondText("", status = HttpStatusCode.NoContent)
            }
            delete("/api/background") {
                if (!call.authorized()) return@delete call.respondText("Unauthorized", status = HttpStatusCode.Unauthorized)
                File(requireContext().filesDir, "background.bin").delete()
                File(requireContext().filesDir, "background-type.txt").delete()
                broadcast(JSONObject().put("type", "background").toString(), "overlay")
                call.respondText("", status = HttpStatusCode.NoContent)
            }
            webSocket("/ws") {
                if (!PairingTokenPolicy.accepts(token(), call.request.queryParameters["token"])) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Invalid pairing token"))
                    return@webSocket
                }
                maxFrameSize = 32L * 1024L * 1024L
                val peer = Peer(this)
                peers.add(peer)
                try {
                    incoming.consumeEach { frame ->
                        if (frame !is Frame.Text) return@consumeEach
                        val raw = frame.data.decodeToString()
                        val msg = runCatching { JSONObject(raw) }.getOrNull() ?: return@consumeEach
                        when (msg.optString("type")) {
                            "hello" -> {
                                if (!PairingTokenPolicy.accepts(token(), msg.optString("token"))) {
                                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Invalid pairing token"))
                                    return@consumeEach
                                }
                                peer.role = if (msg.optString("role") == "overlay") "overlay" else "control"
                                announceOverlayCount()
                            }
                            "state" -> if (peer.role == "control" && msg.has("state")) {
                                File(requireContext().filesDir, "state.json").writeText(msg.getJSONObject("state").toString())
                                broadcast(raw, "overlay", peer)
                            }
                            "pose", "camera" -> if (peer.role == "control") broadcast(raw, "overlay", peer)
                        }
                    }
                } finally {
                    peers.remove(peer)
                    announceOverlayCount()
                }
            }
            get("/{path...}") {
                val path = call.parameters.getAll("path")?.joinToString("/") ?: ""
                call.serveAsset(path)
            }
        }
    }

    private suspend fun ApplicationCall.respondIndex() {
        val context = requireContext()
        val html = context.assets.open("www/index.html").bufferedReader().use { it.readText() }
        val bootstrap = "<script>window.MCVT_ANDROID={localServer:true,token:'" + token() + "',platform:'android'};</script>"
        val marker = "<script type=\"module\" src=\"/src/main.js\"></script>"
        respondText(html.replace(marker, bootstrap + marker), ContentType.Text.Html)
    }

    private suspend fun ApplicationCall.serveAsset(path: String) {
        if (path.isBlank() || path.contains("..") || path.startsWith(".")) {
            respondText("Not found", status = HttpStatusCode.NotFound)
            return
        }
        val context = requireContext()
        val bytes = runCatching { context.assets.open("www/" + path).use { it.readBytes() } }.getOrNull()
        if (bytes == null) {
            respondText("Not found", status = HttpStatusCode.NotFound)
            return
        }
        val mime = when (path.substringAfterLast('.', "").lowercase()) {
            "html" -> ContentType.Text.Html
            "js", "mjs" -> ContentType.Application.JavaScript
            "css" -> ContentType.Text.CSS
            "json", "map" -> ContentType.Application.Json
            "png" -> ContentType.Image.PNG
            "jpg", "jpeg" -> ContentType.Image.JPEG
            "webp" -> ContentType.parse("image/webp")
            "gif" -> ContentType.parse("image/gif")
            "ttf" -> ContentType.parse("font/ttf")
            "wasm" -> ContentType.parse("application/wasm")
            "task" -> ContentType.Application.OctetStream
            "mp4", "webm" -> ContentType.parse("video/" + path.substringAfterLast('.'))
            "txt" -> ContentType.Text.Plain
            else -> ContentType.Application.OctetStream
        }
        respondBytes(bytes, mime)
    }

    private fun ApplicationCall.authorized(): Boolean =
        PairingTokenPolicy.accepts(token(), request.queryParameters["token"]) ||
            PairingTokenPolicy.accepts(token(), request.headers["Authorization"]?.removePrefix("Bearer ")) ||
            isLoopback()

    private fun ApplicationCall.isLoopback(): Boolean {
        val host = request.local.remoteHost
        return host == "127.0.0.1" || host == "::1" || host == "localhost"
    }

    private fun requireContext(): Context = checkNotNull(appContext)

    private fun announceOverlayCount() {
        val count = peers.count { it.role == "overlay" }
        val payload = JSONObject().put("type", "overlays").put("count", count).toString()
        CoroutineScope(Dispatchers.IO).launch { broadcast(payload, "control") }
    }

    private suspend fun broadcast(raw: String, targetRole: String, except: Peer? = null) {
        peers.toList().filter { it !== except && it.role == targetRole }.forEach { peer ->
            runCatching { peer.session.send(Frame.Text(raw)) }
        }
    }
}
