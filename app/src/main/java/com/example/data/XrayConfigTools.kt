package com.example.data

import android.net.Uri
import android.util.Base64
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.example.ui.theme.SemanticColors
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.UUID

object XrayConfigTools {

    private data class CountryHint(
        val keywords: List<String>,
        val flag: String,
        val code: String,
    )

    private val countryHints = listOf(
        CountryHint(listOf("нидерланд", "amsterdam", "ams", "netherlands", ".nl", "nl-"), "🇳🇱", "NL"),
        CountryHint(listOf("герман", "frankfurt", "berlin", "germany", "fra", ".de", "de-"), "🇩🇪", "DE"),
        CountryHint(listOf("финлянд", "helsinki", "finland", "hel", ".fi", "fi-"), "🇫🇮", "FI"),
        CountryHint(listOf("сша", "usa", "us-", "new york", "nyc", "los angeles", "lax", "dallas", ".us"), "🇺🇸", "US"),
        CountryHint(listOf("польш", "warsaw", "poland", "waw", ".pl", "pl-"), "🇵🇱", "PL"),
        CountryHint(listOf("швец", "stockholm", "sweden", "arn", ".se", "se-"), "🇸🇪", "SE"),
        CountryHint(listOf("великобрит", "london", "uk", ".gb", "gb-"), "🇬🇧", "GB"),
        CountryHint(listOf("франц", "paris", "france", ".fr", "fr-"), "🇫🇷", "FR"),
        CountryHint(listOf("швейцар", "zurich", "switzerland", ".ch", "ch-"), "🇨🇭", "CH"),
        CountryHint(listOf("сингапур", "singapore", "sgp", ".sg", "sg-"), "🇸🇬", "SG"),
        CountryHint(listOf("япон", "tokyo", "japan", "nrt", ".jp", "jp-"), "🇯🇵", "JP"),
        CountryHint(listOf("казахст", "almaty", "astana", "kazakhstan", ".kz", "kz-"), "🇰🇿", "KZ"),
        CountryHint(listOf("турц", "istanbul", "turkey", "ist", ".tr", "tr-"), "🇹🇷", "TR"),
        CountryHint(listOf("латв", "riga", "latvia", ".lv", "lv-"), "🇱🇻", "LV"),
        CountryHint(listOf("эстон", "tallinn", "estonia", ".ee", "ee-"), "🇪🇪", "EE"),
        CountryHint(listOf("канад", "toronto", "canada", ".ca", "ca-"), "🇨🇦", "CA"),
        CountryHint(listOf("росс", "moscow", "spb", "russia", ".ru", "ru-"), "🇷🇺", "RU"),
        CountryHint(listOf("австр", "vienna", "austria", ".at", "at-"), "🇦🇹", "AT"),
        CountryHint(listOf("чех", "prague", "czech", ".cz", "cz-"), "🇨🇿", "CZ"),
        CountryHint(listOf("испан", "madrid", "spain", ".es", "es-"), "🇪🇸", "ES"),
        CountryHint(listOf("оаэ", "dubai", "uae", ".ae", "ae-"), "🇦🇪", "AE"),
    )

    fun detectCountry(name: String, host: String): Pair<String, String> {
        val haystack = "${name.lowercase()} ${host.lowercase()}"
        val matched = countryHints.firstOrNull { hint ->
            hint.keywords.any { kw -> haystack.contains(kw) }
        }
        return if (matched != null) matched.flag to matched.code else "🌐" to "GL"
    }

    fun decodeBase64Flexible(raw: String): String? {
        val cleaned = raw.trim().replace("\n", "").replace("\r", "").replace(" ", "")
        if (cleaned.length < 16 || cleaned.startsWith("vless://", ignoreCase = true)) return null
        val padded = when (cleaned.length % 4) {
            2 -> "$cleaned=="
            3 -> "$cleaned="
            else -> cleaned
        }
        return runCatching {
            val flags = if (padded.contains('-') || padded.contains('_')) {
                Base64.URL_SAFE or Base64.NO_WRAP
            } else {
                Base64.DEFAULT
            }
            val decoded = String(Base64.decode(padded, flags), Charsets.UTF_8)
            if (decoded.contains("://")) decoded else null
        }.getOrNull()
    }

    fun parseBulkInput(input: String, subscriptionId: String): List<ServerNode> {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return emptyList()

        val expandedText = if (!trimmed.contains("vless://", ignoreCase = true)) {
            decodeBase64Flexible(trimmed) ?: trimmed
        } else {
            trimmed
        }

        return expandedText
            .lines()
            .map { it.trim() }
            .filter { it.startsWith("vless://", ignoreCase = true) }
            .mapNotNull { parseVlessUri(it, subscriptionId) }
    }

