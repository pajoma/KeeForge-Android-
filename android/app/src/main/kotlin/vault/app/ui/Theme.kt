package vault.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** KeeForge's meaning-bearing colours, from `docs/design-system/tokens.json`. The accent is the phone's own. */
@Immutable
class VaultColors(
    val digit: Color,
    val symbol: Color,
    val danger: Color,
    val warning: Color,
    val success: Color,
) {
    val tileCodes = Color(0xFFFFB800)
    val tileTags = Color(0xFFAF52DE)
    val tileTrash = Color(0xFFFF8A00)
}

private val light = VaultColors(Color(0xFF2F7FF0), Color(0xFFE57A00), Color(0xFFD70015), Color(0xFFC46A00), Color(0xFF34C759))
private val dark = VaultColors(Color(0xFF6CB4FF), Color(0xFFFF9F0A), Color(0xFFFF453A), Color(0xFFFF9F0A), Color(0xFF30D158))

val LocalVaultColors = staticCompositionLocalOf { light }

@Composable
fun VaultTheme(content: @Composable () -> Unit) {
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val dynamic = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val scheme = if (isDark) {
        dynamic.copy(background = Color.Black, surface = Color.Black, surfaceContainer = Color(0xFF1C1C1E), surfaceContainerHigh = Color(0xFF2C2C2E))
    } else {
        dynamic.copy(background = Color(0xFFF2F2F7), surface = Color(0xFFF2F2F7), surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFE9E9EE))
    }
    CompositionLocalProvider(LocalVaultColors provides if (isDark) dark else light) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
