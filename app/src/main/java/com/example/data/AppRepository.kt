package com.example.data

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import com.example.ui.theme.AccentPalette
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class AppRepository(private val context: Context) {
    private val stateFile = File(context.filesDir, "pulse_xray_state.json")

    fun loadState(): PersistedAppState {
        val loaded = if (!stateFile.exists()) {
            createSeedState()
        } else {
            runCatching {
                deserialize(stateFile.readText(Charsets.UTF_8))
            }.getOrElse {
                createSeedState()
            }
        }
        // Guarantee a persistent unique device HWID is always populated
        val ensuredHwid = loaded.settings.deviceHwid.ifBlank { computeOrGenerateHwid() }
        val finalState = if (ensuredHwid != loaded.settings.deviceHwid) {
            loaded.copy(settings = loaded.settings.copy(deviceHwid = ensuredHwid))
        } else {
            loaded
        }
        saveState(finalState)
        return finalState
    }

    @SuppressLint("HardwareIds")
    private fun computeOrGenerateHwid(): String {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty().trim()

        val rawSeed = if (androidId.length >= 8 && androidId != "9774d56d682e549c") {
            "pulse-xray:$androidId"
        } else {
            "pulse-xray:${UUID.randomUUID()}"
        }

        val digest = MessageDigest.getInstance("SHA-256").digest(rawSeed.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun saveState(state: PersistedAppState) {
        runCatching {
            val temp = File(stateFile.parentFile, "${stateFile.name}.tmp")
            temp.writeText(serialize(state, indent = 0), Charsets.UTF_8)
            if (!temp.renameTo(stateFile)) {
                stateFile.writeText(temp.readText(Charsets.UTF_8), Charsets.UTF_8)
                temp.delete()
            }
        }
    }

    fun exportBackupJson(state: PersistedAppState): String = serialize(state, indent = 2)

    fun importBackupJson(rawJson: String): Result<PersistedAppState> = runCatching {
        val state = deserialize(rawJson)
        val ensuredHwid = state.settings.deviceHwid.ifBlank { computeOrGenerateHwid() }
        val finalState = state.copy(settings = state.settings.copy(deviceHwid = ensuredHwid))
        saveState(finalState)
        finalState
    }

    fun createSeedState(): PersistedAppState {
        val subMain = SubscriptionGroup(
            id = "sub_main",
            name = "Основная подписка",
            url = "https://sub.pulse-net.example/v2/main",
            usedTrafficGb = 42.6,
            totalTrafficGb = 150.0,
            expiresAtLabel = "до 14 мая 2027",
            isExpanded = true,
            lastUpdatedLabel = "2 мин назад",
            isDemo = true,
        )
        val subReserve = SubscriptionGroup(
            id = "sub_lte",
            name = "Резерв LTE",
            url = "https://edge.pulse-net.example/lte-pack",
            usedTrafficGb = 18.4,
            totalTrafficGb = 50.0,
            expiresAtLabel = "до 02 фев 2027",
            isExpanded = true,
            lastUpdatedLabel = "15 мин назад",
            isDemo = true,
        )

        val servers = listOf(
            ServerNode(
                id = "srv_nl_xhttp",
                subscriptionId = subMain.id,
                name = "Нидерланды — XHTTP Ultra",
                flagEmoji = "🇳🇱",
                countryCode = "NL",
                protocol = "VLESS",
                uuid = "a84e3c91-5d2f-4e1a-9b7c-12d84f60c301",
                address = "ams-x1.pulse-edge.net",
                port = 443,
                security = "reality",
                transport = "xhttp",
                sni = "www.cloudflare.com",
                fingerprint = "chrome",
                publicKey = "kQ9wE3rT7yU1iO5pA8sD2fG6hJ0kL4zX9cV3bN7mQ2w",
                shortId = "4f8a1c92",
                path = "/api/v3/stream",
                host = "ams-x1.pulse-edge.net",
                xhttpMode = "packet-up",
                rawUri = "vless://a84e3c91-5d2f-4e1a-9b7c-12d84f60c301@ams-x1.pulse-edge.net:443?encryption=none&security=reality&sni=www.cloudflare.com&fp=chrome&pbk=kQ9wE3rT7yU1iO5pA8sD2fG6hJ0kL4zX9cV3bN7mQ2w&sid=4f8a1c92&type=xhttp&path=%2Fapi%2Fv3%2Fstream&mode=packet-up#Нидерланды%20—%20XHTTP%20Ultra",
                pingMs = null,
            ),
            ServerNode(
                id = "srv_de_reality",
                subscriptionId = subMain.id,
                name = "Германия — Frankfurt Reality",
                flagEmoji = "🇩🇪",
                countryCode = "DE",
                protocol = "VLESS",
                uuid = "b71c2d04-9e3a-4b6f-8c1d-55a7e29b8d42",
                address = "fra-02.pulse-edge.net",
                port = 443,
                security = "reality",
                transport = "tcp",
                sni = "www.apple.com",
                fingerprint = "firefox",
                publicKey = "pL0mN8bV6cX4zZ2qW9eR7tY5uI3oP1aS8dF6gH4jK2k",
                shortId = "a1b2c3d4",
                flow = "xtls-rprx-vision",
                rawUri = "vless://b71c2d04-9e3a-4b6f-8c1d-55a7e29b8d42@fra-02.pulse-edge.net:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.apple.com&fp=firefox&pbk=pL0mN8bV6cX4zZ2qW9eR7tY5uI3oP1aS8dF6gH4jK2k&sid=a1b2c3d4&type=tcp#Германия%20—%20Frankfurt%20Reality",
                pingMs = null,
            ),
            ServerNode(
                id = "srv_fi_tcp",
                subscriptionId = subMain.id,
                name = "Финляндия — Helsinki Vision",
                flagEmoji = "🇫🇮",
                countryCode = "FI",
                protocol = "VLESS",
                uuid = "c92a5f11-3c8e-4d2b-a7e9-78c1d40e6f53",
                address = "hel-01.pulse-edge.net",
                port = 443,
                security = "reality",
                transport = "tcp",
                sni = "www.microsoft.com",
                fingerprint = "chrome",
                publicKey = "zX1cV3bN5mQ7wE9rT2yU4iO6pA8sD0fG1hJ3kL5qW7e",
                shortId = "7e20",
                flow = "xtls-rprx-vision",
                rawUri = "vless://c92a5f11-3c8e-4d2b-a7e9-78c1d40e6f53@hel-01.pulse-edge.net:443?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.microsoft.com&fp=chrome&pbk=zX1cV3bN5mQ7wE9rT2yU4iO6pA8sD0fG1hJ3kL5qW7e&sid=7e20&type=tcp#Финляндия%20—%20Helsinki%20Vision",
                pingMs = null,
            ),
            ServerNode(
                id = "srv_us_grpc",
                subscriptionId = subMain.id,
                name = "США — New York gRPC",
                flagEmoji = "🇺🇸",
                countryCode = "US",
                protocol = "VLESS",
                uuid = "d34b8e22-6a1f-4c9d-b0a2-99e4a12c7b64",
                address = "nyc-g1.pulse-edge.net",
                port = 443,
                security = "tls",
                transport = "grpc",
                sni = "nyc-g1.pulse-edge.net",
                fingerprint = "safari",
                serviceName = "pulse-grpc",
                rawUri = "vless://d34b8e22-6a1f-4c9d-b0a2-99e4a12c7b64@nyc-g1.pulse-edge.net:443?encryption=none&security=tls&sni=nyc-g1.pulse-edge.net&fp=safari&type=grpc&serviceName=pulse-grpc#США%20—%20New%20York%20gRPC",
                pingMs = null,
            ),
            ServerNode(
                id = "srv_pl_ws",
                subscriptionId = subReserve.id,
                name = "Польша — Warsaw CDN WS",
                flagEmoji = "🇵🇱",
                countryCode = "PL",
                protocol = "VLESS",
                uuid = "e56f1c33-8b4d-4e7a-9f1c-22b9c34d8a75",
                address = "waw-cdn.pulse-lte.net",
                port = 443,
                security = "tls",
                transport = "ws",
                sni = "waw-cdn.pulse-lte.net",
                fingerprint = "chrome",
                path = "/ws-edge",
                host = "waw-cdn.pulse-lte.net",
                rawUri = "vless://e56f1c33-8b4d-4e7a-9f1c-22b9c34d8a75@waw-cdn.pulse-lte.net:443?encryption=none&security=tls&sni=waw-cdn.pulse-lte.net&fp=chrome&type=ws&path=%2Fws-edge&host=waw-cdn.pulse-lte.net#Польша%20—%20Warsaw%20CDN%20WS",
                pingMs = null,
            ),
            ServerNode(
                id = "srv_sg_reality",
                subscriptionId = subReserve.id,
                name = "Сингапур — SGP Reality",
                flagEmoji = "🇸🇬",
                countryCode = "SG",
                protocol = "VLESS",
                uuid = "f78a9d44-2e6b-4f8c-a3d5-44c7e56f9b86",
                address = "sgp-01.pulse-lte.net",
                port = 8443,
                security = "reality",
                transport = "tcp",
                sni = "www.samsung.com",
                fingerprint = "random",
                publicKey = "mN1bV3cX5zA7sD9fG2hJ4kL6qW8eR0tY1uI3oP5zX7c",
                shortId = "9c04e1",
                rawUri = "vless://f78a9d44-2e6b-4f8c-a3d5-44c7e56f9b86@sgp-01.pulse-lte.net:8443?encryption=none&security=reality&sni=www.samsung.com&fp=random&pbk=mN1bV3cX5zA7sD9fG2hJ4kL6qW8eR0tY1uI3oP5zX7c&sid=9c04e1&type=tcp#Сингапур%20—%20SGP%20Reality",
                pingMs = null,
            ),
        )

        return PersistedAppState(
            subscriptions = listOf(subMain, subReserve),
            servers = servers,
            activeServerId = servers.first().id,
            routing = RoutingConfig(),
            settings = AppSettings(deviceHwid = computeOrGenerateHwid()),
        )
    }

    private fun serialize(state: PersistedAppState, indent: Int): String {
        val root = JSONObject()
        root.put("schemaVersion", 2)
        root.put("activeServerId", state.activeServerId ?: JSONObject.NULL)

        val subsArr = JSONArray()
        state.subscriptions.forEach { s ->
            subsArr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("url", s.url)
                    .put("usedTrafficGb", s.usedTrafficGb)
                    .put("totalTrafficGb", s.totalTrafficGb)
                    .put("expiresAtLabel", s.expiresAtLabel)
                    .put("isExpanded", s.isExpanded)
                    .put("lastUpdatedLabel", s.lastUpdatedLabel)
                    .put("isDemo", s.isDemo)
            )
        }
        root.put("subscriptions", subsArr)

        val serversArr = JSONArray()
        state.servers.forEach { n ->
            serversArr.put(
                JSONObject()
                    .put("id", n.id)
                    .put("subscriptionId", n.subscriptionId)
                    .put("name", n.name)
                    .put("flagEmoji", n.flagEmoji)
                    .put("countryCode", n.countryCode)
                    .put("protocol", n.protocol)
                    .put("uuid", n.uuid)
                    .put("address", n.address)
                    .put("port", n.port)
                    .put("security", n.security)
                    .put("transport", n.transport)
                    .put("sni", n.sni)
                    .put("fingerprint", n.fingerprint)
                    .put("publicKey", n.publicKey)
                    .put("shortId", n.shortId)
                    .put("path", n.path)
                    .put("host", n.host)
                    .put("flow", n.flow)
                    .put("serviceName", n.serviceName)
                    .put("xhttpMode", n.xhttpMode)
                    .put("rawUri", n.rawUri)
                    .put("pingMs", n.pingMs ?: JSONObject.NULL)
                    .put("isTimeout", n.isTimeout)
            )
        }
        root.put("servers", serversArr)

        val appsArr = JSONArray()
        state.routing.splitApps.forEach { a ->
            appsArr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("name", a.name)
                    .put("packageName", a.packageName)
                    .put("category", a.category)
                    .put("selected", a.selected)
                    .put("isCustom", a.isCustom)
            )
        }
        root.put(
            "routing",
            JSONObject()
                .put("mode", state.routing.mode.id)
                .put("bypassRu", state.routing.bypassRu)
                .put("blockAds", state.routing.blockAds)
                .put("blockQuic", state.routing.blockQuic)
                .put("smartDnsEnabled", state.routing.smartDnsEnabled)
                .put("dohProvider", state.routing.dohProvider.id)
                .put("splitTunnelMode", state.routing.splitTunnelMode.id)
                .put("splitApps", appsArr)
        )

        root.put(
            "settings",
            JSONObject()
                .put("darkTheme", state.settings.darkTheme)
                .put("palette", state.settings.palette.id)
                .put("hapticFeedback", state.settings.hapticFeedback)
                .put("compactCards", state.settings.compactCards)
                .put("localApiUrl", state.settings.localApiUrl)
                .put("preferLocalApi", state.settings.preferLocalApi)
                .put("xrayVersion", state.settings.xrayVersion)
                .put("userAgentProfile", state.settings.userAgentProfile.id)
                .put("deviceHwid", state.settings.deviceHwid)
        )

        return if (indent > 0) root.toString(indent) else root.toString()
    }

    private fun deserialize(rawJson: String): PersistedAppState {
        val root = JSONObject(rawJson)

        val subs = mutableListOf<SubscriptionGroup>()
        val subsArr = root.optJSONArray("subscriptions") ?: JSONArray()
        for (i in 0 until subsArr.length()) {
            val o = subsArr.getJSONObject(i)
            val id = o.getString("id")
            val defaultIsDemo = id == "sub_main" || id == "sub_lte"
            subs.add(
                SubscriptionGroup(
                    id = id,
                    name = o.optString("name", "Подписка"),
                    url = o.optString("url", ""),
                    usedTrafficGb = o.optDouble("usedTrafficGb", 0.0),
                    totalTrafficGb = o.optDouble("totalTrafficGb", 100.0).coerceAtLeast(1.0),
                    expiresAtLabel = o.optString("expiresAtLabel", "Бессрочно"),
                    isExpanded = o.optBoolean("isExpanded", true),
                    lastUpdatedLabel = o.optString("lastUpdatedLabel", "Сегодня"),
                    isDemo = o.optBoolean("isDemo", defaultIsDemo),
                )
            )
        }

        val servers = mutableListOf<ServerNode>()
        val serversArr = root.optJSONArray("servers") ?: JSONArray()
        for (i in 0 until serversArr.length()) {
            val o = serversArr.getJSONObject(i)
            servers.add(
                ServerNode(
                    id = o.getString("id"),
                    subscriptionId = o.optString("subscriptionId", subs.firstOrNull()?.id ?: "sub_main"),
                    name = o.optString("name", "Сервер"),
                    flagEmoji = o.optString("flagEmoji", "🌐"),
                    countryCode = o.optString("countryCode", "GL"),
                    protocol = o.optString("protocol", "VLESS"),
                    uuid = o.optString("uuid", ""),
                    address = o.optString("address", ""),
                    port = o.optInt("port", 443),
                    security = o.optString("security", "none"),
                    transport = o.optString("transport", "tcp"),
                    sni = o.optString("sni", ""),
                    fingerprint = o.optString("fingerprint", "chrome"),
                    publicKey = o.optString("publicKey", ""),
                    shortId = o.optString("shortId", ""),
                    path = o.optString("path", ""),
                    host = o.optString("host", ""),
                    flow = o.optString("flow", ""),
                    serviceName = o.optString("serviceName", ""),
                    xhttpMode = o.optString("xhttpMode", "auto"),
                    rawUri = o.optString("rawUri", ""),
                    pingMs = if (o.isNull("pingMs")) null else o.optInt("pingMs"),
                    isTimeout = o.optBoolean("isTimeout", false),
                )
            )
        }

        val rObj = root.optJSONObject("routing") ?: JSONObject()
        val appsArr = rObj.optJSONArray("splitApps")
        val apps = if (appsArr != null && appsArr.length() > 0) {
            buildList {
                for (i in 0 until appsArr.length()) {
                    val o = appsArr.getJSONObject(i)
                    add(
                        AppRuleEntry(
                            id = o.getString("id"),
                            name = o.optString("name", "Приложение"),
                            packageName = o.optString("packageName", ""),
                            category = o.optString("category", "Свое"),
                            selected = o.optBoolean("selected", false),
                            isCustom = o.optBoolean("isCustom", false),
                        )
                    )
                }
            }
        } else {
            defaultSplitApps()
        }

        val sObj = root.optJSONObject("settings") ?: JSONObject()
        val settings = AppSettings(
            darkTheme = sObj.optBoolean("darkTheme", true),
            palette = AccentPalette.fromId(sObj.optString("palette", "lavender")),
            hapticFeedback = sObj.optBoolean("hapticFeedback", true),
            compactCards = sObj.optBoolean("compactCards", false),
            localApiUrl = sObj.optString("localApiUrl", "http://127.0.0.1:9090"),
            preferLocalApi = sObj.optBoolean("preferLocalApi", false),
            xrayVersion = sObj.optString("xrayVersion", "Xray-core v25.3.6"),
            userAgentProfile = UserAgentProfile.fromId(sObj.optString("userAgentProfile", "happ")),
            deviceHwid = sObj.optString("deviceHwid", ""),
        )

        val activeId = if (root.isNull("activeServerId")) null else root.optString("activeServerId")

        return PersistedAppState(
            subscriptions = subs,
            servers = servers,
            activeServerId = activeId?.takeIf { id -> servers.any { it.id == id } }
                ?: servers.firstOrNull()?.id,
            routing = RoutingConfig(
                mode = RoutingMode.fromId(rObj.optString("mode", "rule")),
                bypassRu = rObj.optBoolean("bypassRu", true),
                blockAds = rObj.optBoolean("blockAds", true),
                blockQuic = rObj.optBoolean("blockQuic", true),
                smartDnsEnabled = rObj.optBoolean("smartDnsEnabled", true),
                dohProvider = DohProvider.fromId(rObj.optString("dohProvider", "cloudflare")),
                splitTunnelMode = SplitTunnelMode.fromId(rObj.optString("splitTunnelMode", "bypass")),
                splitApps = apps,
            ),
            settings = settings,
        )
    }
}
