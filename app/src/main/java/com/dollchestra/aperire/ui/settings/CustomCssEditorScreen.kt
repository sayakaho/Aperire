package com.dollchestra.aperire.ui.settings

import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.readersettings.ReaderSettingsViewModel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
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

private const val DEFAULT_CSS_TEMPLATE = """/* Aperire - Custom CSS Stylesheet */

/* 全局正文与段落排版 */
body, p {
    line-height: 1.7;
    text-align: justify;
    margin-bottom: 0.8em;
}

/* 标题层级 */
h1, h2, h3 {
    font-weight: bold;
    text-align: center;
    margin-top: 1.2em;
    margin-bottom: 0.6em;
}

/* 引用块 */
blockquote {
    font-style: italic;
    opacity: 0.85;
    border-left: 3px solid currentColor;
    padding-left: 0.8em;
}

/* 行内强调 */
em, strong {
    color: inherit;
}
"""

/**
 * 阅读器全局自定义 CSS 样式编辑器页面。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomCssEditorScreen(
    onBack: () -> Unit,
    viewModel: ReaderSettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    var editorInstance by remember { mutableStateOf<CodeEditor?>(null) }
    val savedToastMessage = stringResource(R.string.css_editor_saved_toast)
    val resetToastMessage = stringResource(R.string.css_editor_reset_toast)

    val cssFile = remember { context.filesDir.resolve("custom_reader.css") }
    val initialCss = remember {
        if (cssFile.exists()) {
            val content = cssFile.readText()
            if (content.isNotBlank()) content else DEFAULT_CSS_TEMPLATE
        } else {
            DEFAULT_CSS_TEMPLATE
        }
    }

    // 主题深浅色随系统动态切换
    LaunchedEffect(isDark, editorInstance) {
        editorInstance?.colorScheme = if (isDark) SchemeDarcula() else SchemeEclipse()
    }

    AperireScaffold(
        modifier = modifier,
        topBar = {
            AperireTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.css_editor_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = {
                            editorInstance?.setText(DEFAULT_CSS_TEMPLATE)
                            if (cssFile.exists()) {
                                cssFile.delete()
                            }
                            viewModel.notifyCustomCssChanged()
                            Toast.makeText(context, resetToastMessage, Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = stringResource(R.string.css_editor_reset)
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            val textToSave = editorInstance?.text?.toString() ?: ""
                            cssFile.writeText(textToSave)
                            viewModel.notifyCustomCssChanged()
                            Toast.makeText(context, savedToastMessage, Toast.LENGTH_SHORT).show()
                        },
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
                }
            )
        },
        bottomBar = {
            // 移动端辅助符号输入条 (Quick Symbol Bar)
            CssSymbolToolbar(
                onInsertSymbol = { symbol ->
                    editorInstance?.let { editor ->
                        val cursor = editor.cursor
                        editor.text.insert(cursor.leftLine, cursor.leftColumn, symbol)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AndroidView(
                factory = { ctx ->
                    CodeEditor(ctx).apply {
                        colorScheme = if (isDark) SchemeDarcula() else SchemeEclipse()
                        typefaceText = Typeface.MONOSPACE
                        isLineNumberEnabled = true
                        setTextSize(14f)
                        setText(initialCss)
                        setEditorLanguage(SimpleCssLanguage())
                        editorInstance = this
                    }
                },
                update = { editor ->
                    editorInstance = editor
                },
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            editorInstance?.release()
        }
    }
}

private class SimpleCssLanguage : EmptyLanguage() {
    private val analyzeManager = CssAnalyzeManager()

    override fun getAnalyzeManager(): AnalyzeManager = analyzeManager

    private class CssAnalyzeManager : SimpleAnalyzeManager<Unit>() {
        override fun analyze(
            content: StringBuilder,
            delegate: Delegate<Unit>
        ): Styles {
            val builder = MappedSpans.Builder()
            val text = content.toString()
            val lines = text.split("\n")

            var inComment = false

            for (lineIndex in lines.indices) {
                val line = lines[lineIndex]
                if (line.isEmpty()) {
                    builder.addIfNeeded(lineIndex, 0, textStyle(EditorColorScheme.TEXT_NORMAL))
                    continue
                }

                var col = 0
                while (col < line.length) {
                    if (delegate.isCancelled) return Styles(builder.build())

                    // 1. 多行注释 /* ... */
                    if (inComment) {
                        val endIdx = line.indexOf("*/", col)
                        if (endIdx != -1) {
                            builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.COMMENT, italic = true))
                            col = endIdx + 2
                            inComment = false
                            builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        } else {
                            builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.COMMENT, italic = true))
                            col = line.length
                        }
                        continue
                    }

                    if (line.startsWith("/*", col)) {
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.COMMENT, italic = true))
                        inComment = true
                        col += 2
                        continue
                    }

                    val ch = line[col]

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
                        while (col < line.length && (line[col].isLetterOrDigit() || line[col] == '-' || line[col] == '_')) {
                            col++
                        }
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        continue
                    }

                    // 4. 类选择器 .class
                    if (ch == '.') {
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.ATTRIBUTE_NAME))
                        col++
                        while (col < line.length && (line[col].isLetterOrDigit() || line[col] == '-' || line[col] == '_')) {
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
                        while (col < line.length && line[col] != quote) {
                            if (line[col] == '\\' && col + 1 < line.length) col++
                            col++
                        }
                        if (col < line.length) col++
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        continue
                    }

                    // 6. 数值与单位 (12px, 1.5em, 100%)
                    if (ch.isDigit() || (ch == '-' && col + 1 < line.length && line[col + 1].isDigit())) {
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.LITERAL))
                        while (col < line.length && (line[col].isLetterOrDigit() || line[col] == '.' || line[col] == '%')) {
                            col++
                        }
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        continue
                    }

                    // 7. 单词（属性名、标签名或关键字）
                    if (ch.isLetter() || ch == '-' || ch == '!') {
                        val start = col
                        while (col < line.length && (line[col].isLetterOrDigit() || line[col] == '-' || line[col] == '_' || line[col] == '!')) {
                            col++
                        }
                        val word = line.substring(start, col)
                        val colorId = when {
                            word.startsWith("!") -> EditorColorScheme.KEYWORD
                            line.substring(col).trimStart().startsWith(":") -> EditorColorScheme.KEYWORD
                            word in CSS_TAGS -> EditorColorScheme.HTML_TAG
                            word in CSS_KEYWORDS -> EditorColorScheme.ATTRIBUTE_VALUE
                            else -> EditorColorScheme.TEXT_NORMAL
                        }
                        builder.addIfNeeded(lineIndex, start, textStyle(colorId))
                        builder.addIfNeeded(lineIndex, col, textStyle(EditorColorScheme.TEXT_NORMAL))
                        continue
                    }

                    col++
                }
            }

            return Styles(builder.build())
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

@Composable
private fun CssSymbolToolbar(
    onInsertSymbol: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val symbols = listOf("{", "}", ":", ";", ".", "#", "-", "%", "px", "em", "rem", "!", ",", "(", ")")

    Surface(
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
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
            symbols.forEach { symbol ->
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
