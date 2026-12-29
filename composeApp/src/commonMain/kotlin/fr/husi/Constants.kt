package fr.husi

const val HUSI_REPOSITORY = "xchacha20-poly1305/husi"

/** Well-known UDS name under the core host dir (mirrors coresvc.Socket). */
const val CORE_SOCKET_NAME = "api.sock"

/**
 * PEM of the roots the user's certificate provider selects, under the external assets dir
 * (mirrors libcore.PluginCaFile). Plugins get it as `SSL_CERT_FILE`, and the remote control
 * client trusts exactly these roots.
 */
const val PLUGIN_CA_FILE = "plugin-ca.pem"

/**
 * Sideloaded custom root CA PEM under the external assets dir on Android
 * (mirrors libcore.customCaFile).
 */
const val CUSTOM_CA_FILE = "ca.pem"

const val LOG_FILE_NAME = "stderr.log"

const val CONNECTION_TEST_URL = "http://cp.cloudflare.com/"
const val NETWORK_QUALITY_CONFIG_URL = "https://mensura.cdn-apple.com/api/v1/gm/config"

// Note that nextcloud runs TCP without TLS on 443.
const val STUN_SERVERS = """turns:turn.matrix.org:443
turns:turn.cloudflare.com:443
turn:stun.nextcloud.com:443?transport=tcp
"""

// Actually no "auto" domain strategy. It is legacy "let the core decide",
// and every consumer strips it back to an empty strategy.
const val DOMAIN_STRATEGY_AUTO = "auto"

object Key {

    const val DB_PUBLIC = "configuration.db"
    const val DB_PROFILE = "sager_net.db"

    const val GENERAL_SETTINGS = "generalSettings"
    const val ROUTE_SETTINGS = "routeSettings"
    const val PROTOCOL_SETTINGS = "protocolSettings"
    const val DNS_SETTINGS = "dnsSettings"
    const val INBOUND_SETTINGS = "inboundSettings"
    const val MISC_SETTINGS = "miscSettings"
    const val NTP_SETTINGS = "ntpSettings"

    const val PERSIST_ACROSS_REBOOT = "isAutoConnect"

    const val REMEMBER_WINDOW_SIZE = "rememberWindowSize"
    const val WINDOW_WIDTH = "windowWidth"
    const val WINDOW_HEIGHT = "windowHeight"

    const val ADVANCED_FEATURES = "advancedFeatures"

    // Advanced feature keys. A feature that reveals one preference reuses that preference's key.
    const val ADVANCED_DEBUG = "debug"
    const val ADVANCED_TAILSCALE_SSH_SERVER = "tailscaleSSHServer"

    const val APP_THEME = "appTheme"
    const val NIGHT_THEME = "nightTheme"
    const val APP_LANGUAGE = "appLanguage"
    const val SERVICE_MODE = "serviceMode"
    const val MODE_VPN = "vpn"
    const val MODE_PROXY = "proxy"
    const val DEBUG_LISTEN = "debugListen"
    const val NETWORK_STRATEGY = "networkStrategy"

    const val REMOTE_DNS = "remoteDns"
    const val DIRECT_DNS = "directDns"
    const val MDNS = "mDNS"
    const val DOMAIN_STRATEGY_FOR_DIRECT = "domain_strategy_for_direct"
    const val DOMAIN_STRATEGY_FOR_SERVER = "domain_strategy_for_server"
    const val ENABLE_FAKE_DNS = "enableFakeDns"
    const val FAKE_DNS_FOR_ALL = "fakeDNSForAll"
    const val FAKE_DNS_RANGE_4 = "fakeDNSRange4"
    const val FAKE_DNS_RANGE_6 = "fakeDNSRange6"
    const val DNS_HOSTS = "dnsHosts"
    const val DNS_OPTIMISTIC_CACHE = "dnsOptimisticCache"

    const val PROXY_APPS = "proxyApps"
    const val UPDATE_PROXY_APPS_WHEN_INSTALL = "updateProxyAppsWhenInstall"
    const val BYPASS_MODE = "bypassMode"

    // const val INDIVIDUAL = "individual"
    const val PACKAGES = "packages"
    const val METERED_NETWORK = "meteredNetwork"
    const val NETWORK_INTERFACE_STRATEGY = "networkInterfaceStrategy"
    const val NETWORK_PREFERRED_INTERFACES = "networkPreferredInterfaces"
    const val FORCED_SEARCH_PROCESS = "forcedSearchProcess"
    const val RULES_PROVIDER = "rulesProvider"
    const val CUSTOM_RULE_PROVIDER = "customRuleProvider"
    const val ROUTE_ASSETS_AUTO_UPDATE_DELAY = "routeAssetsAutoUpdateDelay"
    const val ROUTE_ASSETS_LAST_UPDATED = "routeAssetsLastUpdated"

