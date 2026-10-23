package com.dollchestra.aperire.domain.model.library

import com.dollchestra.aperire.domain.model.settings.CloudServiceType

/**
 * 用户全局统一身份与档案数据模型。
 */
data class UserProfile(
    val displayName: String = "",
    val avatarUri: String? = null,
    val serviceType: CloudServiceType? = null
) {
    val isConfigured: Boolean
        get() = serviceType != null && displayName.isNotBlank()
}
