package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LanguageId
import com.example.ui.theme.CodexAccent
import com.example.ui.theme.CodexDarkTextPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun CodeXLogo(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    accentColor: Color = CodexAccent,
    foregroundColor: Color = CodexDarkTextPrimary
) {
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Logotipo de CodeX IDE" }
    ) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.13f

        // Left angle bracket '<'
        drawLine(
            color = accentColor,
            start = Offset(w * 0.42f, h * 0.22f),
            end = Offset(w * 0.16f, h * 0.50f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = accentColor,
            start = Offset(w * 0.16f, h * 0.50f),
            end = Offset(w * 0.42f, h * 0.78f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )

        // Right angle bracket '>'
        drawLine(
            color = accentColor,
            start = Offset(w * 0.58f, h * 0.22f),
            end = Offset(w * 0.84f, h * 0.50f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = accentColor,
            start = Offset(w * 0.84f, h * 0.50f),
            end = Offset(w * 0.58f, h * 0.78f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )

        // Center precision slash forming the X core
        drawLine(
            color = foregroundColor,
            start = Offset(w * 0.38f, h * 0.82f),
            end = Offset(w * 0.62f, h * 0.18f),
            strokeWidth = stroke * 0.9f,
            cap = StrokeCap.Round
        )

        // Outer subtle frame
        drawRoundRect(
            color = accentColor.copy(alpha = 0.28f),
            style = Stroke(width = w * 0.05f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.22f, w * 0.22f)
        )
    }
}

@Composable
fun LanguageBadge(
    language: LanguageId,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(language.badgeColor.copy(alpha = 0.16f))
            .border(0.75.dp, language.badgeColor.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = language.badgeText,
            color = language.badgeColor,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
