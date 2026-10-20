package com.dollchestra.aperire.data.repository

import com.dollchestra.aperire.data.remote.google.GoogleAccountProfile
import com.dollchestra.aperire.data.remote.webdav.WebDavConfig
import com.dollchestra.aperire.domain.model.CloudServiceType
import com.dollchestra.aperire.domain.model.UserProfile

/**
 * 依据云端凭据状态聚合统一用户身份（优先 Google 账号，其次 WebDAV）
 */
fun resolveUserProfile(
    googleProfile: GoogleAccountProfile,
    webDavConfig: WebDavConfig
): UserProfile = when {
    googleProfile.isConfigured -> UserProfile(
        displayName = googleProfile.displayName.ifBlank { googleProfile.email },
        avatarUri = googleProfile.profilePictureUri,
        serviceType = CloudServiceType.GoogleDrive
    )
    webDavConfig.isValid -> UserProfile(
        displayName = webDavConfig.username,
        serviceType = CloudServiceType.WebDAV
    )
    else -> UserProfile()
}