    const val BYPASS_LAN = "bypassLan"

    const val APPEND_HTTP_PROXY = "appendHttpProxy"
    const val SYSTEM_PROXY = "systemProxy"
    const val HTTP_PROXY_BYPASS = "httpProxyBypass"
    const val INBOUND_USERNAME = "inboundUsername"
    const val INBOUND_PASSWORD = "inboundPassword"
    const val ANCHOR_SSID = "anchorSSID"

    const val MIXED_PORT = "mixedPort"
    const val ALLOW_ACCESS = "allowAccess"
    const val LOCAL_NETWORK_PERMISSION_DENIAL_SHOWN = "localNetworkPermissionDenialShown"
    const val SHOW_GROUP_IN_NOTIFICATION = "showGroupInNotification"
    const val SPEED_INTERVAL = "speedInterval"
    const val SHOW_DIRECT_SPEED = "showDirectSpeed"
    const val LOCAL_DNS_PORT = "portLocalDns"

    const val AUTO_DETECT_IP = "autoDetectIP"
    const val IP_TEST_SERVERS = "ipTestServers"
    const val CONNECTION_TEST_URL = "connectionTestURL"
    const val CONNECTION_TEST_CONCURRENT = "connectionTestConcurrent"
    const val CONNECTION_TEST_TIMEOUT = "connectionTestTimeout"
    const val CONNECTION_TEST_UNIFIED_DELAY = "connectionTestUnifiedDelay"
    const val CONNECTION_TEST_IGNORE_HANDSHAKE_TIME = "connectionIgnoreHandshakeTime"

    const val SECURITY_ADVISORY = "securityAdvisory"
    const val DISABLE_TCP_KEEP_ALIVE = "disableTcpKeepAlive"
    const val TCP_KEEP_ALIVE_IDLE = "tcpKeepAliveIdle"
    const val TCP_KEEP_ALIVE_INTERVAL_0 = "tcpKeepAliveInterval0"
    const val LOG_LEVEL = "logLevel"
    const val LOG_MAX_LINE = "logMaxLine"
    const val LOG_TERMINAL_MODE = "logTerminalMode"
    const val MTU = "mtu"
    const val VPN_SESSION_NAME = "vpnSessionName"
    const val TUN_INTERFACE_NAME = "tunInterfaceName"
    const val TUN_STRICT_ROUTE = "tunStrictRoute"
    const val TUN_AUTO_REDIRECT = "tunAutoRedirect"
    const val NETWORK_MANAGER_TUN = "networkManagerTun"
    const val ALLOW_APPS_BYPASS_VPN = "allowAppsBypassVpn"
    const val ALWAYS_SHOW_ADDRESS = "alwaysShowAddress"
    const val BLURRED_ADDRESS = "blurredAddress"
    const val PRIVACY_MODE = "privacyMode"

    // NTP Settings
    const val ENABLE_NTP = "ntpEnable"
    const val NTP_SERVER = "ntpAddress"
    const val NTP_PORT = "ntpPort"
    const val NTP_INTERVAL = "ntpInterval"

    // Protocol Settings
    const val UPLOAD_SPEED = "uploadSpeed"
    const val DOWNLOAD_SPEED = "downloadSpeed"
    const val PROVIDER_HYSTERIA2 = "providerHysteria2"
    const val PROVIDER_JUICITY = "providerJuicity"
    const val PROVIDER_MIERU = "providerMieru"
    const val PROVIDER_NAIVE = "providerNaive"
    const val PROVIDER_SHADOWQUIC = "providerShadowQUIC"
    const val CUSTOM_PLUGIN_PREFIX = "customPluginPrefix"
    const val APPROVED_CUSTOM_PLUGIN_IDS = "approvedCustomPluginIds"

    const val ACQUIRE_WAKE_LOCK = "acquireWakeLock"

    const val PROFILE_TRAFFIC_STATISTICS = "profileTrafficStatistics"

    const val CERT_PROVIDER = "certProvider"
    const val HTTP_ENGINE_ALLOW_SYSTEM_CERT = "httpEngineAllowSystemCert"
    const val DISABLE_PROCESS_TEXT = "disableProcessText"
    const val HIDE_LAUNCHER_ICON = "hideLauncherIcon"
    const val ENABLE_TASKER = "enableTasker"

    const val TRAFFIC_DESCENDING = "trafficDescending"
    const val TRAFFIC_SORT_MODE = "trafficSortMode"
    const val TRAFFIC_CONNECTION_QUERY = "trafficConnectionQuery"
    const val PROXY_SET_ORDER = "proxySetOrder"
    const val DASHBOARD_WIDGETS = "dashboardWidgets"

