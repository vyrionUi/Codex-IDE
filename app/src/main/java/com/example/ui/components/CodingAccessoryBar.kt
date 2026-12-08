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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardTab
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.editor.EditorController
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalCodeXColors

private data class QuickKey(
    val label: String,
    val insertText: String,
    val moveBack: Int = 0
)

private val CodingQuickKeys = listOf(
    QuickKey("( )", "()", 1),
    QuickKey("{ }", "{}", 1),
    QuickKey("[ ]", "[]", 1),
    QuickKey("< >", "<>", 1),
    QuickKey(";", ";"),
    QuickKey(":", ":"),
    QuickKey("=", "="),
    QuickKey("+", "+"),
    QuickKey("-", "-"),
    QuickKey("*", "*"),
    QuickKey("/", "/"),
    QuickKey("_", "_"),
    QuickKey("'", "''", 1),
    QuickKey("\"", "\"\"", 1),
    QuickKey("#", "#"),
    QuickKey("@", "@"),
    QuickKey("!", "!"),
    QuickKey("&", "&"),
    QuickKey("|", "|")
)

@Composable
fun CodingAccessoryBar(
    controller: EditorController,
    tabWidth: Int,
    modifier: Modifier = Modifier
) {
    val colors = LocalCodeXColors.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.panel)
            .testTag("coding_accessory_bar")
    ) {
        HorizontalDivider(color = colors.border, thickness = 1.dp)

        // Row 1: Action controls (Tab, Arrows, Undo, Redo, Select All)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AccessoryIconKey(
                icon = Icons.AutoMirrored.Filled.KeyboardTab,
                label = "Tab",
                description = "Insertar tabulación",
                testTag = "key_tab",
                onClick = { controller.insertText(" ".repeat(tabWidth)) }
            )
            AccessoryIconKey(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                label = null,
                description = "Mover cursor a la izquierda",
                testTag = "key_left",
                onClick = { controller.moveLeft() }
            )
            AccessoryIconKey(
                icon = Icons.Filled.KeyboardArrowUp,
                label = null,
                description = "Mover cursor arriba",
                testTag = "key_up",
                onClick = { controller.moveUp() }
            )
            AccessoryIconKey(
                icon = Icons.Filled.KeyboardArrowDown,
                label = null,
                description = "Mover cursor abajo",
                testTag = "key_down",
                onClick = { controller.moveDown() }
            )
            AccessoryIconKey(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                label = null,
                description = "Mover cursor a la derecha",
                testTag = "key_right",
                onClick = { controller.moveRight() }
            )
            Spacer(modifier = Modifier.width(4.dp))
            AccessoryIconKey(
                icon = Icons.AutoMirrored.Filled.Undo,
                label = null,
                description = "Deshacer",
                testTag = "key_undo",
                onClick = { controller.undo() }
            )
            AccessoryIconKey(
                icon = Icons.AutoMirrored.Filled.Redo,
                label = null,
                description = "Rehacer",
                testTag = "key_redo",
                onClick = { controller.redo() }
            )
            AccessoryIconKey(
                icon = Icons.Filled.SelectAll,
                label = "Selec.",
                description = "Seleccionar todo el texto",
                testTag = "key_select_all",
                onClick = { controller.selectAll() }
            )
        }

        // Row 2: Programming symbols
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 6.dp, end = 6.dp, bottom = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CodingQuickKeys.forEach { key ->
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.panelSecondary)
                        .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                        .clickable { controller.insertText(key.insertText, key.moveBack) }
                        .padding(horizontal = 10.dp)
                        .semantics { contentDescription = "Insertar ${key.label}" }
                        .testTag("key_sym_${key.label}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = key.label,
                        color = colors.textPrimary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun AccessoryIconKey(
    icon: ImageVector,
    label: String?,
    description: String,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = LocalCodeXColors.current
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(colors.panelSecondary)
            .border(1.dp, colors.border, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
            .semantics { contentDescription = description }
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(16.dp)
        )
        if (label != null) {
            Text(
                text = label,
                color = colors.textPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
