package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ExecutionCapability
import com.example.model.LanguageId
import com.example.ui.components.CodeXLogo
import com.example.ui.components.LanguageBadge
import com.example.ui.theme.LocalCodeXColors

@Composable
fun AboutScreen(
    modifier: Modifier = Modifier
) {
    val colors = LocalCodeXColors.current
    val languages = LanguageId.supportedProgrammingLanguages

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("about_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 900.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.panel)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CodeXLogo(size = 48.dp, accentColor = colors.accent, foregroundColor = colors.textPrimary)
                    Column {
                        Text(
                            text = "CodeX IDE",
                            color = colors.textPrimary,
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Versión 1.0 · Motor Sora Editor + Jetpack Compose",
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "IDE móvil nativo con resaltado de sintaxis multi-lenguaje, Storage Access Framework (DocumentFile), proyectos ZIP y vista previa web aislada.",
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            item {
                Text(
                    text = "MATRIZ DE CAPACIDADES POR LENGUAJE",
                    color = colors.accent,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "CodeX IDE separa explícitamente el soporte de edición del soporte de ejecución real en Android.",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            items(languages, key = { it.name }) { lang ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.panel)
                        .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LanguageBadge(lang)
                        Text(
                            text = lang.displayName,
                            color = colors.textPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = lang.extensions.joinToString(", ") { ".$it" },
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    HorizontalDivider(color = colors.border)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CapabilityTag("Resaltado", lang.hasSyntaxHighlighting, colors.success)
                        CapabilityTag("Autocompletado", lang.hasAutocomplete, colors.success)
                        val capColor = when (lang.executionCapability) {
                            ExecutionCapability.WEB_PREVIEW -> colors.success
                            ExecutionCapability.LOCAL_VALIDATION -> colors.info
                            ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED -> colors.warning
                        }
                        Text(
                            text = lang.executionCapability.label,
                            color = capColor,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CapabilityTag(label: String, enabled: Boolean, activeColor: androidx.compose.ui.graphics.Color) {
    val colors = LocalCodeXColors.current
    Text(
        text = if (enabled) "✓ $label" else "— $label",
        color = if (enabled) activeColor else colors.textSecondary,
        style = MaterialTheme.typography.labelMedium
    )
}
