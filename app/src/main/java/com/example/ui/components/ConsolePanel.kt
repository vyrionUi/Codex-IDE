package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ConsoleEntry
import com.example.model.ConsoleLevel
import com.example.model.EditorTab
import com.example.model.ExecutionCapability
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalCodeXColors

@Composable
fun ConsolePanel(
    entries: List<ConsoleEntry>,
    activeTab: EditorTab?,
    onRunOrValidate: () -> Unit,
    onClear: () -> Unit,
    onClose: (() -> Unit)? = null,
    onEntryClick: (ConsoleEntry) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalCodeXColors.current
    var selectedFilter by remember { mutableStateOf<ConsoleLevel?>(null) }

    val filtered = remember(entries, selectedFilter) {
        if (selectedFilter == null) entries
        else entries.filter { it.level == selectedFilter }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.panel)
            .testTag("console_panel")
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.panelSecondary)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CONSOLA DE SALIDA",
                color = colors.textPrimary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp
            )
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChipPill("Todos", selectedFilter == null) { selectedFilter = null }
                FilterChipPill("Info", selectedFilter == ConsoleLevel.INFO) { selectedFilter = ConsoleLevel.INFO }
                FilterChipPill("Avisos", selectedFilter == ConsoleLevel.WARN) { selectedFilter = ConsoleLevel.WARN }
                FilterChipPill("Errores", selectedFilter == ConsoleLevel.ERROR) { selectedFilter = ConsoleLevel.ERROR }
            }
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(32.dp).testTag("console_clear_btn")
            ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = "Limpiar consola", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
            if (onClose != null) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(32.dp).testTag("console_close_btn")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar consola", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Honest Execution Capability Panel
        if (activeTab != null) {
            val cap = activeTab.language.executionCapability
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.background)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${activeTab.language.displayName} · ${cap.label}",
                        color = when (cap) {
                            ExecutionCapability.WEB_PREVIEW -> colors.success
                            ExecutionCapability.LOCAL_VALIDATION -> colors.info
                            ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED -> colors.warning
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = cap.detail,
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onRunOrValidate,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.testTag("console_run_btn")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = when (cap) {
                            ExecutionCapability.WEB_PREVIEW -> "Ejecutar Web"
                            ExecutionCapability.LOCAL_VALIDATION -> "Validar"
                            ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED -> "Verificar"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            HorizontalDivider(color = colors.border, thickness = 1.dp)
        }

        // Console output list
        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Sin mensajes en la consola. Los registros de WebView, validaciones y operaciones de archivo aparecerán aquí.",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(filtered, key = { it.id }) { entry ->
                    val tint = when (entry.level) {
                        ConsoleLevel.INFO -> colors.info
                        ConsoleLevel.SUCCESS -> colors.success
                        ConsoleLevel.WARN -> colors.warning
                        ConsoleLevel.ERROR -> colors.error
                    }
                    val icon = when (entry.level) {
                        ConsoleLevel.INFO -> Icons.Filled.Info
                        ConsoleLevel.SUCCESS -> Icons.Filled.CheckCircle
                        ConsoleLevel.WARN -> Icons.Filled.Warning
                        ConsoleLevel.ERROR -> Icons.Filled.Error
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.background.copy(alpha = 0.65f))
                            .clickable(enabled = entry.tabId != null) { onEntryClick(entry) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(icon, contentDescription = entry.level.name, tint = tint, modifier = Modifier.size(15.dp).padding(top = 2.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = entry.timestamp,
                                    color = colors.textSecondary,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = "[${entry.source}]",
                                    color = tint,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = entry.message,
                                color = colors.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp
                            )
                            if (entry.tabId != null) {
                                Text("Toca para ir a la línea", color = colors.accent, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalCodeXColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (selected) colors.accent.copy(alpha = 0.2f) else colors.panel)
            .border(
                1.dp,
                if (selected) colors.accent else colors.border,
                RoundedCornerShape(4.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = if (selected) colors.accent else colors.textSecondary,
            style = MaterialTheme.typography.labelMedium
        )
    }
}
