package com.example.data

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class BridgeStatus(
    val reachable: Boolean,
    val version: String? = null,
    val messageRu: String,
)

data class SubscriptionFetchResult(
    val body: String,
    val usedTrafficGb: Double? = null,
    val totalTrafficGb: Double? = null,
    val expiresAtLabel: String? = null,
)

data class TcpPingResult(
    val pingMs: Int?,
    val isTimeout: Boolean,
)

data class PublicIpResult(
    val ip: String,
    val viaProxy: Boolean,
)

class LocalBridgeClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(2000, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .writeTimeout(2500, TimeUnit.MILLISECONDS)
        .build()

    private val networkClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val socksIpClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", LOCAL_SOCKS_PORT)))
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .build()
    }

    private val httpProxyIpClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", LOCAL_HTTP_PORT)))
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Performs a real TCP handshake latency check against host:port with a 3000ms timeout.
     */
    suspend fun tcpPing(host: String, port: Int, timeoutMs: Int = 3000): TcpPingResult =
        withContext(Dispatchers.IO) {
            val cleanHost = host.trim()
            if (cleanHost.isEmpty() || port !in 1..65535) {
                return@withContext TcpPingResult(pingMs = null, isTimeout = true)
            }
            var socket: Socket? = null
            try {
                socket = Socket()
                val started = SystemClock.elapsedRealtime()
                socket.connect(InetSocketAddress(cleanHost, port), timeoutMs)
                val rtt = (SystemClock.elapsedRealtime() - started).toInt().coerceAtLeast(1)
                TcpPingResult(pingMs = rtt, isTimeout = false)
            } catch (_: Exception) {
                TcpPingResult(pingMs = null, isTimeout = true)
            } finally {
                runCatching { socket?.close() }
            }
        }

    /**
     * Queries the real outgoing public IP.
     * When [preferLocalProxy] is true, attempts local Xray SOCKS5 (127.0.0.1:10808) first,
     * then local HTTP proxy (127.0.0.1:10809), and falls back to direct query only if unavailable.
     */
    suspend fun fetchPublicIp(preferLocalProxy: Boolean = false): Result<PublicIpResult> =
        withContext(Dispatchers.IO) {
            if (preferLocalProxy) {
                queryIpWithClient(socksIpClient)?.let { ip ->
                    return@withContext Result.success(PublicIpResult(ip = ip, viaProxy = true))
                }
                queryIpWithClient(httpProxyIpClient)?.let { ip ->
                    return@withContext Result.success(PublicIpResult(ip = ip, viaProxy = true))
                }
            }
            val directIp = queryIpWithClient(networkClient)
            if (directIp != null) {
                Result.success(PublicIpResult(ip = directIp, viaProxy = false))
            } else {
                Result.failure(IllegalStateException("Сервисы определения IP недоступны"))
            }
        }

    private fun queryIpWithClient(client: OkHttpClient): String? {
        val ipify = runCatching {
            val req = Request.Builder()
                .url("https://api.ipify.org?format=json")
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                JSONObject(body).optString("ip").trim().ifBlank { null }
            }
        }.getOrNull()
        if (!ipify.isNullOrBlank()) return ipify

        return runCatching {
            val req = Request.Builder()
                .url("https://ifconfig.me/ip")
                .header("User-Agent", "curl/8.4.0")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()?.trim()?.takeIf { it.isNotBlank() && it.length <= 45 }
            }
        }.getOrNull()
    }

    /**
     * Downloads subscription payload with Happ/v2rayNG/NekoBox/Sing-box User-Agent and HWID headers.
     */
    suspend fun fetchSubscription(
        url: String,
        userAgentHeader: String,
        deviceHwid: String,
    ): Result<SubscriptionFetchResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url(url.trim())
                    .header("User-Agent", userAgentHeader)
                    .header("X-HWID", deviceHwid)
                    .header("X-Device-OS", "Android")
                    .header("X-Ver-OS", "15")
                    .header("X-Device-Model", "Android Smartphone")
                    .header("Accept", "*/*")
                    .get()
                    .build()
                networkClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val body = resp.body?.string().orEmpty()
                    val userInfo = resp.header("Subscription-Userinfo")
                        ?: resp.header("subscription-userinfo")
                    val parsed = parseSubscriptionUserInfo(userInfo)
                    SubscriptionFetchResult(
                        body = body,
                        usedTrafficGb = parsed.usedGb,
                        totalTrafficGb = parsed.totalGb,
                        expiresAtLabel = parsed.expiresLabel,
                    )
                }
            }
        }

    private data class ParsedUserInfo(
        val usedGb: Double? = null,
        val totalGb: Double? = null,
        val expiresLabel: String? = null,
    )

    private fun parseSubscriptionUserInfo(header: String?): ParsedUserInfo {
        if (header.isNullOrBlank()) return ParsedUserInfo()
        val map = mutableMapOf<String, Long>()
        header.split(';').forEach { part ->
            val kv = part.trim().split('=')
            if (kv.size == 2) {
                kv[1].trim().toLongOrNull()?.let { value ->
                    map[kv[0].trim().lowercase(Locale.ROOT)] = value
                }
            }
        }
        val gbDivisor = 1024.0 * 1024.0 * 1024.0
        val upload = map["upload"] ?: 0L
        val download = map["download"] ?: 0L
        val total = map["total"]
        val expireSec = map["expire"]

        val usedGb = if (map.containsKey("upload") || map.containsKey("download")) {
            (upload + download) / gbDivisor
        } else null

        val totalGb = if (total != null && total > 0L) {
            total / gbDivisor
        } else null

        val expiresLabel = if (expireSec != null && expireSec > 0L) {
            val fmt = SimpleDateFormat("dd MMM yyyy", Locale.forLanguageTag("ru"))
            "до ${fmt.format(Date(expireSec * 1000L))}"
        } else null

        return ParsedUserInfo(usedGb = usedGb, totalGb = totalGb, expiresLabel = expiresLabel)
    }

    suspend fun probeEndpoint(baseUrl: String): BridgeStatus = withContext(Dispatchers.IO) {
        val clean = baseUrl.trim().trimEnd('/')
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            return@withContext BridgeStatus(
                reachable = false,
                messageRu = "Неверный адрес API (ожидается http://...)",
            )
        }
        runCatching {
            val req = Request.Builder().url("$clean/version").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    BridgeStatus(false, messageRu = "API ответил HTTP ${resp.code}")
                } else {
                    val body = resp.body?.string().orEmpty()
                    val version = runCatching {
                        val json = JSONObject(body)
                        json.optString("version").ifBlank { body.take(24) }
                    }.getOrDefault(body.take(24).ifBlank { "Xray API" })
                    BridgeStatus(
                        reachable = true,
                        version = version,
                        messageRu = "Подключено к локальному ядру ($version)",
                    )
                }
            }
        }.getOrElse {
            BridgeStatus(
                reachable = false,
                messageRu = "Локальный эндпоинт недоступен",
            )
        }
    }

    suspend fun sendConfig(baseUrl: String, xrayJson: String): Boolean = withContext(Dispatchers.IO) {
        val clean = baseUrl.trim().trimEnd('/')
        runCatching {
            val body = xrayJson.toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder().url("$clean/configs?force=true").put(body).build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    companion object {
        const val LOCAL_SOCKS_PORT = 10808
        const val LOCAL_HTTP_PORT = 10809
    }
}
