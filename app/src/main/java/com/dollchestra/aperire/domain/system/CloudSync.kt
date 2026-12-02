package com.dollchestra.aperire.domain.system

import kotlinx.serialization.Serializable

/**
 * 支持的云同步服务类型。
 */
enum class CloudServiceType {
    WebDAV,
    S3,
    GoogleDrive,
    OneDrive
}

enum class AvatarSource {
    Default,
    Custom,
    Google,
    OneDrive
}

/**
 * 头像路径约定为应用私有沙盒 `filesDir` 下的相对路径（如 `avatars/custom_*.webp`）。
 */
data class UserAvatar(
    val localPath: String? = null,
    val source: AvatarSource = AvatarSource.Default
) {
    val isCustom: Boolean
        get() = source == AvatarSource.Custom && !localPath.isNullOrBlank()

    val hasImage: Boolean
        get() = !localPath.isNullOrBlank()

    companion object {
        val DEFAULT = UserAvatar()
    }
}

data class UserProfile(
    val displayName: String = "",
    val avatar: UserAvatar = UserAvatar.DEFAULT,
    val serviceType: CloudServiceType? = null
) {
    val isConfigured: Boolean
        get() = serviceType != null && displayName.isNotBlank()
}

/**
 * Google 登录用户身份档案及远端连接状态实体。
 */
@Serializable
data class GoogleAccountProfile(
    val email: String = "",
    val displayName: String = "",
    val profilePictureUri: String? = null,
    val idToken: String = "",
    val isConnected: Boolean = false
) {
    val isConfigured: Boolean
        get() = isConnected && email.isNotBlank()

    companion object {
        val DEFAULT = GoogleAccountProfile()
    }
}

/**
 * Microsoft / OneDrive 登录用户身份档案及远端连接状态实体。
 */
@Serializable
data class OneDriveAccountProfile(
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val isConnected: Boolean = false
) {
    val isConfigured: Boolean
        get() = isConnected && (email.isNotBlank() || userId.isNotBlank())

    val accountFingerprint: String
        get() = email.trim().ifBlank { userId.trim() }.lowercase()

    companion object {
        val DEFAULT = OneDriveAccountProfile()
    }
}

/**
 * WebDAV 传输协议。
 */
enum class WebDavProtocol(val scheme: String) {
    HTTPS("https"),
    HTTP("http");

    val prefix: String
        get() = "$scheme://"
}

/**
 * WebDAV 客户端网络连接配置模型。
 */
