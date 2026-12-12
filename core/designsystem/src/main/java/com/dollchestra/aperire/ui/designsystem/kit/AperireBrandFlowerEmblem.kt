package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.isDark

@Composable
fun AperireBrandFlowerEmblem(
    modifier: Modifier = Modifier,
    isDark: Boolean = MaterialTheme.colorScheme.isDark,
    isNightly: Boolean = false,
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = MaterialTheme.accentColors
    val brandPair = accents[if (isNightly) ExpressiveAccent.Teal else ExpressiveAccent.Coral]
    val amberPair = accents[ExpressiveAccent.Amber]

    val petalTint = if (isDark) {
        lerp(colorScheme.surfaceBright, brandPair.container, 0.42f).copy(alpha = 0.94f)
    } else {
        lerp(colorScheme.surfaceBright, brandPair.container, 0.65f).copy(alpha = 0.96f)
    }
    val stamenTint = if (isDark) {
        lerp(amberPair.onContainer, amberPair.container, 0.25f)
    } else {
        lerp(amberPair.onContainer, brandPair.container, 0.28f)
    }
    val inkTint = lerp(brandPair.onContainer, colorScheme.primary, 0.35f)
        .copy(alpha = if (isDark) 0.88f else 0.90f)

    Box(modifier = modifier) {
        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_petals),
            contentDescription = null,
            colorFilter = ColorFilter.tint(petalTint),
            modifier = Modifier.fillMaxSize(),
        )
        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_stamen),
            contentDescription = null,
            colorFilter = ColorFilter.tint(stamenTint),
            modifier = Modifier.fillMaxSize(),
        )
        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_ink),
            contentDescription = null,
            colorFilter = ColorFilter.tint(inkTint),
            modifier = Modifier.fillMaxSize(),
        )
    }
}
