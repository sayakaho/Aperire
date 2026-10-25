package com.dollchestra.aperire.domain.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSyncTest {

    @Test
    fun resolveUserProfile_whenGoogleConnected_prioritizesGoogleIdentity() {
        val google = GoogleAccountProfile(
            email = "sayaka@example.com",
            displayName = "Sayaka Miki",
            profilePictureUri = "https://lh3.googleusercontent.com/avatar.jpg",
            isConnected = true
        )
        val webDav = WebDavConfig(
            serverUrl = "https://dav.example.com",
            username = "webdav_user",
            password = "pwd"
        )

        val profile = resolveUserProfile(google, webDav)

        assertEquals("Sayaka Miki", profile.displayName)
        assertEquals("https://lh3.googleusercontent.com/avatar.jpg", profile.avatarUri)
        assertEquals(CloudServiceType.GoogleDrive, profile.serviceType)
        assertTrue(profile.isConfigured)
    }

    @Test
    fun resolveUserProfile_whenGoogleDisplayNameBlank_fallsBackToEmail() {
        val google = GoogleAccountProfile(email = "madoka@example.com", isConnected = true)

        val profile = resolveUserProfile(google, WebDavConfig())

        assertEquals("madoka@example.com", profile.displayName)
        assertEquals(CloudServiceType.GoogleDrive, profile.serviceType)
    }

    @Test
    fun resolveUserProfile_whenOnlyWebDavConfigured_usesWebDavUsername() {
        val google = GoogleAccountProfile()
        val webDav = WebDavConfig(
            serverUrl = "https://dav.example.com",
            username = "madoka",
            password = "pwd"
        )

        val profile = resolveUserProfile(google, webDav)

        assertEquals("madoka", profile.displayName)
        assertNull(profile.avatarUri)
        assertEquals(CloudServiceType.WebDAV, profile.serviceType)
        assertTrue(profile.isConfigured)
    }

    @Test
    fun resolveUserProfile_whenNeitherConfigured_fallsBackToGuest() {
        val profile = resolveUserProfile(GoogleAccountProfile(), WebDavConfig())

        assertEquals("", profile.displayName)
        assertNull(profile.avatarUri)
        assertNull(profile.serviceType)
        assertFalse(profile.isConfigured)
    }

    @Test
    fun webDavConfig_requiresUrlUsernameAndPassword() {
        assertFalse(WebDavConfig().isValid)
        assertFalse(WebDavConfig(serverUrl = "https://dav.example.com/dav/", username = "user", password = "").isValid)
        assertTrue(WebDavConfig(serverUrl = "https://dav.example.com/dav/", username = "user", password = "secret").isValid)
    }

    @Test
    fun webDavConfig_normalizationHandlesTrailingSlashesAndRootLeadingSlashes() {
        val config = WebDavConfig(
            serverUrl = "  https://dav.example.com/remote.php/webdav  ",
            username = "user",
            password = "pwd",
            rootDirectory = "/Aperire/Books/"
        )

        assertEquals("https://dav.example.com/remote.php/webdav/", config.normalizedBaseUrl)
        assertEquals("/Aperire/Books", config.normalizedRootDir)
        assertTrue(config.isValid)
    }

    @Test
    fun webDavConfig_emptyRootDirectoryNormalizesToEmptyString() {
        val config = WebDavConfig(
            serverUrl = "https://dav.example.com/",
            username = "user",
            password = "pwd",
            rootDirectory = " / "
        )

        assertEquals("https://dav.example.com/", config.normalizedBaseUrl)
        assertEquals("", config.normalizedRootDir)
    }

    @Test
    fun googleAccountProfile_configuredOnlyWhenConnectedAndEmailNotBlank() {
        val disconnected = GoogleAccountProfile(email = "user@example.com", isConnected = false)
        assertFalse(disconnected.isConfigured)

        val connectedNoEmail = GoogleAccountProfile(email = "", isConnected = true)
        assertFalse(connectedNoEmail.isConfigured)

        val valid = GoogleAccountProfile(email = "user@example.com", isConnected = true)
        assertTrue(valid.isConfigured)
    }
}
