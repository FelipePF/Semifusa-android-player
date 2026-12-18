package io.github.felipepf.semifusa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private sealed interface MdBlock {
    @Immutable
    data class Heading(val level: Int, val text: String) : MdBlock

    @Immutable
    data class Bullet(val indentLevel: Int, val text: String) : MdBlock

    @Immutable
    data class Numbered(val number: String, val indentLevel: Int, val text: String) : MdBlock

    @Immutable
    data class Quote(val text: String) : MdBlock

    @Immutable
    data class Paragraph(val text: String) : MdBlock

    data object Divider : MdBlock
}

private val NUMBERED_LIST_REGEX = Regex("""^(\d+[.)])\s+(.*)$""")
private val HORIZONTAL_RULE_REGEX = Regex("""^([-*_]\s*){3,}$""")

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
    val lines = normalized.lines()
    val blocks = ArrayList<MdBlock>(lines.size)

    for (line in lines) {
        val trimmedEnd = line.trimEnd()
        val trimmed = trimmedEnd.trim()
        if (trimmed.isEmpty()) continue

        // Horizontal rule
        if (HORIZONTAL_RULE_REGEX.matches(trimmed)) {
            blocks.add(MdBlock.Divider)
            continue
        }

        // Headings (#, ##, ###, ####)
        if (trimmed.startsWith('#')) {
            val hashes = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 6)
            val rest = trimmed.substring(hashes).trim()
            if (rest.isNotEmpty()) {
                blocks.add(MdBlock.Heading(hashes, rest))
                continue
            }
        }

        // Blockquote (> ...)
        if (trimmed.startsWith(">")) {
            val quoteText = trimmed.removePrefix(">").trim()
            if (quoteText.isNotEmpty()) {
                blocks.add(MdBlock.Quote(quoteText))
                continue
            }
        }

        // Indentation level for nested lists (2+ leading spaces or tab)
        var leadingSpaces = 0
        for (ch in line) {
            if (ch == ' ') leadingSpaces++
            else if (ch == '\t') leadingSpaces += 2
            else break
        }
        val indentLevel = (leadingSpaces / 2).coerceIn(0, 3)

        // Unordered bullet (- , * , + , • )
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ") || trimmed.startsWith("• ")) {
            val itemText = trimmed.substring(2).trim()
            if (itemText.isNotEmpty()) {
                blocks.add(MdBlock.Bullet(indentLevel, itemText))
                continue
            }
        }

        // Ordered list (1. , 2) )
        val numMatch = NUMBERED_LIST_REGEX.matchEntire(trimmed)
        if (numMatch != null) {
            blocks.add(MdBlock.Numbered(numMatch.groupValues[1], indentLevel, numMatch.groupValues[2].trim()))
            continue
        }

        blocks.add(MdBlock.Paragraph(trimmed))
    }

    return blocks
}

private fun parseInlineMarkdown(
    text: String,
    strongColor: Color,
    codeColor: Color,
    codeBgColor: Color,
    linkColor: Color,
): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        val n = text.length
        while (i < n) {
            // Inline code: `...`
            if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            color = codeColor,
                            background = codeBgColor,
                            fontWeight = FontWeight.Medium,
                        )
                    ) {
                        append(" ")
                        append(text.substring(i + 1, end))
                        append(" ")
                    }
                    i = end + 1
                    continue
                }
            }

            // Bold: **...** or __...__
            if (i + 1 < n && ((text[i] == '*' && text[i + 1] == '*') || (text[i] == '_' && text[i + 1] == '_'))) {
                val delim = text.substring(i, i + 2)
                val end = text.indexOf(delim, i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = strongColor)) {
                        append(
                            parseInlineMarkdown(
                                text = text.substring(i + 2, end),
                                strongColor = strongColor,
                                codeColor = codeColor,
                                codeBgColor = codeBgColor,
                                linkColor = linkColor,
                            )
                        )
                    }
                    i = end + 2
                    continue
                }
            }

            // Strikethrough: ~~...~~
            if (i + 1 < n && text[i] == '~' && text[i + 1] == '~') {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                    continue
                }
            }

            // Markdown link: [label](url)
            if (text[i] == '[') {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(i + 1, closeBracket)
                        withStyle(
                            SpanStyle(
                                color = linkColor,
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.Underline,
                            )
                        ) {
                            append(label)
                        }
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // Italic: *...* or _..._ (avoid matching mid-word underscores like semifusa_att)
            if (text[i] == '*' || (text[i] == '_' && (i == 0 || text[i - 1].isWhitespace() || text[i - 1] == '('))) {
                val marker = text[i]
                val end = text.indexOf(marker, i + 1)
                if (end > i + 1 && !text[i + 1].isWhitespace() && !text[end - 1].isWhitespace()) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(
                            parseInlineMarkdown(
                                text = text.substring(i + 1, end),
                                strongColor = strongColor,
                                codeColor = codeColor,
                                codeBgColor = codeBgColor,
                                linkColor = linkColor,
                            )
                        )
                    }
                    i = end + 1
                    continue
                }
            }

            append(text[i])
            i++
        }
    }
}

