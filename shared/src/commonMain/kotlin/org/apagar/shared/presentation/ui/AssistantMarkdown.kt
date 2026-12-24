package org.apagar.shared.presentation.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import org.apagar.shared.presentation.ui.theme.HeroIceBlue
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.intellij.markdown.MarkdownElementTypes as Element
import org.intellij.markdown.MarkdownTokenTypes as Token
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.commonmark.CommonMarkFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser

private val codeStyle = SpanStyle(fontFamily = FontFamily.Monospace, background = HeroIceBlue)
private val headingStyle = SpanStyle(fontWeight = FontWeight.Bold, fontSize = 1.15.em)

/** Keep a single selectable text surface. Never execute HTML or load images from model output. */
internal fun formatAssistantReply(source: String): AnnotatedString {
    val root = MarkdownParser(CommonMarkFlavourDescriptor()).buildMarkdownTreeFromString(source)
    return buildAnnotatedString { renderNode(root, source) }
}

private fun AnnotatedString.Builder.renderNode(node: ASTNode, source: String) {
    fun children() = node.children.forEach { renderNode(it, source) }
    when (node.type) {
        Element.STRONG -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { children() }
        Element.EMPH -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { children() }
        Token.ATX_CONTENT, Token.SETEXT_CONTENT -> withStyle(headingStyle) { children() }
        Element.BLOCK_QUOTE -> withStyle(SpanStyle(color = InkMuted)) { children() }
        Element.CODE_SPAN, Element.CODE_BLOCK, Element.CODE_FENCE -> renderCode(node, source)
        Element.INLINE_LINK -> renderLink(node, source)
        else -> if (node.children.isEmpty()) renderToken(node, source) else children()
    }
}

private fun AnnotatedString.Builder.renderToken(node: ASTNode, source: String) {
    fun raw() = source.substring(node.startOffset, node.endOffset)
    when (node.type) {
        Token.EMPH -> if (node.parent?.type != Element.STRONG && node.parent?.type != Element.EMPH) append(raw())
        Token.ATX_HEADER, Token.SETEXT_1, Token.SETEXT_2 -> Unit
        Token.LIST_BULLET -> append(if (raw().last().isWhitespace()) "• " else "•")
        Token.BLOCK_QUOTE -> append("│ ")
        Token.HORIZONTAL_RULE -> append("────────")
        else -> append(raw())
    }
}

private fun AnnotatedString.Builder.renderCode(node: ASTNode, source: String) = withStyle(codeStyle) {
    when (node.type) {
        Element.CODE_SPAN -> append(source.substring(node.startOffset, node.endOffset).trim('`'))
        Element.CODE_FENCE -> {
            val lines = node.children.filter { it.type == Token.CODE_FENCE_CONTENT || it.type == Token.EOL }
            append(lines.joinToString("") { source.substring(it.startOffset, it.endOffset) }.trim('\n'))
        }
        else -> append(source.substring(node.startOffset, node.endOffset))
    }
}

private fun AnnotatedString.Builder.renderLink(node: ASTNode, source: String) {
    val label = node.children.firstOrNull { it.type == Element.LINK_TEXT }
    val url = node.children.firstOrNull { it.type == Element.LINK_DESTINATION }
    label?.children?.drop(1)?.dropLast(1)?.forEach { renderNode(it, source) }
    if (url != null) append(" (${source.substring(url.startOffset, url.endOffset)})")
}
