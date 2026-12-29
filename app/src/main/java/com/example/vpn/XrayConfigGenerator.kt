package com.example.vpn

import com.example.data.DohProvider
import com.example.data.RoutingConfig
import com.example.data.RoutingMode
import com.example.data.ServerNode
import org.json.JSONArray
import org.json.JSONObject

/**
 * Generates a complete, valid Xray-core v25/v26 JSON configuration for SOCKS5/HTTP inbounds,
 * VLESS outbounds (Reality / TLS / None over TCP / WS / gRPC / XHTTP), DoH DNS, and routing rules.
 */
object XrayConfigGenerator {

    fun dnsBootstrapIp(provider: DohProvider): String = when (provider) {
        DohProvider.CLOUDFLARE -> "1.1.1.1"
        DohProvider.GOOGLE -> "8.8.8.8"
        DohProvider.QUAD9 -> "9.9.9.9"
    }

    /**
     * Validates critical VLESS / REALITY fields before passing the config to libv2ray.aar.
     * Returns a Russian error description if invalid, or null if valid.
     */
    fun validateServer(server: ServerNode): String? {
        if (server.address.trim().isEmpty()) {
            return "Не указан адрес сервера"
        }
        if (server.port !in 1..65535) {
            return "Некорректный порт сервера: ${server.port}"
        }
        if (server.uuid.trim().isEmpty()) {
            return "Не указан UUID пользователя для VLESS"
        }
        if (server.security.equals("reality", ignoreCase = true) && server.publicKey.trim().isEmpty()) {
            return "Для REALITY требуется publicKey (pbk)"
        }
        return null
    }

    fun generate(
        server: ServerNode,
        routing: RoutingConfig,
        socksPort: Int = 10808,
        httpPort: Int = 10809,
        includeGeoRules: Boolean = true,
    ): String {
        val root = JSONObject()

        root.put("log", JSONObject().put("loglevel", "warning"))
        root.put("stats", JSONObject())
        root.put(
            "policy",
            JSONObject().put(
                "system",
                JSONObject()
                    .put("statsOutboundUplink", true)
                    .put("statsOutboundDownlink", true)
            )
        )
        root.put("dns", buildDnsBlock(routing, includeGeoRules))
        root.put("inbounds", buildInboundsBlock(socksPort, httpPort))
        root.put("outbounds", buildOutboundsBlock(server))
        root.put("routing", buildRoutingBlock(routing, includeGeoRules))

        return root.toString(2)
    }

    private fun buildDnsBlock(routing: RoutingConfig, includeGeoRules: Boolean): JSONObject {
        val servers = JSONArray()
        if (routing.smartDnsEnabled) {
            servers.put(routing.dohProvider.url)
            if (routing.bypassRu && includeGeoRules) {
                servers.put(
                    JSONObject()
                        .put("address", "77.88.8.8")
                        .put("port", 53)
                        .put("domains", JSONArray().put("geosite:category-ru"))
                )
            }
        } else {
            servers.put(dnsBootstrapIp(routing.dohProvider))
        }
        return JSONObject()
            .put("servers", servers)
            .put("queryStrategy", "UseIPv4")
    }

    private fun buildInboundsBlock(socksPort: Int, httpPort: Int): JSONArray {
        val sniffing = JSONObject()
            .put("enabled", true)
            .put("destOverride", JSONArray().put("http").put("tls").put("quic"))
            .put("routeOnly", false)

        val socks = JSONObject()
            .put("tag", "socks")
            .put("port", socksPort)
            .put("listen", "127.0.0.1")
            .put("protocol", "socks")
            .put(
                "settings",
                JSONObject()
                    .put("auth", "noauth")
                    .put("udp", true)
                    .put("userLevel", 8)
            )
            .put("sniffing", sniffing)

        val http = JSONObject()
            .put("tag", "http")
            .put("port", httpPort)
            .put("listen", "127.0.0.1")
            .put("protocol", "http")
            .put("settings", JSONObject().put("userLevel", 8))

        return JSONArray().put(socks).put(http)
    }

