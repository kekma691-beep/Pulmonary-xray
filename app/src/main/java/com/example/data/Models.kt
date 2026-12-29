package com.example.data

import com.example.ui.theme.AccentPalette

enum class AppTab(val labelRu: String) {
    HOME("Главная"),
    SERVERS("Серверы"),
    ROUTES("Маршруты"),
    SETTINGS("Настройки"),
}

enum class ConnectionStatus(val labelRu: String) {
    DISCONNECTED("Отключено"),
    CONNECTING("Подключение..."),
    CONNECTED("Подключено"),
    ERROR("Ошибка подключения"),
}

enum class RoutingMode(val id: String, val labelRu: String, val shortRu: String) {
    RULE("rule", "Правила (Rule)", "Правила"),
    GLOBAL("global", "Глобальный (Global)", "Глобальный"),
    DIRECT("direct", "Прямой (Direct)", "Прямой");

    companion object {
        fun fromId(id: String?): RoutingMode = entries.firstOrNull { it.id == id } ?: RULE
    }
}

enum class CoreMode(val id: String, val labelRu: String, val shortRu: String) {
    EMBEDDED_CORE("embedded_core", "Xray-core (TUN)", "TUN+Core"),
    TUN_ONLY("tun_only", "TUN (без .aar)", "TUN"),
    LOCAL_API("local_api", "Локальный API", "API");

    companion object {
        fun fromId(id: String?): CoreMode = entries.firstOrNull { it.id == id } ?: TUN_ONLY
    }
}

enum class DohProvider(val id: String, val labelRu: String, val url: String) {
    CLOUDFLARE("cloudflare", "Cloudflare", "https://1.1.1.1/dns-query"),
    GOOGLE("google", "Google", "https://8.8.8.8/dns-query"),
    QUAD9("quad9", "Quad9", "https://9.9.9.9/dns-query");

    companion object {
        fun fromId(id: String?): DohProvider = entries.firstOrNull { it.id == id } ?: CLOUDFLARE
    }
}

enum class SplitTunnelMode(val id: String, val labelRu: String) {
    BYPASS("bypass", "В обход VPN"),
    ONLY_VPN("only_vpn", "Только через VPN");

    companion object {
        fun fromId(id: String?): SplitTunnelMode = entries.firstOrNull { it.id == id } ?: BYPASS
    }
}

data class ServerNode(
    val id: String,
    val subscriptionId: String,
    val name: String,
    val flagEmoji: String,
    val countryCode: String,
    val protocol: String = "VLESS",
    val uuid: String,
    val address: String,
    val port: Int,
    val security: String = "reality",
    val transport: String = "tcp",
    val sni: String = "",
    val fingerprint: String = "chrome",
    val publicKey: String = "",
    val shortId: String = "",
    val path: String = "",
    val host: String = "",
    val flow: String = "",
    val serviceName: String = "",
    val xhttpMode: String = "auto",
    val rawUri: String = "",
    val pingMs: Int? = null,
    val isTimeout: Boolean = false,
)

enum class UserAgentProfile(
    val id: String,
    val labelRu: String,
    val headerValue: String,
) {
    HAPP("happ", "Happ", "Happ/3.1.0 (Android; Android 15; arm64-v8a)"),
    V2RAYNG("v2rayng", "v2rayNG", "v2rayNG/1.9.16 (Android)"),
    NEKOBOX("nekobox", "NekoBox", "NekoBox/1.3.4 (Android)"),
    SINGBOX("singbox", "Sing-box", "SFA/1.10.3 (Android; sing-box)");

    companion object {
        fun fromId(id: String?): UserAgentProfile =
            entries.firstOrNull { it.id == id } ?: HAPP
    }
}

data class SubscriptionGroup(
    val id: String,
    val name: String,
    val url: String = "",
    val usedTrafficGb: Double = 0.0,
    val totalTrafficGb: Double = 100.0,
    val expiresAtLabel: String = "Бессрочно",
    val isExpanded: Boolean = true,
    val lastUpdatedLabel: String = "Сегодня",
    val isDemo: Boolean = false,
)

data class AppRuleEntry(
    val id: String,
    val name: String,
    val packageName: String,
    val category: String,
    val selected: Boolean,
    val isCustom: Boolean = false,
)

data class RoutingConfig(
    val mode: RoutingMode = RoutingMode.RULE,
    val bypassRu: Boolean = true,
    val blockAds: Boolean = true,
    val blockQuic: Boolean = true,
    val smartDnsEnabled: Boolean = true,
    val dohProvider: DohProvider = DohProvider.CLOUDFLARE,
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.BYPASS,
    val splitApps: List<AppRuleEntry> = defaultSplitApps(),
)

data class AppSettings(
    val darkTheme: Boolean = true,
    val palette: AccentPalette = AccentPalette.LAVENDER,
    val hapticFeedback: Boolean = true,
    val compactCards: Boolean = false,
    val localApiUrl: String = "http://127.0.0.1:9090",
    val preferLocalApi: Boolean = false,
    val xrayVersion: String = "Xray-core v25.3.6",
    val userAgentProfile: UserAgentProfile = UserAgentProfile.HAPP,
    val deviceHwid: String = "",
)

data class TrafficPoint(
    val downloadKbps: Float,
    val uploadKbps: Float,
)

data class PersistedAppState(
    val subscriptions: List<SubscriptionGroup>,
    val servers: List<ServerNode>,
    val activeServerId: String?,
    val routing: RoutingConfig,
    val settings: AppSettings,
)

fun defaultSplitApps(): List<AppRuleEntry> = listOf(
    AppRuleEntry("app_tg", "Telegram", "org.telegram.messenger", "Мессенджеры", selected = false),
    AppRuleEntry("app_yt", "YouTube", "com.google.android.youtube", "Видео", selected = false),
    AppRuleEntry("app_banks", "Банки (Сбер / Т-Банк / Альфа)", "ru.sberbankmobile", "Банки", selected = true),
    AppRuleEntry("app_gosuslugi", "Госуслуги", "ru.rostel", "Госсервисы", selected = true),
    AppRuleEntry("app_browsers", "Браузеры (Chrome / Firefox)", "com.android.chrome", "Браузеры", selected = false),
    AppRuleEntry("app_games", "Игры (Steam / Brawl Stars)", "com.valvesoftware.android.steam.community", "Игры", selected = false),
    AppRuleEntry("app_social", "Соцсети (X / Instagram / VK)", "com.vkontakte.android", "Соцсети", selected = false),
    AppRuleEntry("app_maps", "Навигация и такси", "ru.yandex.yandexmaps", "Сервисы", selected = true),
    AppRuleEntry("app_market", "Маркетплейсы (Ozon / WB)", "ru.ozon.app.android", "Покупки", selected = true),
)
