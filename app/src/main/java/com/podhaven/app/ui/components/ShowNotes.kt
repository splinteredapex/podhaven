package com.podhaven.app.ui.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink

private val STAMP = Regex("""\b(?:(\d{1,2}):)?([0-5]?\d):([0-5]\d)\b""")

/** Parses "1:02:03" or "12:34" to ms. */
fun stampMs(m: MatchResult): Long {
    val h = m.groupValues[1].toLongOrNull() ?: 0
    return ((h * 3600) + m.groupValues[2].toLong() * 60 + m.groupValues[3].toLong()) * 1000
}

/** Show notes text where every timestamp (e.g. 12:34) is tappable and jumps to that point. */
@Composable
fun ShowNotesText(text: String, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val annotated = buildAnnotatedString {
        var last = 0
        STAMP.findAll(text).forEach { m ->
            append(text.substring(last, m.range.first))
            val ms = stampMs(m)
            withLink(LinkAnnotation.Clickable("t$ms", TextLinkStyles(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold))) { onSeek(ms) }) {
                append(m.value)
            }
            last = m.range.last + 1
        }
        append(text.substring(last))
    }
    Text(annotated, style = MaterialTheme.typography.bodyMedium, modifier = modifier.verticalScroll(rememberScrollState()))
}
