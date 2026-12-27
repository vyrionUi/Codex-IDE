package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.ConsoleEntry
import com.example.model.EditorTab
import com.example.ui.components.ConsolePanel
import com.example.ui.theme.LocalCodeXColors

@Composable
fun ConsoleScreen(
    entries: List<ConsoleEntry>,
    activeTab: EditorTab?,
    onRunOrValidate: () -> Unit,
    onEntryClick: (com.example.model.ConsoleEntry) -> Unit = {},
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCodeXColors.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp)
                .padding(8.dp)
        ) {
            ConsolePanel(
                entries = entries,
                activeTab = activeTab,
                onRunOrValidate = onRunOrValidate,
                onClear = onClear,
                onClose = null,
                onEntryClick = onEntryClick,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
