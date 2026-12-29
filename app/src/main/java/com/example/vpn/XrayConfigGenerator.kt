package com.example.vpn

import com.example.data.DohProvider
import com.example.data.RoutingConfig
import com.example.data.RoutingMode
import com.example.data.ServerNode
import com.example.data.SplitTunnelMode
import org.json.JSONArray
import org.json.JSONObject

/**
 * Generates a complete, valid Xray-core JSON configuration for SOCKS5/HTTP inbounds,
 * VLESS outbounds (Reality / TLS / None over TCP / WS / gRPC / XHTTP), DoH DNS, and routing rules.
 */
object XrayConfigGenerator {

    fun dnsBootstrapIp(provider: DohProvider): String = when (provider) {
        DohProvider.CLOUDFLARE -> "1.1.1.1"
        DohProvider.GOOGLE -> "8.8.8.8"
        DohProvider.QUAD9 -> "9.9.9.9"
    }

    fun generate(
        server: ServerNode,
        routing: RoutingConfig,
        socksPort: Int = 10808,
        httpPort: Int = 10809,
    ): String {
        val root = JSONObject()

        root.put(
            "log",
            JSONObject()
                .put("loglevel", "warning")
                .put("access", "")
                .put("error", "")
        )

        root.put("dns", buildDnsBlock(routing))
        root.put("inbounds", buildInboundsBlock(socksPort, httpPort))
        root.put("outbounds", buildOutboundsBlock(server))
        root.put("routing", buildRoutingBlock(routing))

        return root.toString(2)
    }

    private fun buildDnsBlock(routing: RoutingConfig): JSONObject {
        val servers = JSONArray()
        if (routing.smartDnsEnabled) {
            servers.put(routing.dohProvider.url)
            if (routing.bypassRu) {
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
        val userObj = JSONObject()
            .put("id", server.uuid)
            .put("encryption", "none")
            .put("level", 8)
        if (server.flow.isNotBlank()) {
            userObj.put("flow", server.flow)
        }

        val streamSettings = JSONObject()
            .put("network", server.transport.lowercase())
            .put("security", server.security.lowercase())

        when (server.security.lowercase()) {
            "reality" -> {
                streamSettings.put(
                    "realitySettings",
                    JSONObject()
                        .put("show", false)
                        .put("fingerprint", server.fingerprint.ifBlank { "chrome" })
                        .put("serverName", server.sni.ifBlank { server.address })
                        .put("publicKey", server.publicKey)
                        .put("shortId", server.shortId)
                        .put("spiderX", "/")
                )
            }
            "tls" -> {
                streamSettings.put(
                    "tlsSettings",
                    JSONObject()
                        .put("serverName", server.sni.ifBlank { server.address })
                        .put("fingerprint", server.fingerprint.ifBlank { "chrome" })
                        .put("allowInsecure", false)
                        .put("alpn", JSONArray().put("h2").put("http/1.1"))
                )
            }
        }

        when (server.transport.lowercase()) {
            "xhttp", "splithttp" -> {
                val xhttp = JSONObject()
                    .put("path", server.path.ifBlank { "/" })
                    .put("mode", server.xhttpMode.ifBlank { "auto" })
                if (server.host.isNotBlank()) xhttp.put("host", server.host)
                streamSettings.put("xhttpSettings", xhttp)
            }
            "ws" -> {
                val ws = JSONObject().put("path", server.path.ifBlank { "/" })
                if (server.host.isNotBlank()) {
                    ws.put("headers", JSONObject().put("Host", server.host))
                }
                streamSettings.put("wsSettings", ws)
            }
            "grpc" -> {
                streamSettings.put(
                    "grpcSettings",
                    JSONObject()
                        .put("serviceName", server.serviceName.ifBlank { "grpc" })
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
                            .put("address", server.address)
                            .put("port", server.port)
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

    private fun buildRoutingBlock(routing: RoutingConfig): JSONObject {
        val rules = JSONArray()

        if (routing.blockAds) {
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
                rules.put(
                    JSONObject()
                        .put("type", "field")
                        .put("ip", JSONArray().put("geoip:private"))
                        .put("outboundTag", "direct")
                )
                rules.put(
                    JSONObject()
                        .put("type", "field")
                        .put("port", "0-65535")
                        .put("outboundTag", "proxy")
                )
            }
            RoutingMode.RULE -> {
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

        val selectedPackages = routing.splitApps.filter { it.selected }.map { it.packageName }
        if (selectedPackages.isNotEmpty()) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("process", JSONArray(selectedPackages))
                    .put(
                        "outboundTag",
                        if (routing.splitTunnelMode == SplitTunnelMode.BYPASS) "direct" else "proxy"
                    )
            )
        }

        return JSONObject()
            .put("domainStrategy", "IPIfNonMatch")
            .put("rules", rules)
    }
}