/**
 * Lightweight, zero-dependency Compose Markdown renderer tailored for release notes.
 * Distinguishes headings (# / ## / ###), nested bullet lists, numbered lists, blockquotes,
 * dividers, bold/italic emphasis, inline code badges, and links using Material 3 theme colors.
 */
@Composable
fun MarkdownReleaseNotes(
    markdown: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    val colorScheme = MaterialTheme.colorScheme
    val bodyColor = colorScheme.onSurfaceVariant
    val strongColor = colorScheme.onSurface
    val primaryColor = colorScheme.primary
    val secondaryColor = colorScheme.secondary
    val codeBgColor = colorScheme.primaryContainer.copy(alpha = 0.45f)

    val bodyStyle = if (compact) {
        MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp)
    } else {
        MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
    ) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MdBlock.Heading -> {
                    if (index > 0) {
                        Spacer(Modifier.height(if (block.level <= 2) 6.dp else 4.dp))
                    }
                    val inlineText = remember(block.text, strongColor, primaryColor, codeBgColor) {
                        parseInlineMarkdown(block.text, strongColor, primaryColor, codeBgColor, primaryColor)
                    }
                    when (block.level) {
                        1 -> {
                            Text(
                                text = inlineText,
                                style = (if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
                                    .copy(fontWeight = FontWeight.ExtraBold),
                                color = strongColor,
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
                                color = colorScheme.outlineVariant.copy(alpha = 0.6f),
                            )
                        }
                        2 -> {
                            Text(
                                text = inlineText,
                                style = (if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium)
                                    .copy(fontWeight = FontWeight.Bold),
                                color = primaryColor,
                            )
                        }
                        3 -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(if (compact) 14.dp else 16.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(primaryColor)
                                )
                                Text(
                                    text = inlineText,
                                    style = (if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall)
                                        .copy(fontWeight = FontWeight.Bold),
                                    color = strongColor,
                                )
                            }
                        }
                        else -> {
                            Text(
                                text = inlineText,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = secondaryColor,
                            )
                        }
                    }
                }

                is MdBlock.Bullet -> {
                    val inlineText = remember(block.text, strongColor, primaryColor, codeBgColor) {
                        parseInlineMarkdown(block.text, strongColor, primaryColor, codeBgColor, primaryColor)
                    }
                    val startPadding = (block.indentLevel * 14).dp
                    val bulletGlyph = if (block.indentLevel == 0) "•" else "◦"
                    val bulletColor = if (block.indentLevel == 0) primaryColor else secondaryColor
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = startPadding),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = bulletGlyph,
                            style = bodyStyle.copy(fontWeight = FontWeight.Bold),
                            color = bulletColor,
                        )
                        Text(
                            text = inlineText,
                            style = bodyStyle,
                            color = bodyColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MdBlock.Numbered -> {
                    val inlineText = remember(block.text, strongColor, primaryColor, codeBgColor) {
                        parseInlineMarkdown(block.text, strongColor, primaryColor, codeBgColor, primaryColor)
                    }
                    val startPadding = (block.indentLevel * 14).dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = startPadding),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = block.number,
                            style = bodyStyle.copy(fontWeight = FontWeight.Bold),
                            color = primaryColor,
                        )
                        Text(
                            text = inlineText,
                            style = bodyStyle,
                            color = bodyColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MdBlock.Quote -> {
                    val inlineText = remember(block.text, strongColor, primaryColor, codeBgColor) {
                        parseInlineMarkdown(block.text, strongColor, primaryColor, codeBgColor, primaryColor)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(16.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(primaryColor.copy(alpha = 0.65f))
                        )
                        Text(
                            text = inlineText,
                            style = bodyStyle.copy(fontStyle = FontStyle.Italic),
                            color = bodyColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MdBlock.Paragraph -> {
                    val inlineText = remember(block.text, strongColor, primaryColor, codeBgColor) {
                        parseInlineMarkdown(block.text, strongColor, primaryColor, codeBgColor, primaryColor)
                    }
                    Text(
                        text = inlineText,
                        style = bodyStyle,
                        color = bodyColor,
                    )
                }

                MdBlock.Divider -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}