data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val rootDirectory: String = "/Aperire"
) {
    val protocol: WebDavProtocol
        get() = detectProtocol(serverUrl) ?: WebDavProtocol.HTTPS

    val endpointWithoutScheme: String
        get() = stripScheme(serverUrl)

    val host: String
        get() = extractHost(endpointWithoutScheme)

    val isLocalNetworkHost: Boolean
        get() = isLocalHost(host)

    val isValid: Boolean
        get() = host.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    val normalizedBaseUrl: String
        get() {
            val trimmed = serverUrl.trim()
            if (trimmed.isEmpty()) return "/"
            val resolvedScheme = (detectProtocol(trimmed) ?: WebDavProtocol.HTTPS).prefix
            val endpoint = stripScheme(trimmed)
            val full = "$resolvedScheme$endpoint"
            return if (full.endsWith("/")) full else "$full/"
        }

    val normalizedRootDir: String
        get() = rootDirectory.trim().trim('/').let { if (it.isEmpty()) "" else "/$it" }

    fun withProtocol(target: WebDavProtocol): WebDavConfig {
        val endpoint = endpointWithoutScheme
        val updatedUrl = if (endpoint.isBlank()) "" else "${target.prefix}$endpoint"
        return copy(serverUrl = updatedUrl)
    }

    companion object {
        val DEFAULT = WebDavConfig()

        fun detectProtocol(rawUrl: String): WebDavProtocol? {
            val trimmed = rawUrl.trim()
            return when {
                trimmed.startsWith(WebDavProtocol.HTTP.prefix, ignoreCase = true) -> WebDavProtocol.HTTP
                trimmed.startsWith(WebDavProtocol.HTTPS.prefix, ignoreCase = true) -> WebDavProtocol.HTTPS
                else -> null
            }
        }

        fun stripScheme(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            return when {
                trimmed.startsWith(WebDavProtocol.HTTPS.prefix, ignoreCase = true) ->
                    trimmed.substring(WebDavProtocol.HTTPS.prefix.length)
                trimmed.startsWith(WebDavProtocol.HTTP.prefix, ignoreCase = true) ->
                    trimmed.substring(WebDavProtocol.HTTP.prefix.length)
                else -> trimmed
            }
        }

        /**
         * 解析服务器输入：若包含显式 `http://` / `https://` 前缀则自动切换协议并去重，
         * 否则保留 [fallbackProtocol] 并拼装完整 URL（空白输入保持为空）。
         */
        fun parseServerInput(
            rawInput: String,
            fallbackProtocol: WebDavProtocol,
        ): Pair<WebDavProtocol, String> {
            val trimmed = rawInput.trim()
            val detected = detectProtocol(trimmed)
            val resolvedProtocol = detected ?: fallbackProtocol
            val endpoint = stripScheme(trimmed)
            val fullUrl = if (endpoint.isEmpty()) "" else "${resolvedProtocol.prefix}$endpoint"
            return resolvedProtocol to fullUrl
        }

        internal fun extractHost(endpoint: String): String {
            val authority = endpoint.trim()
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .substringAfterLast('@')
            if (authority.isEmpty()) return ""
            if (authority.startsWith("[")) {
                return authority.substringAfter('[').substringBefore(']')
            }
            return authority.substringBefore(':')
        }

        internal fun isLocalHost(host: String): Boolean {
            val normalized = host.trim().lowercase()
            if (normalized.isEmpty()) return false
            return isLocalDomain(normalized) ||
                isPrivateIpv6(normalized) ||
                isPrivateIpv4(normalized)
        }

        private fun isLocalDomain(host: String): Boolean {
            if (host == "localhost" || host == "::1") return true
            return LOCAL_HOST_SUFFIXES.any { host.endsWith(it) }
        }

        private fun isPrivateIpv6(host: String): Boolean {
            if (!host.contains(':')) return false
            val firstHextet = host.substringBefore(':').toIntOrNull(16) ?: return false
            // IPv6 ULA (fc00::/7) and Link-Local (fe80::/10)
            return (firstHextet and IPV6_ULA_MASK) == IPV6_ULA_PREFIX ||
                (firstHextet and IPV6_LINK_LOCAL_MASK) == IPV6_LINK_LOCAL_PREFIX
        }

        private fun isPrivateIpv4(host: String): Boolean {
            val octets = host.split('.')
            if (octets.size != IPV4_OCTET_COUNT) return false
            val nums = octets.map { it.toIntOrNull() ?: return false }
            if (nums.any { it !in 0..IPV4_MAX_OCTET }) return false
            val first = nums[0]
            val second = nums[1]
            return first == 10 ||
                first == 127 ||
                (first == 172 && second in 16..31) ||
                (first == 192 && second == 168) ||
                (first == 169 && second == 254) ||
                (first == 100 && second in 64..127)
        }

        private val LOCAL_HOST_SUFFIXES = listOf(".local", ".lan", ".home.arpa")
        private const val IPV4_OCTET_COUNT = 4
        private const val IPV4_MAX_OCTET = 255
        private const val IPV6_ULA_MASK = 0xFE00
        private const val IPV6_ULA_PREFIX = 0xFC00
        private const val IPV6_LINK_LOCAL_MASK = 0xFFC0
        private const val IPV6_LINK_LOCAL_PREFIX = 0xFE80
    }
}

/**
 * S3 兼容对象存储连接配置模型（支持 Cloudflare R2 / MinIO / AWS S3 / OSS / COS / B2 等）。
 */
