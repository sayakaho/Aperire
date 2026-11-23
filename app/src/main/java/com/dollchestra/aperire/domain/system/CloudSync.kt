package com.dollchestra.aperire.domain.system

import kotlinx.serialization.Serializable

/**
 * 支持的云同步服务类型。
 */
enum class CloudServiceType {
    WebDAV,
    GoogleDrive
}

enum class AvatarSource {
    Default,
    Custom,
    Google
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
 * WebDAV 客户端网络连接配置模型。
 */
data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val rootDirectory: String = "/Aperire"
) {
    val isValid: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    val normalizedBaseUrl: String = serverUrl.trim().let { if (it.endsWith("/")) it else "$it/" }

    val normalizedRootDir: String = rootDirectory.trim().trim('/').let { if (it.isEmpty()) "" else "/$it" }

    companion object {
        val DEFAULT = WebDavConfig()
    }
}

fun resolveUserProfile(
    googleProfile: GoogleAccountProfile,
    webDavConfig: WebDavConfig,
    avatar: UserAvatar = UserAvatar.DEFAULT
): UserProfile = when {
    googleProfile.isConfigured -> UserProfile(
        displayName = googleProfile.displayName.ifBlank { googleProfile.email },
        avatar = avatar,
        serviceType = CloudServiceType.GoogleDrive
    )
    webDavConfig.isValid -> UserProfile(
        displayName = webDavConfig.username,
        avatar = avatar,
        serviceType = CloudServiceType.WebDAV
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
    val syncSettings: Boolean = false,
    val syncBookFiles: Boolean = false,
    val syncBookFilesWifiOnly: Boolean = true,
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
        syncSettings = autoSyncScope.settings
    )

    companion object {
        val DEFAULT_AUTO_SYNC_SCOPE = DataScopeOptions(
            readingProgress = true,
            annotations = true,
            categories = true,
            readingHistory = true,
            settings = false
        )
        val DEFAULT = SyncSettings()
    }
}