    private fun buildOutboundsBlock(server: ServerNode): JSONArray {
        val address = server.address.trim()
        val uuid = server.uuid.trim()
        val security = server.security.trim().lowercase().ifBlank { "none" }
        val transport = server.transport.trim().lowercase().ifBlank { "tcp" }
        val sni = server.sni.trim().ifBlank { address }
        val fingerprint = server.fingerprint.trim().ifBlank { "chrome" }
        val publicKey = server.publicKey.trim()
        val shortId = server.shortId.trim()
        val path = server.path.trim().ifBlank { "/" }
        val host = server.host.trim()
        val flow = server.flow.trim()
        val serviceName = server.serviceName.trim().ifBlank { "grpc" }
        val xhttpMode = server.xhttpMode.trim().ifBlank { "auto" }

        val userObj = JSONObject()
            .put("id", uuid)
            .put("encryption", "none")
            .put("level", 8)

        // Xray-core only permits XTLS Vision flow over TCP with TLS or REALITY
        if (flow.isNotEmpty() && transport == "tcp" && (security == "reality" || security == "tls")) {
            userObj.put("flow", flow)
        }

        val streamSettings = JSONObject()
            .put("network", if (transport == "splithttp") "xhttp" else transport)
            .put("security", security)

        when (security) {
            "reality" -> {
                val realityObj = JSONObject()
                    .put("show", false)
                    .put("fingerprint", fingerprint)
                    .put("serverName", sni)
                    .put("publicKey", publicKey)
                    .put("shortId", shortId)
                    .put("spiderX", "/")
                streamSettings.put("realitySettings", realityObj)
            }
            "tls" -> {
                // Note: allowInsecure was permanently removed in Xray-core v26
                val tlsObj = JSONObject()
                    .put("serverName", sni)
                    .put("fingerprint", fingerprint)
                    .put("alpn", JSONArray().put("h2").put("http/1.1"))
                streamSettings.put("tlsSettings", tlsObj)
            }
        }

        when (transport) {
            "xhttp", "splithttp" -> {
                val xhttp = JSONObject()
                    .put("path", path)
                    .put("mode", xhttpMode)
                if (host.isNotEmpty()) {
                    xhttp.put("host", host)
                }
                streamSettings.put("xhttpSettings", xhttp)
            }
            "ws" -> {
                val ws = JSONObject().put("path", path)
                if (host.isNotEmpty()) {
                    ws.put("headers", JSONObject().put("Host", host))
                }
                streamSettings.put("wsSettings", ws)
            }
            "grpc" -> {
                streamSettings.put(
                    "grpcSettings",
                    JSONObject()
                        .put("serviceName", serviceName)
                        .put("multiMode", true)
                )
            }
            "tcp" -> {
                streamSettings.put(
                    "tcpSettings",
                    JSONObject().put("header", JSONObject().put("type", "none"))
                )
            }
        }

        val proxy = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "vless")
            .put(
                "settings",
                JSONObject().put(
                    "vnext",
                    JSONArray().put(
                        JSONObject()
                            .put("address", address)
                            .put("port", server.port.coerceIn(1, 65535))
                            .put("users", JSONArray().put(userObj))
                    )
                )
            )
            .put("streamSettings", streamSettings)
            .put("mux", JSONObject().put("enabled", false))

        val direct = JSONObject()
            .put("tag", "direct")
            .put("protocol", "freedom")
            .put("settings", JSONObject().put("domainStrategy", "UseIP"))

        val block = JSONObject()
            .put("tag", "block")
            .put("protocol", "blackhole")
            .put("settings", JSONObject().put("response", JSONObject().put("type", "http")))

        return JSONArray().put(proxy).put(direct).put(block)
    }

    private fun buildRoutingBlock(routing: RoutingConfig, includeGeoRules: Boolean): JSONObject {
        val rules = JSONArray()

        if (routing.blockAds && includeGeoRules) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("outboundTag", "block")
                    .put("domain", JSONArray().put("geosite:category-ads-all"))
            )
        }

        if (routing.blockQuic) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("network", "udp")
                    .put("port", "443")
                    .put("outboundTag", "block")
            )
        }

        when (routing.mode) {
            RoutingMode.DIRECT -> {
                rules.put(
                    JSONObject()
                        .put("type", "field")
                        .put("port", "0-65535")
                        .put("outboundTag", "direct")
                )
            }
            RoutingMode.GLOBAL -> {
                if (includeGeoRules) {
                    rules.put(
                        JSONObject()
                            .put("type", "field")
                            .put("ip", JSONArray().put("geoip:private"))
                            .put("outboundTag", "direct")
                    )
                }
                rules.put(
                    JSONObject()
                        .put("type", "field")
                        .put("port", "0-65535")
                        .put("outboundTag", "proxy")
                )
            }
            RoutingMode.RULE -> {
                if (includeGeoRules) {
                    rules.put(
                        JSONObject()
                            .put("type", "field")
                            .put("ip", JSONArray().put("geoip:private"))
                            .put("outboundTag", "direct")
                    )
                    if (routing.bypassRu) {
                        rules.put(
                            JSONObject()
                                .put("type", "field")
                                .put("domain", JSONArray().put("geosite:category-ru"))
                                .put("outboundTag", "direct")
                        )
                        rules.put(
                            JSONObject()
                                .put("type", "field")
                                .put("ip", JSONArray().put("geoip:ru"))
                                .put("outboundTag", "direct")
                        )
                    }
                }
            }
        }

        // Split Tunneling on Android is enforced at the OS level via VpnService.Builder
        // (addAllowedApplication / addDisallowedApplication) rather than Xray process rules.

        return JSONObject()
            .put("domainStrategy", "IPIfNonMatch")
            .put("rules", rules)
    }
}
