package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class ElevationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun shadowBleedGraphicsLayer_preservesNetLayoutSizeAndSiblingPlacement() {
        var firstWidthPx = 0f
        var firstHeightPx = 0f
        var firstRightPx = 0f
        var secondLeftPx = 0f
        var expectedWidthPx = 0f
        var expectedHeightPx = 0f

        composeRule.setContent {
            val density = LocalDensity.current
            expectedWidthPx = with(density) { 120.dp.toPx() }
            expectedHeightPx = with(density) { 58.dp.toPx() }

            Row {
                Box(
                    modifier = Modifier
                        .aperireShadowBleedGraphicsLayer(level = AperireShadowLevel.Floating) {
                            alpha = 0.5f
                        }
                        .size(width = 120.dp, height = 58.dp)
                        .onGloballyPositioned { coords ->
                            val bounds = coords.boundsInRoot()
                            firstWidthPx = bounds.width
                            firstHeightPx = bounds.height
                            firstRightPx = bounds.right
                        },
                )
                Box(
                    modifier = Modifier
                        .size(width = 58.dp, height = 58.dp)
                        .onGloballyPositioned { coords ->
                            secondLeftPx = coords.boundsInRoot().left
                        },
                )
            }
        }

        composeRule.waitForIdle()
        assertEquals(expectedWidthPx, firstWidthPx, 1f)
        assertEquals(expectedHeightPx, firstHeightPx, 1f)
        assertEquals(firstRightPx, secondLeftPx, 1f)
    }
}