    // App Update Settings
    const val APP_UPDATE_AUTO_CHECK = "appUpdateAutoCheck"
    const val APP_UPDATE_PRE_RELEASE = "appUpdatePreRelease"
    const val APP_UPDATE_ONLY_WHEN_CONNECTED = "appUpdateOnlyWhenConnected"
    const val APP_UPDATE_TOKEN = "appUpdateToken"
    const val APP_UPDATE_USE_SHIZUKU = "appUpdateUseShizuku"
    const val APP_UPDATE_LAST_CHECK_EPOCH_DAY = "appUpdateLastCheckEpochDay"
    const val APP_UPDATE_SKIPPED_VERSION = "appUpdateSkippedVersion"

    const val WEBDAV_URL = "webdavURL"
    const val WEBDAV_USERNAME = "webdavUsername"
    const val WEBDAV_PASSWORD = "webdavPassword"

    const val TAILSCALE_SSH_LOGINS = "tailscaleSSHLogins"

    const val NETWORK_QUALITY_CONFIG_URL = "networkQualityConfigURL"
    const val NETWORK_QUALITY_SERIAL = "networkQualitySerial"
    const val NETWORK_QUALITY_MAX_RUNTIME = "networkQualityMaxRuntime"
    const val NETWORK_QUALITY_HTTP3 = "networkQualityHTTP3"

    const val PROFILE_ID = "profileId"
    const val PROFILE_GROUP = "profileGroup"
    const val PROFILE_CURRENT = "profileCurrent"

    const val RULES_FIRST_CREATE = "rulesFirstCreate"

    const val ACTIVE_REMOTE_SERVER_ID = "activeRemoteServerId"

}

fun logLevelString(level: Int): String = when (level) {
    0 -> "panic"
    1 -> "fatal"
    2 -> "error"
    3 -> "warn"
    4 -> "info"
    5 -> "debug"
    6 -> "trace"
    else -> "info"
}

object GroupType {
    const val BASIC = 0
    const val SUBSCRIPTION = 1
}

object SubscriptionType {
    const val RAW = 0
    const val OOCv1 = 1
    const val SIP008 = 2
}

object GroupOrder {
    const val ORIGIN = 0
    const val BY_NAME = 1
    const val BY_DELAY = 2
}

object MuxType {
    const val H2MUX = 0
    const val SMUX = 1
    const val YAMUX = 2
}

object MuxStrategy {
    const val MAX_CONNECTIONS = 0
    const val MIN_STREAMS = 1
    const val MAX_STREAMS = 2
}

object Action {
    const val SERVICE = "fr.husi.SERVICE"
    const val CLOSE = "fr.husi.CLOSE"
    const val RELOAD = "fr.husi.RELOAD"

    // const val SWITCH_WAKE_LOCK = "fr.husi.SWITCH_WAKELOCK"
    const val RESET_UPSTREAM_CONNECTIONS = "fr.husi.RESET_UPSTREAM_CONNECTIONS"
}

object TrafficSortMode {
    const val START = 0
    const val INBOUND = 1
    const val SRC = 2
    const val DST = 3
    const val UPLOAD = 4
    const val DOWNLOAD = 5
    const val MATCHED_RULE = 6
    const val UPLOAD_SPEED = 7
    const val DOWNLOAD_SPEED = 8

    val values
        get() = listOf(
            START,
            INBOUND,
            SRC,
            DST,
            UPLOAD,
            DOWNLOAD,
            UPLOAD_SPEED,
            DOWNLOAD_SPEED,
            MATCHED_RULE,
        )
}

object RuleProvider {
    const val OFFICIAL = 0
    const val LOYALSOLDIER = 1
    const val CHOCOLATE4U = 2
    const val CUSTOM = 3
    const val RUNETFREEDOM = 4

    fun hasUnstableBranch(provider: Int): Boolean {
        return provider in OFFICIAL..LOYALSOLDIER
    }
}

object NetworkInterfaceStrategy {
    const val DEFAULT = 0
    const val HYBRID = 1
    const val FALLBACK = 2
}

object CertProvider {
    const val SYSTEM = 0
    const val MOZILLA = 1
    const val SYSTEM_AND_USER = 2 // Put it last because Go may fix the bug one day.
    const val CHROME = 3
}

object ProtocolProvider {
    const val CORE = 0
    const val PLUGIN = 1
}

// https://github.com/chen08209/FlClash/blob/6c27f2e2f1ac033e62f09b7b30b2710dd0d13bb4/lib/models/config.dart#L110-L128
const val DEFAULT_HTTP_BYPASS = """# If you are annoyed with default value, just set a "#"
# Chinese apps that can't work with http proxy
*zhihu.com
*zhimg.com
*jd.com
100ime-iat-api.xfyun.cn
*360buyimg.com
# local
localhost
*.local
127.*
10.*
172.16.*
172.17.*
172.18.*
172.19.*
172.2*
172.30.*
172.31.*
192.168.*"""
