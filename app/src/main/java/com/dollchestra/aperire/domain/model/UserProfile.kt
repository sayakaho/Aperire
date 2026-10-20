package com.dollchestra.aperire.domain.model

/**
 * 用户全局统一身份与档案数据模型
 *
 * @param displayName 用户展示名称（如 Google 昵称、WebDAV 用户名，为空时表示未设置）
 * @param avatarUri 头像网络或本地资源 URI
 * @param serviceType 当前生效的云服务凭据源（如 GoogleDrive、WebDAV，为 null 表示本地访客）
 */
data class UserProfile(
    val displayName: String = "",
    val avatarUri: String? = null,
    val serviceType: CloudServiceType? = null
) {
    val isConfigured: Boolean
        get() = serviceType != null && displayName.isNotBlank()
}
