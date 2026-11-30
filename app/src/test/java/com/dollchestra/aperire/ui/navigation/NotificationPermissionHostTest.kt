package com.dollchestra.aperire.ui.navigation

import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationPermissionHostTest {

    @Test
    fun `request below API 33 is skipped`() {
        val action = resolveNotificationPermissionRequest(
            sdkInt = Build.VERSION_CODES.S_V2,
            isGranted = false,
            alreadyPrompted = false,
            shouldShowRationale = false,
        )
        assertEquals(NotificationPermissionAction.None, action)
    }

    @Test
    fun `request when already granted is skipped`() {
        val action = resolveNotificationPermissionRequest(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            isGranted = true,
            alreadyPrompted = false,
            shouldShowRationale = false,
        )
        assertEquals(NotificationPermissionAction.None, action)
    }

    @Test
    fun `request already prompted in session does not loop`() {
        val action = resolveNotificationPermissionRequest(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            isGranted = false,
            alreadyPrompted = true,
            shouldShowRationale = true,
        )
        assertEquals(NotificationPermissionAction.None, action)
    }

    @Test
    fun `request shows rationale before prompt when required`() {
        val action = resolveNotificationPermissionRequest(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            isGranted = false,
            alreadyPrompted = false,
            shouldShowRationale = true,
        )
        assertEquals(NotificationPermissionAction.ShowRationale, action)
    }

    @Test
    fun `request launches system prompt on first denial-free trigger`() {
        val action = resolveNotificationPermissionRequest(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            isGranted = false,
            alreadyPrompted = false,
            shouldShowRationale = false,
        )
        assertEquals(NotificationPermissionAction.LaunchSystemPrompt, action)
    }

    @Test
    fun `permanent denial routes to settings guidance`() {
        val mode = resolveNotificationPermissionDenial(shouldShowRationale = false)
        assertEquals(NotificationPermissionDialogMode.OpenSettings, mode)
    }

    @Test
    fun `first denial with rationale available does not force settings dialog`() {
        val mode = resolveNotificationPermissionDenial(shouldShowRationale = true)
        assertNull(mode)
    }
}
