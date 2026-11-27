package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private var cachedLibs: Libs? = null

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val currentResources by rememberUpdatedState(LocalResources.current)
    var libraries by remember { mutableStateOf(cachedLibs) }
    var loadError by remember { mutableStateOf(false) }
    var retryTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(retryTrigger) {
        if (libraries != null && libraries?.libraries?.isNotEmpty() == true) return@LaunchedEffect
        loadError = false
        val resolved = withContext(Dispatchers.IO) {
            try {
                val json = currentResources.openRawResource(R.raw.aboutlibraries)
                    .bufferedReader()
                    .use { it.readText() }
                Libs.Builder().withJson(json).build()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        if (resolved != null && resolved.libraries.isNotEmpty()) {
            cachedLibs = resolved
            libraries = resolved
            loadError = false
        } else {
            loadError = true
        }
    }

    AperireScaffold(
        title = stringResource(R.string.about_licenses),
        collapsingTitle = true,
        onBack = onBack,
    ) { contentPadding ->
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxSize()
        ) {
            val currentLibraries = libraries
            when {
                loadError -> {
                    ExpressiveEmptyState(
                        title = stringResource(R.string.about_licenses_error),
                        icon = Icons.Default.Description,
                        action = {
                            Button(onClick = { retryTrigger++ }) {
                                Text(text = stringResource(R.string.about_licenses_retry))
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding)
                    )
                }
                currentLibraries == null -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
                else -> {
                    LibrariesContainer(
                        libraries = currentLibraries,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = contentPadding
                    )
                }
            }
        }
    }
}
