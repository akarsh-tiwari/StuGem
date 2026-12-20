package com.example.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.ui.theme.SyntaxComment
import com.example.ui.theme.SyntaxKeyword
import com.example.ui.theme.SyntaxNumber
import com.example.ui.theme.SyntaxString
import com.example.ui.theme.SyntaxType
import com.example.ui.theme.TextPrimary

object CodeHighlightUtils {
    private val KEYWORDS = setOf(
        "package", "import", "class", "object", "interface", "fun", "val", "var",
        "return", "if", "else", "when", "for", "while", "try", "catch", "finally",
        "override", "private", "public", "internal", "suspend", "data", "sealed", "enum",
        "function", "const", "let", "async", "await", "export", "default", "true", "false", "null",
        "name", "on", "jobs", "steps", "uses", "run", "with", "env"
    )

    private val TOKEN_REGEX = Regex(
        """(//.*|#.*|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|\b\d+(?:\.\d+)?\b|\b[A-Z][A-Za-z0-9_]*\b|\b[a-z_][a-zA-Z0-9_]*\b)"""
    )

    fun highlightLine(line: String): AnnotatedString = buildAnnotatedString {
        append(line)
        addStyle(SpanStyle(color = TextPrimary), 0, line.length)
        TOKEN_REGEX.findAll(line).forEach { match ->
            val token = match.value
            val start = match.range.first
            val end = match.range.last + 1
            val style = when {
                token.startsWith("//") || token.startsWith("#") ->
                    SpanStyle(color = SyntaxComment)
                token.startsWith("\"") || token.startsWith("'") ->
                    SpanStyle(color = SyntaxString)
                token.first().isDigit() ->
                    SpanStyle(color = SyntaxNumber)
                KEYWORDS.contains(token) ->
                    SpanStyle(color = SyntaxKeyword, fontWeight = FontWeight.Medium)
                token.first().isUpperCase() ->
                    SpanStyle(color = SyntaxType)
                else -> null
            }
            if (style != null) {
                addStyle(style, start, end)
            }
        }
    }
}