    fun parseVlessUri(rawUri: String, subscriptionId: String): ServerNode? {
        return runCatching {
            val trimmed = rawUri.trim()
            if (!trimmed.startsWith("vless://", ignoreCase = true)) return null

            val hashIndex = trimmed.indexOf('#')
            val withoutFragment = if (hashIndex >= 0) trimmed.substring(0, hashIndex) else trimmed
            val rawName = if (hashIndex >= 0) {
                URLDecoder.decode(trimmed.substring(hashIndex + 1), "UTF-8").trim()
            } else {
                ""
            }

            val withoutScheme = withoutFragment.substring("vless://".length)
            val atIndex = withoutScheme.indexOf('@')
            if (atIndex <= 0) return null

            val uuid = withoutScheme.substring(0, atIndex).trim()
            if (uuid.isEmpty()) return null

            val afterAt = withoutScheme.substring(atIndex + 1)
            val queryIndex = afterAt.indexOf('?')
            val hostPort = if (queryIndex >= 0) afterAt.substring(0, queryIndex) else afterAt
            val queryString = if (queryIndex >= 0) afterAt.substring(queryIndex + 1) else ""

            val (address, port) = parseHostPort(hostPort)
            if (address.isBlank() || port <= 0) return null

            val params = parseQueryParams(queryString)
            val rawType = (params["type"] ?: "tcp").lowercase()
            val transport = when (rawType) {
                "splithttp" -> "xhttp"
                else -> rawType
            }
            val security = (params["security"] ?: "none").lowercase()
            val sni = params["sni"] ?: ""
            val fp = params["fp"] ?: "chrome"
            val pbk = params["pbk"] ?: ""
            val sid = params["sid"] ?: ""
            val path = params["path"] ?: ""
            val host = params["host"] ?: ""
            val flow = params["flow"] ?: ""
            val serviceName = params["serviceName"] ?: ""
            val xhttpMode = params["mode"] ?: "auto"

            val finalName = rawName.ifBlank { "${address}:${port}" }
            val (flag, code) = detectCountry(finalName, address)

            ServerNode(
                id = "srv_${UUID.randomUUID().toString().take(8)}",
                subscriptionId = subscriptionId,
                name = cleanDisplayName(finalName),
                flagEmoji = flag,
                countryCode = code,
                protocol = "VLESS",
                uuid = uuid,
                address = address,
                port = port,
                security = security,
                transport = transport,
                sni = sni,
                fingerprint = fp,
                publicKey = pbk,
                shortId = sid,
                path = path,
                host = host,
                flow = flow,
                serviceName = serviceName,
                xhttpMode = xhttpMode,
                rawUri = trimmed,
                pingMs = null,
                isTimeout = false,
            )
        }.getOrNull()
    }

    private fun parseHostPort(hostPort: String): Pair<String, Int> {
        val clean = hostPort.trim().removeSuffix("/")
        return if (clean.startsWith("[")) {
            val endBracket = clean.indexOf(']')
            val host = clean.substring(1, endBracket)
            val portStr = clean.substringAfter("]:", "443")
            host to (portStr.toIntOrNull() ?: 443)
        } else {
            val lastColon = clean.lastIndexOf(':')
            if (lastColon > 0) {
                val host = clean.substring(0, lastColon)
                val port = clean.substring(lastColon + 1).toIntOrNull() ?: 443
                host to port
            } else {
                clean to 443
            }
        }
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        query.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault(pair.substring(0, idx))
                val value = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault(pair.substring(idx + 1))
                result[key] = value
            }
        }
        return result
    }

    private fun cleanDisplayName(raw: String): String {
        // Strip duplicate leading flag emoji if present so card badge stays uniform
        return raw.replace(Regex("^[\\uD83C-\\uDBFF\\uDC00-\\uDFFF\\s]+"), "").ifBlank { raw }
    }

    fun generateXrayJson(server: ServerNode, routing: RoutingConfig): String {
        return com.example.vpn.XrayConfigGenerator.generate(server, routing)
    }

    private val jsonTokenRegex = Regex(
        """("(?:\\.|[^"\\])*")\s*:|("(?:\\.|[^"\\])*")|(\b-?\d+(?:\.\d+)?\b)|(\btrue\b|\bfalse\b|\bnull\b)|([\{\}\[\],:])"""
    )

    fun highlightJson(json: String, colors: SemanticColors): AnnotatedString {
        return buildAnnotatedString {
            append(json)
            jsonTokenRegex.findAll(json).forEach { match ->
                val range = match.range
                val color = when {
                    match.groups[1] != null -> {
                        val keyEnd = match.groups[1]!!.range.last + 1
                        addStyle(SpanStyle(color = colors.jsonKey), range.first, keyEnd)
                        addStyle(SpanStyle(color = colors.jsonPunctuation), keyEnd, range.last + 1)
                        return@forEach
                    }
                    match.groups[2] != null -> colors.jsonString
                    match.groups[3] != null -> colors.jsonNumber
                    match.groups[4] != null -> colors.jsonBoolean
                    else -> colors.jsonPunctuation
                }
                addStyle(SpanStyle(color = color), range.first, range.last + 1)
            }
        }
    }

    fun formatTrafficBytes(bytes: Long): String {
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format("%.2f ГБ", gb)
            mb >= 1.0 -> String.format("%.1f МБ", mb)
            else -> String.format("%.0f КБ", kb.coerceAtLeast(0.0))
        }
    }

    fun formatSpeedKbps(kbps: Float): String {
        return if (kbps >= 1024f) {
            String.format("%.2f МБ/с", kbps / 1024f)
        } else {
            String.format("%.0f КБ/с", kbps.coerceAtLeast(0f))
        }
    }

    fun formatDuration(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return String.format("%02d:%02d:%02d", h, m, s)
    }

    fun buildSafeUrl(url: String): String = runCatching { Uri.parse(url).toString() }.getOrDefault(url)
}