data class S3Config(
    val endpointUrl: String = "",
    val region: String = DEFAULT_REGION,
    val bucket: String = "",
    val accessKeyId: String = "",
    val secretAccessKey: String = "",
    val rootDirectory: String = DEFAULT_ROOT_DIRECTORY,
    val pathStyle: Boolean = true
) {
    val protocol: WebDavProtocol
        get() = WebDavConfig.detectProtocol(endpointUrl) ?: WebDavProtocol.HTTPS

    val endpointWithoutScheme: String
        get() = WebDavConfig.stripScheme(endpointUrl)

    val host: String
        get() = WebDavConfig.extractHost(endpointWithoutScheme)

    val isLocalNetworkHost: Boolean
        get() = WebDavConfig.isLocalHost(host)

    val isValid: Boolean
        get() = host.isNotBlank() &&
            bucket.trim().isNotBlank() &&
            accessKeyId.trim().isNotBlank() &&
            secretAccessKey.isNotBlank()

    val effectiveRegion: String
        get() = region.trim().ifEmpty { DEFAULT_REGION }

    val normalizedEndpointUrl: String
        get() {
            val trimmed = endpointUrl.trim()
            if (trimmed.isEmpty()) return ""
            val resolvedScheme = (WebDavConfig.detectProtocol(trimmed) ?: WebDavProtocol.HTTPS).prefix
            val endpoint = WebDavConfig.stripScheme(trimmed).trimEnd('/')
            return if (endpoint.isEmpty()) "" else "$resolvedScheme$endpoint"
        }

    val normalizedRootDir: String
        get() = rootDirectory.trim().trim('/').let { if (it.isEmpty()) "" else "/$it" }

    val normalizedRootPrefix: String
        get() = rootDirectory.trim().trim('/')

    val accountFingerprint: String
        get() = if (isValid) {
            "$normalizedEndpointUrl|${bucket.trim()}|${accessKeyId.trim()}|$pathStyle"
        } else {
            ""
        }

    fun withProtocol(target: WebDavProtocol): S3Config {
        val endpoint = endpointWithoutScheme
        val updatedUrl = if (endpoint.isBlank()) "" else "${target.prefix}$endpoint"
        return copy(endpointUrl = updatedUrl)
    }

    companion object {
        const val DEFAULT_REGION = "auto"
        const val DEFAULT_ROOT_DIRECTORY = "/Aperire"
        val DEFAULT = S3Config()
    }
}

fun resolveUserProfile(
    googleProfile: GoogleAccountProfile,
    webDavConfig: WebDavConfig,
    avatar: UserAvatar = UserAvatar.DEFAULT,
    oneDriveProfile: OneDriveAccountProfile = OneDriveAccountProfile.DEFAULT,
    s3Config: S3Config = S3Config.DEFAULT
): UserProfile = when {
    googleProfile.isConfigured -> UserProfile(
        displayName = googleProfile.displayName.ifBlank { googleProfile.email },
        avatar = avatar,
        serviceType = CloudServiceType.GoogleDrive
    )
    oneDriveProfile.isConfigured -> UserProfile(
        displayName = oneDriveProfile.displayName.ifBlank { oneDriveProfile.email },
        avatar = avatar,
        serviceType = CloudServiceType.OneDrive
    )
    webDavConfig.isValid -> UserProfile(
        displayName = webDavConfig.username,
        avatar = avatar,
        serviceType = CloudServiceType.WebDAV
    )
    s3Config.isValid -> UserProfile(
        displayName = s3Config.bucket.trim().ifBlank { s3Config.host },
        avatar = avatar,
        serviceType = CloudServiceType.S3
    )
    else -> UserProfile(avatar = avatar)
}

@Serializable
enum class AutoSyncInterval(val hours: Long) {
    EVERY_6_HOURS(6L),
    EVERY_12_HOURS(12L),
    DAILY(24L),
    WEEKLY(168L)
}

/**
 * 云端同步维度与传输策略配置。
 */
@Serializable
data class SyncSettings(
    val syncReadingProgress: Boolean = true,
    val syncAnnotations: Boolean = true,
    val syncCategories: Boolean = true,
    val syncHistory: Boolean = true,
    val syncCovers: Boolean = true,
    val syncSettings: Boolean = false,
    val autoSyncEnabled: Boolean = false,
    val autoSyncOnAppStart: Boolean = true,
    val autoSyncOnExitReader: Boolean = true,
    val autoSyncWifiOnly: Boolean = true,
    val autoSyncInterval: AutoSyncInterval = AutoSyncInterval.EVERY_12_HOURS,
    val autoSyncScope: DataScopeOptions = DEFAULT_AUTO_SYNC_SCOPE
) {
    fun withAutoSyncScope(): SyncSettings = copy(
        syncReadingProgress = autoSyncScope.readingProgress,
        syncAnnotations = autoSyncScope.annotations,
        syncCategories = autoSyncScope.categories,
        syncHistory = autoSyncScope.readingHistory,
        syncCovers = autoSyncScope.includeCovers,
        syncSettings = autoSyncScope.settings
    )

    companion object {
        val DEFAULT_AUTO_SYNC_SCOPE = DataScopeOptions(
            readingProgress = true,
            annotations = true,
            categories = true,
            readingHistory = true,
            includeCovers = true,
            settings = false
        )
        val DEFAULT = SyncSettings()
    }
}
