package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.discord.DiscordPresenceStatus
import com.example.ui.theme.LocalCodeXColors

/**
 * Perfil de Discord mostrado en la UI. Hoy no hay inicio de sesión OAuth, así que name/handle
 * llegan vacíos y la UI muestra un icono genérico; cuando exista el login se rellenan aquí.
 */
data class DiscordProfile(
    val displayName: String? = null,
    val handle: String? = null,
    val avatarUrl: String? = null
)

/** Texto corto para la etiqueta de estado ("Conectado", "Desconectado"…). */
fun discordStatusShortLabel(status: DiscordPresenceStatus): String = when (status) {
    DiscordPresenceStatus.Connected -> "Conectado"
    DiscordPresenceStatus.Connecting -> "Conectando…"
    DiscordPresenceStatus.Paused -> "En pausa"
    DiscordPresenceStatus.Disabled -> "Desactivado"
    DiscordPresenceStatus.NotConfigured -> "Sin configurar"
    DiscordPresenceStatus.SdkUnavailable -> "SDK no incluido"
    DiscordPresenceStatus.DiscordNotInstalled -> "Discord no instalado"
    is DiscordPresenceStatus.Disconnected -> "Desconectado"
    is DiscordPresenceStatus.Error -> "Error de conexión"
}

@Composable
fun discordStatusColor(status: DiscordPresenceStatus): Color {
    val colors = LocalCodeXColors.current
    return when (status) {
        DiscordPresenceStatus.Connected -> colors.success
        DiscordPresenceStatus.Connecting, DiscordPresenceStatus.Paused -> colors.warning
        DiscordPresenceStatus.Disabled -> colors.textSecondary
        else -> colors.error
    }
}

/** Etiqueta redondeada con punto de color: "● Conectado". */
@Composable
fun DiscordStatusPill(status: DiscordPresenceStatus, modifier: Modifier = Modifier) {
    val color = discordStatusColor(status)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(
            text = discordStatusShortLabel(status),
            color = color,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/** Círculo con el avatar (hoy un icono genérico). */
@Composable
fun DiscordAvatar(size: androidx.compose.ui.unit.Dp = 40.dp, modifier: Modifier = Modifier) {
    val colors = LocalCodeXColors.current
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.panelSecondary),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Person,
            contentDescription = "Discord",
            tint = colors.textSecondary,
            modifier = Modifier.size(size * 0.55f)
        )
    }
}

/**
 * Fila compacta del menú lateral del editor: icono · usuario · estado.
 * Solo muestra información del perfil, sin ajustes.
 */
@Composable
fun DiscordProfileRow(
    status: DiscordPresenceStatus,
    profile: DiscordProfile = DiscordProfile(),
    modifier: Modifier = Modifier
) {
    val colors = LocalCodeXColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        DiscordAvatar(size = 34.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = profile.displayName ?: "Discord",
                color = colors.textPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Estado: " + discordStatusShortLabel(status),
                color = discordStatusColor(status),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
