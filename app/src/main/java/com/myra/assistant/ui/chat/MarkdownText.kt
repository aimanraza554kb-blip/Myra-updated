package com.myra.assistant.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/**
 * Lightweight Markdown rendering for chat bubbles: **bold**, *italic*,
 * `code`, # headings and simple lists — plus a cleanup pass that flattens
 * the LaTeX the model sometimes emits ($...$, \times, R_f) into plain,
 * readable text.
 */
@Composable
fun MarkdownText(
    text: String,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier
) {
    val blocks = remember(text) { parseBlocks(flattenLatex(text)) }
    Column(modifier = modifier) {
        blocks.forEachIndexed { index, block ->
            if (index > 0) {
                Spacer(Modifier.height(if (block.gapBefore) 8.dp else 3.dp))
            }
            when (block.kind) {
                BlockKind.HEADING ->
                    Text(
                        buildInline(block.text),
                        color = color,
                        style = MaterialTheme.typography.titleSmall
                    )
                BlockKind.BULLET ->
                    Row {
                        Text("•  ", color = color, style = style)
                        Text(buildInline(block.text), color = color, style = style)
                    }
                BlockKind.NUMBERED ->
                    Row {
                        Text("${block.marker}  ", color = color, style = style)
                        Text(buildInline(block.text), color = color, style = style)
                    }
                BlockKind.PARA ->
                    Text(buildInline(block.text), color = color, style = style)
            }
        }
    }
}

private enum class BlockKind { PARA, HEADING, BULLET, NUMBERED }

private data class Block(
    val kind: BlockKind,
    val text: String,
    val marker: String = "",
    val gapBefore: Boolean = false
)

private val headingRegex = Regex("""^#{1,3}\s+(.*)$""")
private val bulletRegex = Regex("""^[-*•]\s+(.*)$""")
private val numberedRegex = Regex("""^(\d+)[.)]\s+(.*)$""")

private fun parseBlocks(text: String): List<Block> {
    val out = mutableListOf<Block>()
    var gap = false
    for (rawLine in text.lines()) {
        val line = rawLine.trim()
        if (line.isEmpty()) {
            gap = true
            continue
        }
        val heading = headingRegex.matchEntire(line)
        val numbered = numberedRegex.matchEntire(line)
        val bullet = bulletRegex.matchEntire(line)
        out += when {
            heading != null ->
                Block(BlockKind.HEADING, heading.groupValues[1], gapBefore = gap)
            numbered != null ->
                Block(
                    BlockKind.NUMBERED,
                    numbered.groupValues[2],
                    marker = numbered.groupValues[1] + ".",
                    gapBefore = gap
                )
            bullet != null ->
                Block(BlockKind.BULLET, bullet.groupValues[1], gapBefore = gap)
            else ->
                Block(BlockKind.PARA, line, gapBefore = gap)
        }
        gap = false
    }
    return out
}

/** Inline spans: **bold**, *italic*, `code`. Unbalanced markers stay literal. */
private fun buildInline(raw: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < raw.length) {
        when {
            raw.startsWith("**", i) -> {
                val end = raw.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(raw.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append("**")
                    i += 2
                }
            }
            raw[i] == '*' -> {
                val end = raw.indexOf('*', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(raw.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append('*')
                    i += 1
                }
            }
            raw[i] == '`' -> {
                val end = raw.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) {
                        append(raw.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append('`')
                    i += 1
                }
            }
            else -> {
                append(raw[i])
                i += 1
            }
        }
    }
}

/** Flatten LaTeX-ish model output into plain readable text. */
private fun flattenLatex(input: String): String {
    var t = input
    // Protect escaped dollars, unwrap $...$ math spans, restore the dollars.
    t = t.replace("\\$", "\u0001")
    t = Regex("""\$(.+?)\$""", RegexOption.DOT_MATCHES_ALL).replace(t) { it.groupValues[1] }
    t = t.replace("\u0001", "$")
    t = Regex("""\\frac\{([^{}]+)\}\{([^{}]+)\}""")
        .replace(t) { "${it.groupValues[1]}/${it.groupValues[2]}" }
    t = Regex("""\\(?:text|mathrm|mathbf|mathit)\{([^{}]+)\}""")
        .replace(t) { it.groupValues[1] }
    t = Regex("""_\{([^{}]+)\}""").replace(t) { it.groupValues[1] }
    t = Regex("""\^\{([^{}]+)\}""").replace(t) { "^${it.groupValues[1]}" }
    // R_f -> Rf, P_0 -> P0 (capital-letter subscripts only)
    t = Regex("""([A-Z])_(\w)""").replace(t) { "${it.groupValues[1]}${it.groupValues[2]}" }
    t = t.replace("\\times", "×")
        .replace("\\div", "÷")
        .replace("\\cdot", "·")
        .replace("\\leq", "≤")
        .replace("\\geq", "≥")
        .replace("\\approx", "≈")
        .replace("\\%", "%")
        .replace("\\_", "_")
    // Any leftover \command disappears.
    t = Regex("""\\[a-zA-Z]+""").replace(t, "")
    return t
}
