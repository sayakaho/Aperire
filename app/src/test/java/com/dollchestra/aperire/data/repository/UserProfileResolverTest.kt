package com.dollchestra.aperire.data.repository

import com.dollchestra.aperire.data.remote.google.GoogleAccountProfile
import com.dollchestra.aperire.data.remote.webdav.WebDavConfig
import com.dollchestra.aperire.domain.model.settings.CloudServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserProfileResolverTest {

    @Test
    fun googleConfigured_takesPriorityOverWebDav() {
        val google = GoogleAccountProfile(
            email = "sayaka@example.com",
            displayName = "Sayaka Miki",
            profilePictureUri = "https://example.com/avatar.jpg",
            isConnected = true
        )
        val webDav = WebDavConfig(serverUrl = "https://dav.example.com", username = "webdav_user", password = "pwd")

        val profile = resolveUserProfile(google, webDav)

        assertEquals("Sayaka Miki", profile.displayName)
        assertEquals("https://example.com/avatar.jpg", profile.avatarUri)
        assertEquals(CloudServiceType.GoogleDrive, profile.serviceType)
        assertTrue(profile.isConfigured)
    }

    @Test
    fun googleWithoutDisplayName_fallsBackToEmail() {
        val google = GoogleAccountProfile(email = "madoka@example.com", isConnected = true)

        val profile = resolveUserProfile(google, WebDavConfig())

        assertEquals("madoka@example.com", profile.displayName)
        assertEquals(CloudServiceType.GoogleDrive, profile.serviceType)
    }

    @Test
    fun onlyWebDavConfigured_usesWebDavUsername() {
        val webDav = WebDavConfig(serverUrl = "https://dav.example.com", username = "madoka", password = "pwd")

        val profile = resolveUserProfile(GoogleAccountProfile(), webDav)

        assertEquals("madoka", profile.displayName)
        assertNull(profile.avatarUri)
        assertEquals(CloudServiceType.WebDAV, profile.serviceType)
    }

    @Test
    fun neitherConfigured_yieldsGuest() {
        val profile = resolveUserProfile(GoogleAccountProfile(), WebDavConfig())

        assertEquals("", profile.displayName)
        assertNull(profile.avatarUri)
        assertNull(profile.serviceType)
        assertFalse(profile.isConfigured)
    }

    @Test
    fun disconnectedGoogleWithEmail_isNotConfigured() {
        val google = GoogleAccountProfile(email = "stale@example.com", isConnected = false)

        val profile = resolveUserProfile(google, WebDavConfig())

        assertNull(profile.serviceType)
        assertFalse(profile.isConfigured)
    }
}
