package com.dollchestra.aperire.ui

import androidx.compose.animation.core.Easing
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.ui.navigation.AospStageTransitionController
import com.dollchestra.aperire.ui.navigation.PageLayerTransform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class MainScreenBackNavigationTest {

    private lateinit var scopeJob: kotlinx.coroutines.CompletableJob
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        scopeJob = SupervisorJob()
        scope = CoroutineScope(scopeJob + Dispatchers.Main)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun searchOpen_onBookshelf_prioritizesClosingSearch() {
        val policy = MainBackNavigationPolicy(
            selectedTab = MainNavTab.Bookshelf,
            isSearchOpen = true,
            isTopActive = true,
        )

        assertEquals(MainBackAction.CloseSearch, policy.resolveBackAction())
        assertTrue(policy.isSearchBackEnabled)
        assertFalse(policy.isTabBackEnabled)

        val updated = policy.handleBack()
        assertFalse(updated.isSearchOpen)
        assertEquals(MainNavTab.Bookshelf, updated.selectedTab)
    }

    @Test
    fun searchOpen_onHistorySubTab_prioritizesClosingSearch_doesNotSwitchTab() {
        val policyHistory = MainBackNavigationPolicy(
            selectedTab = MainNavTab.History,
            isSearchOpen = true,
            isTopActive = true,
        )

        assertEquals(MainBackAction.CloseSearch, policyHistory.resolveBackAction())
        assertTrue(policyHistory.isSearchBackEnabled)
        assertFalse(policyHistory.isTabBackEnabled)

        val updatedHistory = policyHistory.handleBack()
        assertFalse(updatedHistory.isSearchOpen)
        assertEquals(MainNavTab.History, updatedHistory.selectedTab)
    }

    @Test
    fun searchOpen_onSettingsSubTab_prioritizesClosingSearch_doesNotSwitchTab() {
        val policySettings = MainBackNavigationPolicy(
            selectedTab = MainNavTab.Settings,
            isSearchOpen = true,
            isTopActive = true,
        )

        assertEquals(MainBackAction.CloseSearch, policySettings.resolveBackAction())
        assertTrue(policySettings.isSearchBackEnabled)
        assertFalse(policySettings.isTabBackEnabled)

        val updatedSettings = policySettings.handleBack()
        assertFalse(updatedSettings.isSearchOpen)
        assertEquals(MainNavTab.Settings, updatedSettings.selectedTab)
    }

    @Test
    fun subTabOpen_searchClosed_navigatesBackToBookshelf() {
        val policyHistory = MainBackNavigationPolicy(
            selectedTab = MainNavTab.History,
            isSearchOpen = false,
            isTopActive = true,
        )

        assertEquals(MainBackAction.NavigateToBookshelf, policyHistory.resolveBackAction())
        assertFalse(policyHistory.isSearchBackEnabled)
        assertTrue(policyHistory.isTabBackEnabled)

        val updatedHistory = policyHistory.handleBack()
        assertEquals(MainNavTab.Bookshelf, updatedHistory.selectedTab)
        assertFalse(updatedHistory.isSearchOpen)

        val policySettings = MainBackNavigationPolicy(
            selectedTab = MainNavTab.Settings,
            isSearchOpen = false,
            isTopActive = true,
        )

        assertEquals(MainBackAction.NavigateToBookshelf, policySettings.resolveBackAction())
        assertFalse(policySettings.isSearchBackEnabled)
        assertTrue(policySettings.isTabBackEnabled)

        val updatedSettings = policySettings.handleBack()
        assertEquals(MainNavTab.Bookshelf, updatedSettings.selectedTab)
        assertFalse(updatedSettings.isSearchOpen)
    }

    @Test
    fun bookshelfOpen_searchClosed_passesThroughToSystem() {
        val policy = MainBackNavigationPolicy(
            selectedTab = MainNavTab.Bookshelf,
            isSearchOpen = false,
            isTopActive = true,
        )

        assertEquals(MainBackAction.PassThrough, policy.resolveBackAction())
        assertFalse(policy.isSearchBackEnabled)
        assertFalse(policy.isTabBackEnabled)

        val handled = policy.handleBack()
        assertEquals(policy, handled)
    }

    @Test
    fun topInactive_passesThrough_andDisablesAllHandlers() {
        val policy = MainBackNavigationPolicy(
            selectedTab = MainNavTab.History,
            isSearchOpen = true,
            isTopActive = false,
        )

        assertEquals(MainBackAction.PassThrough, policy.resolveBackAction())
        assertFalse(policy.isSearchBackEnabled)
        assertFalse(policy.isTabBackEnabled)

        val handled = policy.handleBack()
        assertEquals(policy, handled)
    }

    @Test
    fun tabSelected_resetsGestureOffsetAndCancelState() {
        val policy = MainBackNavigationPolicy(
            selectedTab = MainNavTab.History,
            gestureOffset = 80f,
            isPredictiveCancelPending = true,
        )

        val switched = policy.onTabSelected(MainNavTab.Settings)
        assertEquals(MainNavTab.Settings, switched.selectedTab)
        assertEquals(0f, switched.gestureOffset, 0.001f)
        assertFalse(switched.isPredictiveCancelPending)

        val sameTab = policy.onTabSelected(MainNavTab.History)
        assertEquals(MainNavTab.History, sameTab.selectedTab)
        assertEquals(0f, sameTab.gestureOffset, 0.001f)
        assertFalse(sameTab.isPredictiveCancelPending)
    }

    @Test
    fun resetGestureOffset_explicitlyClearsOffsetAndCancelState() {
        val policy = MainBackNavigationPolicy(
            selectedTab = MainNavTab.History,
            gestureOffset = 45f,
            isPredictiveCancelPending = true,
        )

        val reset = policy.resetGestureOffset()
        assertEquals(0f, reset.gestureOffset, 0.001f)
        assertFalse(reset.isPredictiveCancelPending)
    }

    @Test
    fun stageController_predictiveCancel_activeReset_clearsStuckStateAndRestoresIdle() {
        val controller = AospStageTransitionController(
            scope = scope,
            emphasizedEasing = Easing { it },
        )

        controller.startPredictiveGesture(
            enteringBottomKey = "Bookshelf",
            closingTopKey = "History",
            touchY = 500f,
            swipeEdge = 0,
            size = IntSize(1080, 2400),
            density = 3f,
            cornerRadius = 48f,
            darkTheme = false,
        )
        controller.updatePredictiveGesture(progress = 0.4f, touchY = 500f)
        controller.cancelPredictiveBack()

        assertTrue(controller.isPredictiveActive)
        assertFalse(controller.completePendingCloseNow())
        assertTrue(controller.isPredictiveActive)

        if (controller.isPredictiveActive) {
            controller.reset()
        }

        assertFalse(controller.isPredictiveActive)
        assertFalse(controller.isActive)
        assertEquals(PageLayerTransform.Identity, controller.topTransform)
        assertEquals(PageLayerTransform.Identity, controller.bottomTransform)
    }
}
