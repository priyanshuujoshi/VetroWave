package me.priyanshu.vetrowave.desktop.state

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Interactive Google Sign-In helper for Windows Desktop.
 *
 * Launches an installed Chromium browser (`chrome.exe`, `msedge.exe`, or `brave.exe`)
 * in `--app` mode with an isolated profile under `~/.vetrowave/auth-profile` and reads
 * the YouTube Music authentication cookies via localhost Chrome DevTools Protocol (CDP)
 * once Google redirects to `music.youtube.com` with `SAPISID` / `__Secure-3PAPISID`.
 */
object GoogleDesktopAuth {
    private const val SIGN_IN_URL =
        "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fmusic.youtube.com%2F&hl=en"

    private val AUTH_COOKIE_NAMES = setOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID")
    private val json = Json { ignoreUnknownKeys = true }
    private val http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(3))
        .build()

    sealed interface Result {
        data class Success(val cookieHeader: String) : Result
        data object Cancelled : Result
        data class Failed(val reason: String) : Result
    }

    fun locateBrowserExecutable(): String? {
        val localApp = System.getenv("LOCALAPPDATA").orEmpty()
        val progFiles = System.getenv("ProgramFiles").orEmpty()
        val progFiles86 = System.getenv("ProgramFiles(x86)").orEmpty()

        val candidates = buildList {
            if (progFiles.isNotBlank()) {
                add("$progFiles\\Google\\Chrome\\Application\\chrome.exe")
                add("$progFiles\\Microsoft\\Edge\\Application\\msedge.exe")
                add("$progFiles\\BraveSoftware\\Brave-Browser\\Application\\brave.exe")
            }
            if (progFiles86.isNotBlank()) {
                add("$progFiles86\\Microsoft\\Edge\\Application\\msedge.exe")
                add("$progFiles86\\Google\\Chrome\\Application\\chrome.exe")
            }
            if (localApp.isNotBlank()) {
                add("$localApp\\Google\\Chrome\\Application\\chrome.exe")
                add("$localApp\\Microsoft\\Edge\\Application\\msedge.exe")
                add("$localApp\\BraveSoftware\\Brave-Browser\\Application\\brave.exe")
            }
            // Also check Windows App Paths registry keys in case the browser is in a custom install path.
            listOf("chrome.exe", "msedge.exe", "brave.exe").forEach { exe ->
                queryWindowsAppPath(exe)?.let { add(it) }
            }
        }

        for (path in candidates.distinct()) {
            val f = File(path)
            if (f.isFile) return f.absolutePath
        }
        return null
    }

    private fun queryWindowsAppPath(exeName: String): String? = runCatching {
        val p = ProcessBuilder(
            "reg", "query",
            "HKLM\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\App Paths\\$exeName",
            "/ve",
        ).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor(2, TimeUnit.SECONDS)
        Regex("""REG_SZ\s+(.+)$""", RegexOption.MULTILINE)
            .find(out)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.trim('"')
    }.getOrNull()

    suspend fun signInWithGoogle(
        profileParentDir: File,
        onStatus: (String) -> Unit,
    ): Result = withContext(Dispatchers.IO) {
        val browser = locateBrowserExecutable()
            ?: return@withContext Result.Failed("No Chrome, Edge, or Brave browser found on this PC. Use Manual Cookie Fallback below.")

        val port = runCatching { ServerSocket(0).use { it.localPort } }.getOrElse {
            return@withContext Result.Failed("Could not allocate local port for sign-in window.")
        }

        val profileDir = File(profileParentDir, "auth-profile-$port").apply { mkdirs() }
        val cmd = listOf(
            browser,
            "--app=$SIGN_IN_URL",
            "--user-data-dir=${profileDir.absolutePath}",
            "--remote-debugging-port=$port",
            "--remote-allow-origins=*",
            "--window-size=520,760",
            "--new-window",
            "--no-first-run",
            "--no-default-browser-check",
        )

        val process = runCatching {
            ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start()
        }.getOrElse { err ->
            runCatching { profileDir.deleteRecursively() }
            return@withContext Result.Failed("Failed to launch browser window: ${err.message}")
        }

        val startupOut = StringBuilder()
        onStatus("Complete Google Sign-In in the opened window...")

        try {
            val deadlineMs = System.currentTimeMillis() + 5 * 60_000L
            while (coroutineContext.isActive && System.currentTimeMillis() < deadlineMs) {
                if (!process.isAlive) {
                    val code = runCatching { process.exitValue() }.getOrDefault(-1)
                    runCatching {
                        val avail = process.inputStream.available()
                        if (avail > 0) startupOut.append(process.inputStream.readNBytes(avail).decodeToString())
                    }
                    val detail = startupOut.toString().trim().take(180)
                    return@withContext if (code == 0 || detail.isEmpty()) {
                        Result.Cancelled
                    } else {
                        Result.Failed("Browser window closed (exit $code): $detail")
                    }
                }

                val cookieHeader = runCatching { pollAuthCookies(port) }.getOrNull()
                if (!cookieHeader.isNullOrBlank()) {
                    onStatus("Connected! Finishing session setup...")
                    runCatching { closeBrowserViaCdp(port) }
                    delay(200L)
                    runCatching { process.destroyForcibly() }
                    return@withContext Result.Success(cookieHeader)
                }

                delay(700L)
            }
            runCatching { process.destroyForcibly() }
            Result.Failed("Google Sign-In timed out.")
        } finally {
            if (process.isAlive) {
                runCatching { process.destroyForcibly() }
            }
            runCatching { profileDir.deleteRecursively() }
        }
    }

    private fun pollAuthCookies(port: Int): String? {
        val listReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:$port/json"))
            .timeout(Duration.ofSeconds(2))
            .GET()
            .build()
        val resp = http.send(listReq, HttpResponse.BodyHandlers.ofString())
        if (resp.statusCode() != 200) return null

        val targets = json.parseToJsonElement(resp.body()).jsonArray
        val pageTarget = targets.firstOrNull { el ->
            val obj = el.jsonObject
            obj["type"]?.jsonPrimitive?.content == "page" &&
                obj["webSocketDebuggerUrl"]?.jsonPrimitive?.content?.isNotBlank() == true
        }?.jsonObject ?: return null

        val currentUrl = pageTarget["url"]?.jsonPrimitive?.content.orEmpty()
        // Wait until sign-in lands on YouTube Music itself so all SID/SAPISID/HSID cookies are minted.
        if (!currentUrl.startsWith("https://music.youtube.com")) return null

        val wsUrl = pageTarget["webSocketDebuggerUrl"]?.jsonPrimitive?.content ?: return null
        val cdpReply = sendCdpCommand(wsUrl, """{"id":1,"method":"Network.getAllCookies"}""") ?: return null

        val cookiesArr = json.parseToJsonElement(cdpReply)
            .jsonObject["result"]
            ?.jsonObject?.get("cookies")
            ?.jsonArray ?: return null

        val ytCookies = LinkedHashMap<String, String>()
        for (cEl in cookiesArr) {
            val cObj = cEl.jsonObject
            val domain = cObj["domain"]?.jsonPrimitive?.content.orEmpty().lowercase()
            if (!domain.endsWith("youtube.com")) continue
            val name = cObj["name"]?.jsonPrimitive?.content.orEmpty()
            val value = cObj["value"]?.jsonPrimitive?.content.orEmpty()
            if (name.isNotBlank()) {
                ytCookies[name] = value
            }
        }

        if (AUTH_COOKIE_NAMES.none { it in ytCookies }) return null
        return ytCookies.entries.joinToString("; ") { (k, v) -> "$k=$v" }
    }

    private fun closeBrowserViaCdp(port: Int) {
        val verReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:$port/json/version"))
            .timeout(Duration.ofSeconds(1))
            .GET()
            .build()
        val resp = http.send(verReq, HttpResponse.BodyHandlers.ofString())
        if (resp.statusCode() != 200) return
        val wsUrl = json.parseToJsonElement(resp.body()).jsonObject["webSocketDebuggerUrl"]?.jsonPrimitive?.content ?: return
        sendCdpCommand(wsUrl, """{"id":2,"method":"Browser.close"}""")
    }

    private fun sendCdpCommand(wsUrl: String, payload: String): String? {
        val future = CompletableFuture<String?>()
        val buf = StringBuilder()
        val ws = http.newWebSocketBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .buildAsync(
                URI.create(wsUrl),
                object : WebSocket.Listener {
                    override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                        buf.append(data)
                        if (last) {
                            future.complete(buf.toString())
                        } else {
                            webSocket.request(1)
                        }
                        return null
                    }

                    override fun onBinary(webSocket: WebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*>? = null
                    override fun onError(webSocket: WebSocket, error: Throwable) {
                        future.complete(null)
                    }
                },
            ).get(2, TimeUnit.SECONDS)

        return try {
            ws.sendText(payload, true).get(2, TimeUnit.SECONDS)
            ws.request(1)
            future.get(3, TimeUnit.SECONDS)
        } finally {
            runCatching { ws.sendClose(WebSocket.NORMAL_CLOSURE, "done") }
        }
    }
}
