package com.dollchestra.aperire.data.remote.webdav

import com.dollchestra.aperire.domain.system.WebDavConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDavConfigTest {

    @Test
    fun testWebDavConfigValidation() {
        val emptyConfig = WebDavConfig()
        assertFalse(emptyConfig.isValid)

        val partialConfig = WebDavConfig(
            serverUrl = "https://dav.jianguoyun.com/dav/",
            username = "test@example.com",
            password = ""
        )
        assertFalse(partialConfig.isValid)

        val validConfig = WebDavConfig(
            serverUrl = "https://dav.jianguoyun.com/dav/",
            username = "test@example.com",
            password = "secret_password"
        )
        assertTrue(validConfig.isValid)
    }

    @Test
    fun testNormalizedBaseUrl() {
        val configWithoutTrailingSlash = WebDavConfig(serverUrl = "https://dav.example.com/dav")
        assertEquals("https://dav.example.com/dav/", configWithoutTrailingSlash.normalizedBaseUrl)

        val configWithTrailingSlash = WebDavConfig(serverUrl = "https://dav.example.com/dav/ ")
        assertEquals("https://dav.example.com/dav/", configWithTrailingSlash.normalizedBaseUrl)
    }

    @Test
    fun testNormalizedRootDir() {
        val defaultDir = WebDavConfig(rootDirectory = "/Aperire")
        assertEquals("/Aperire", defaultDir.normalizedRootDir)

        val dirtyDir = WebDavConfig(rootDirectory = " /Aperire/books/ ")
        assertEquals("/Aperire/books", dirtyDir.normalizedRootDir)

        val rootSlashOnly = WebDavConfig(rootDirectory = " / ")
        assertEquals("", rootSlashOnly.normalizedRootDir)
    }
}
