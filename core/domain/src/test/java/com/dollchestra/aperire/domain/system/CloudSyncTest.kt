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
        val avatar = UserAvatar(
            localPath = "avatars/google_abc123.webp",
            source = AvatarSource.Google
        )

        val profile = resolveUserProfile(google, webDav, avatar)

        assertEquals("Sayaka Miki", profile.displayName)
        assertEquals(avatar, profile.avatar)
        assertEquals(CloudServiceType.GoogleDrive, profile.serviceType)
        assertTrue(profile.isConfigured)
    }

    @Test
    fun resolveUserProfile_whenGoogleDisplayNameBlank_fallsBackToEmail() {
        val google = GoogleAccountProfile(email = "madoka@example.com", isConnected = true)

        val profile = resolveUserProfile(google, WebDavConfig())

        assertEquals("madoka@example.com", profile.displayName)
        assertEquals(UserAvatar.DEFAULT, profile.avatar)
        assertEquals(CloudServiceType.GoogleDrive, profile.serviceType)
    }

    @Test
    fun resolveUserProfile_whenOnlyWebDavConfigured_usesWebDavUsernameAndRetainsCustomAvatar() {
        val google = GoogleAccountProfile()
        val webDav = WebDavConfig(
            serverUrl = "https://dav.example.com",
            username = "madoka",
            password = "pwd"
        )
        val customAvatar = UserAvatar(
            localPath = "avatars/custom_1001.webp",
            source = AvatarSource.Custom
        )

        val profile = resolveUserProfile(google, webDav, customAvatar)

        assertEquals("madoka", profile.displayName)
        assertEquals(customAvatar, profile.avatar)
        assertTrue(profile.avatar.isCustom)
        assertEquals(CloudServiceType.WebDAV, profile.serviceType)
        assertTrue(profile.isConfigured)
    }

    @Test
    fun resolveUserProfile_whenNeitherConfigured_fallsBackToGuestAndRetainsCustomAvatar() {
        val customAvatar = UserAvatar(
            localPath = "avatars/custom_2002.webp",
            source = AvatarSource.Custom
        )
        val profile = resolveUserProfile(GoogleAccountProfile(), WebDavConfig(), customAvatar)

        assertEquals("", profile.displayName)
        assertEquals(customAvatar, profile.avatar)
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
    fun webDavConfig_protocolParsingAndHostClassification() {
        val (httpProto, httpUrl) = WebDavConfig.parseServerInput(
            rawInput = "192.168.1.10:5244/dav",
            fallbackProtocol = WebDavProtocol.HTTP,
        )
        assertEquals(WebDavProtocol.HTTP, httpProto)
        assertEquals("http://192.168.1.10:5244/dav", httpUrl)

        val (detectedHttps, detectedUrl) = WebDavConfig.parseServerInput(
            rawInput = "https://nas.example.com/dav",
            fallbackProtocol = WebDavProtocol.HTTP,
        )
        assertEquals(WebDavProtocol.HTTPS, detectedHttps)
        assertEquals("https://nas.example.com/dav", detectedUrl)

        val lanConfig = WebDavConfig(
            serverUrl = "http://192.168.31.100:5244/dav",
            username = "admin",
            password = "secret",
        )
        assertEquals(WebDavProtocol.HTTP, lanConfig.protocol)
        assertEquals("192.168.31.100:5244/dav", lanConfig.endpointWithoutScheme)
        assertEquals("192.168.31.100", lanConfig.host)
        assertTrue(lanConfig.isLocalNetworkHost)
        assertEquals("http://192.168.31.100:5244/dav/", lanConfig.normalizedBaseUrl)
        assertEquals("https://192.168.31.100:5244/dav", lanConfig.withProtocol(WebDavProtocol.HTTPS).serverUrl)

        val publicHttpConfig = WebDavConfig(
            serverUrl = "http://dav.example.com/webdav",
            username = "admin",
            password = "secret",
        )
        assertFalse(publicHttpConfig.isLocalNetworkHost)
        assertTrue(WebDavConfig(serverUrl = "http://10.0.0.8/dav").isLocalNetworkHost)
        assertTrue(WebDavConfig(serverUrl = "http://172.16.0.2/dav").isLocalNetworkHost)
        assertTrue(WebDavConfig(serverUrl = "http://100.64.1.2/dav").isLocalNetworkHost)
        assertTrue(WebDavConfig(serverUrl = "http://nas.local/dav").isLocalNetworkHost)
        assertTrue(WebDavConfig(serverUrl = "http://[::1]:5244/dav").isLocalNetworkHost)
        assertFalse(WebDavConfig(serverUrl = "http://", username = "u", password = "p").isValid)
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
