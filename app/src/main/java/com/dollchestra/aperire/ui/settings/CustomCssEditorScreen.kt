package com.dollchestra.aperire.ui.settings

import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.reader.settings.CssSaveResult
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsViewModel
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.textStyle
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import io.github.rosemoe.sora.widget.schemes.SchemeDarcula
import io.github.rosemoe.sora.widget.schemes.SchemeEclipse
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce

// region 0. Constants & Defaults

private const val DEFAULT_CSS_TEMPLATE = """/* Aperire - Custom Reader Stylesheet */

/* Body & typography layout */
body, p {
    line-height: 1.7;
    text-align: justify;
    margin-bottom: 0.8em;
}

/* Headings */
h1, h2, h3 {
    font-weight: bold;
    text-align: center;
    margin-top: 1.2em;
    margin-bottom: 0.6em;
}

/* Quotes */
blockquote {
    font-style: italic;
    opacity: 0.85;
    border-left: 3px solid currentColor;
    padding-left: 0.8em;
}

/* Inline emphasis */
em, strong {
    color: inherit;
}
"""

private val CSS_SYMBOLS = listOf("{", "}", ":", ";", ".", "#", "-", "%", "px", "em", "rem", "!", ",", "(", ")")

// endregion

// region 1. Screen Entry Point

