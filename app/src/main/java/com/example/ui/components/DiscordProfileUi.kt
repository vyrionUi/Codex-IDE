package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.discord.DiscordAccountState
import com.example.discord.DiscordPresenceStatus
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.ui.theme.LocalCodeXColors

/**
 * Perfil de Discord mostrado en la UI. Vacío mientras no haya sesión iniciada (se muestra un
 * icono genérico); con sesión trae el nombre, el @usuario y la URL del avatar.
 */
data class DiscordProfile(
    val displayName: String? = null,
    val handle: String? = null,
    val avatarUrl: String? = null
)

fun DiscordAccountState.toDiscordProfile(): DiscordProfile = when (this) {
    is DiscordAccountState.SignedIn -> DiscordProfile(
        displayName = profile.displayName,
        handle = "@" + profile.username,
        avatarUrl = profile.avatarUrl
    )
    else -> DiscordProfile()
}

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

private val avatarCache = ConcurrentHashMap<String, ImageBitmap>()

private fun downloadAvatar(url: String): ImageBitmap? = runCatching {
    // Solo CDN por HTTPS; se pide un tamaño pequeño si la URL no trae parámetros.
    if (!url.startsWith("https://")) return@runCatching null
    val finalUrl = if (url.contains('?')) url else "$url?size=128"
    val conn = URL(finalUrl).openConnection() as HttpURLConnection
    try {
        conn.connectTimeout = 8_000
        conn.readTimeout = 8_000
        conn.inputStream.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
    } finally {
        conn.disconnect()
    }
}.getOrNull()

/** Círculo con el avatar de Discord; si no hay (o aún carga) se muestra un icono genérico. */
@Composable
fun DiscordAvatar(
    size: androidx.compose.ui.unit.Dp = 40.dp,
    modifier: Modifier = Modifier,
    avatarUrl: String? = null
) {
    val colors = LocalCodeXColors.current
    val bitmap by produceState<ImageBitmap?>(initialValue = avatarUrl?.let { avatarCache[it] }, avatarUrl) {
        if (avatarUrl == null) {
            value = null
            return@produceState
        }
        val cached = avatarCache[avatarUrl]
        if (cached != null) {
            value = cached
            return@produceState
        }
        value = withContext(Dispatchers.IO) { downloadAvatar(avatarUrl) }?.also { avatarCache[avatarUrl] = it }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.panelSecondary),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = "Avatar de Discord",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = "Discord",
                tint = colors.textSecondary,
                modifier = Modifier.size(size * 0.55f)
            )
        }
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
        DiscordAvatar(size = 34.dp, avatarUrl = profile.avatarUrl)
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
                text = (profile.handle?.let { "$it · " } ?: "") + "Estado: " + discordStatusShortLabel(status),
                color = discordStatusColor(status),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