@OptIn(FlowPreview::class)
@Composable
fun CustomCssEditorScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ReaderSettingsViewModel = viewModel()
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    var editorInstance by remember { mutableStateOf<CodeEditor?>(null) }
    var currentDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(currentDraft == null) }

    val savedToastMessage = stringResource(R.string.css_editor_saved_toast)
    val saveFailedToastMessage = stringResource(R.string.css_editor_save_failed)
    val resetToastMessage = stringResource(R.string.css_editor_reset_toast)

    LaunchedEffect(Unit) {
        if (currentDraft == null) {
            val loaded = viewModel.loadCustomCss().ifBlank { DEFAULT_CSS_TEMPLATE }
            currentDraft = loaded
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        viewModel.cssSaveEvent.collect { event ->
            when (event) {
                CssSaveResult.Saved -> {
                    Toast.makeText(context, savedToastMessage, Toast.LENGTH_SHORT).show()
                }
                CssSaveResult.Reset -> {
                    currentDraft = DEFAULT_CSS_TEMPLATE
                    editorInstance?.setText(DEFAULT_CSS_TEMPLATE)
                    Toast.makeText(context, resetToastMessage, Toast.LENGTH_SHORT).show()
                }
                CssSaveResult.Error -> {
                    Toast.makeText(context, saveFailedToastMessage, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val textChangeFlow = remember {
        MutableSharedFlow<Unit>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
    }

    LaunchedEffect(Unit) {
        textChangeFlow
            .debounce(500L)
            .collectLatest {
                editorInstance?.let { editor ->
                    currentDraft = editor.text.toString()
                }
            }
    }

    AperireScaffold(
        title = stringResource(R.string.css_editor_title),
        onBack = onBack,
        actions = {
            IconButton(
                onClick = {
                    viewModel.resetCustomCss()
                },
                enabled = !isLoading
            ) {
                Icon(
                    imageVector = Icons.Default.RestartAlt,
                    contentDescription = stringResource(R.string.css_editor_reset)
                )
            }
            FilledTonalButton(
                onClick = {
                    val textToSave = editorInstance?.text?.toString() ?: currentDraft.orEmpty()
                    currentDraft = textToSave
                    viewModel.saveCustomCss(textToSave)
                },
                enabled = !isLoading,
                modifier = Modifier.padding(end = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.css_editor_save),
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        },
        bottomBar = {
            CssSymbolToolbar(
                onInsertSymbol = { symbol ->
                    editorInstance?.let { editor ->
                        val cursor = editor.cursor
                        editor.text.insert(cursor.leftLine, cursor.leftColumn, symbol)
                    }
                }
            )
        },
        featherEnabled = false,
        contentHorizontalPadding = 0.dp,
        contentTopSpacing = 0.dp,
        contentBottomSpacing = 0.dp,
        modifier = modifier,
    ) { innerPadding ->
        if (!isLoading) {
            AndroidView(
                factory = { ctx ->
                    CodeEditor(ctx).apply {
                        colorScheme = if (isDark) SchemeDarcula() else SchemeEclipse()
                        typefaceText = Typeface.MONOSPACE
                        isLineNumberEnabled = true
                        setTextSize(14f)
                        setText(currentDraft ?: DEFAULT_CSS_TEMPLATE)
                        setEditorLanguage(SimpleCssLanguage())
                        subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                            textChangeFlow.tryEmit(Unit)
                        }
                        editorInstance = this
                    }
                },
                update = { editor ->
                    editor.colorScheme = if (isDark) SchemeDarcula() else SchemeEclipse()
                },
                onRelease = { editor ->
                    currentDraft = editor.text.toString()
                    editor.release()
                    editorInstance = null
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
    }
}

// endregion

// region 2. Supporting Toolbar Component

@Composable
private fun CssSymbolToolbar(
    onInsertSymbol: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CSS_SYMBOLS.forEach { symbol ->
                Surface(
                    onClick = { onInsertSymbol(symbol) },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Text(
                        text = symbol,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Preview(name = "CSS Symbol Toolbar Preview", showBackground = true)
@Composable
private fun CssSymbolToolbarPreview() {
    AperireTheme {
        CssSymbolToolbar(onInsertSymbol = {})
    }
}

// endregion

// region 3. Sora Editor CSS Lexical Analyzer

private class SimpleCssLanguage : EmptyLanguage() {
    private val analyzeManager = CssAnalyzeManager()

    override fun getAnalyzeManager(): AnalyzeManager = analyzeManager

    private class CssAnalyzeManager : SimpleAnalyzeManager<Unit>() {
        override fun analyze(
            content: StringBuilder,
            delegate: Delegate<Unit>
        ): Styles {
            val builder = MappedSpans.Builder()
            val length = content.length
            var lineIndex = 0
            var lineStart = 0
            var inComment = false

            while (lineStart < length) {
                if (delegate.isCancelled) return Styles(builder.build())

                var lineEnd = content.indexOf('\n', lineStart)
                if (lineEnd == -1) lineEnd = length
                val lineLength = lineEnd - lineStart

                if (lineLength == 0) {
                    builder.addIfNeeded(lineIndex, 0, textStyle(EditorColorScheme.TEXT_NORMAL))
                    lineIndex++
                    lineStart = lineEnd + 1
                    continue
                }

                var col = 0
                while (col < lineLength) {
                    if (delegate.isCancelled) return Styles(builder.build())
                    val globalIdx = lineStart + col

                    // 1. 多行注释 /* ... */
                    if (inComment) {
                        val endIdx = indexOfSubstring(content, "*/", globalIdx, lineEnd)
                        if (endIdx != -1) {
                            builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.COMMENT, italic = true))
                            col = endIdx - lineStart + 2
                            inComment = false
                            builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        } else {
                            builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.COMMENT, italic = true))
                            col = lineLength
                        }
                        continue
                    }

                    if (startsWithSubstring(content, "/*", globalIdx, lineEnd)) {
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.COMMENT, italic = true))
                        inComment = true
                        col += 2
                        continue
                    }

                    val ch = content[globalIdx]

                    // 2. 标点符号与花括号
                    if (ch == '{' || ch == '}' || ch == ';' || ch == ':') {
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.OPERATOR))
                        col++
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        continue
                    }

                    // 3. 颜色 Hex 或 ID 选择器 #
                    if (ch == '#') {
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.LITERAL))
                        col++
                        while (col < lineLength && isIdentifierChar(content[lineStart + col])) {
                            col++
                        }
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        continue
                    }

                    // 4. 类选择器 .class
                    if (ch == '.') {
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.ATTRIBUTE_NAME))
                        col++
                        while (col < lineLength && isIdentifierChar(content[lineStart + col])) {
                            col++
                        }
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        continue
                    }

                    // 5. 字符串 "..." 或 '...'
                    if (ch == '"' || ch == '\'') {
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.ATTRIBUTE_VALUE))
                        val quote = ch
                        col++
                        while (col < lineLength && content[lineStart + col] != quote) {
                            if (content[lineStart + col] == '\\' && col + 1 < lineLength) col++
                            col++
                        }
                        if (col < lineLength) col++
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        continue
                    }

                    // 6. 数值与单位 (12px, 1.5em, 100%)
                    if (ch.isDigit() || (ch == '-' && col + 1 < lineLength && content[lineStart + col + 1].isDigit())) {
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.LITERAL))
                        while (col < lineLength && (content[lineStart + col].isLetterOrDigit() || content[lineStart + col] == '.' || content[lineStart + col] == '%')) {
                            col++
                        }
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        continue
                    }

                    // 7. 单词（属性名、标签名或关键字）
                    if (ch.isLetter() || ch == '-' || ch == '!') {
                        val wordStart = col
                        while (col < lineLength && (isIdentifierChar(content[lineStart + col]) || content[lineStart + col] == '!')) {
                            col++
                        }
                        val word = content.substring(lineStart + wordStart, lineStart + col)

                        var nextNonSpace = lineStart + col
                        while (nextNonSpace < lineEnd && (content[nextNonSpace] == ' ' || content[nextNonSpace] == '\t')) {
                            nextNonSpace++
                        }
                        val isProperty = nextNonSpace < lineEnd && content[nextNonSpace] == ':'

                        val colorId = when {
                            word.startsWith("!") -> EditorColorScheme.KEYWORD
                            isProperty -> EditorColorScheme.KEYWORD
                            word in CSS_TAGS -> EditorColorScheme.HTML_TAG
                            word in CSS_KEYWORDS -> EditorColorScheme.ATTRIBUTE_VALUE
                            else -> EditorColorScheme.TEXT_NORMAL
                        }
                        builder.addIfNeeded(lineIndex, wordStart, textStyle(colorId))
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        continue
                    }

                    col++
                }

                lineIndex++
                lineStart = lineEnd + 1
            }

            return Styles(builder.build())
        }

        private fun isIdentifierChar(c: Char): Boolean =
            c.isLetterOrDigit() || c == '-' || c == '_'

        private fun startsWithSubstring(sb: StringBuilder, prefix: String, start: Int, end: Int): Boolean {
            if (start + prefix.length > end) return false
            for (i in prefix.indices) {
                if (sb[start + i] != prefix[i]) return false
            }
            return true
        }

        private fun indexOfSubstring(sb: StringBuilder, target: String, start: Int, end: Int): Int {
            val limit = end - target.length
            for (i in start..limit) {
                var matched = true
                for (j in target.indices) {
                    if (sb[i + j] != target[j]) {
                        matched = false
                        break
                    }
                }
                if (matched) return i
            }
            return -1
        }
    }

    companion object {
        private val CSS_TAGS = setOf(
            "body", "p", "h1", "h2", "h3", "h4", "h5", "h6", "div", "span",
            "blockquote", "em", "strong", "a", "img", "ul", "ol", "li", "hr"
        )
        private val CSS_KEYWORDS = setOf(
            "inherit", "initial", "unset", "none", "auto", "bold", "italic",
            "normal", "sans-serif", "serif", "monospace", "center", "left",
            "right", "justify", "block", "inline", "inline-block", "flex", "grid"
        )
    }
}

// endregion
