package com.lindajw.app.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.lindajw.app.data.AppSettings
import com.lindajw.app.data.ThemeKeys

/** 一套主题色的明暗配色。 */
data class AppPalette(
    val key: String,
    val name: String,
    val light: ColorScheme,
    val dark: ColorScheme
)

private fun lightScheme(
    primary: Long, onPrimary: Long,
    primaryContainer: Long, onPrimaryContainer: Long,
    secondary: Long, onSecondary: Long,
    secondaryContainer: Long, onSecondaryContainer: Long
) = lightColorScheme(
    primary = Color(primary),
    onPrimary = Color(onPrimary),
    primaryContainer = Color(primaryContainer),
    onPrimaryContainer = Color(onPrimaryContainer),
    secondary = Color(secondary),
    onSecondary = Color(onSecondary),
    secondaryContainer = Color(secondaryContainer),
    onSecondaryContainer = Color(onSecondaryContainer)
)

private fun darkScheme(
    primary: Long, onPrimary: Long,
    primaryContainer: Long, onPrimaryContainer: Long,
    secondary: Long, onSecondary: Long,
    secondaryContainer: Long, onSecondaryContainer: Long
) = darkColorScheme(
    primary = Color(primary),
    onPrimary = Color(onPrimary),
    primaryContainer = Color(primaryContainer),
    onPrimaryContainer = Color(onPrimaryContainer),
    secondary = Color(secondary),
    onSecondary = Color(onSecondary),
    secondaryContainer = Color(secondaryContainer),
    onSecondaryContainer = Color(onSecondaryContainer)
)

/** 常用配色，设置页可切换。 */
object AppPalettes {
    val items = listOf(
        AppPalette(
            ThemeKeys.FOREST, "林业绿",
            lightScheme(0xFF2E7D5B, 0xFFFFFFFF, 0xFFC8E6D4, 0xFF0B3B27,
                0xFF4F6F5E, 0xFFFFFFFF, 0xFFD7E7DC, 0xFF0E2B1B),
            darkScheme(0xFF81C7A3, 0xFF0B2C1D, 0xFF1E4D38, 0xFFD5F2E2,
                0xFF9ABBA8, 0xFF14291C, 0xFF2E4535, 0xFFD8E8DD)
        ),
        AppPalette(
            ThemeKeys.OCEAN, "深海蓝",
            lightScheme(0xFF2463A6, 0xFFFFFFFF, 0xFFD7E8FA, 0xFF0B355E,
                0xFF4B6B8A, 0xFFFFFFFF, 0xFFDCE8F2, 0xFF14293D),
            darkScheme(0xFF8CC1FF, 0xFF082B4D, 0xFF164673, 0xFFD7E8FA,
                0xFF9FBBD2, 0xFF14293D, 0xFF2B435A, 0xFFD7E5F0)
        ),
        AppPalette(
            ThemeKeys.VIOLET, "典雅紫",
            lightScheme(0xFF6750A4, 0xFFFFFFFF, 0xFFEADDFF, 0xFF21005D,
                0xFF625B71, 0xFFFFFFFF, 0xFFE8DEF8, 0xFF1D192B),
            darkScheme(0xFFCFBDF4, 0xFF371164, 0xFF4F378B, 0xFFEADDFF,
                0xFFCCC2DC, 0xFF332D41, 0xFF4A4458, 0xFFE8DEF8)
        ),
        AppPalette(
            ThemeKeys.ORANGE, "暖阳橙",
            lightScheme(0xFFB35B00, 0xFFFFFFFF, 0xFFFFE0B2, 0xFF3E1F00,
                0xFF7A5A3A, 0xFFFFFFFF, 0xFFF1DFC8, 0xFF2A1B0A),
            darkScheme(0xFFFFB87A, 0xFF4A2200, 0xFF7A3A00, 0xFFFFE0B2,
                0xFFD7B99A, 0xFF33210E, 0xFF4B3520, 0xFFF1DFC8)
        ),
        AppPalette(
            ThemeKeys.ROSE, "玫瑰红",
            lightScheme(0xFFB3265E, 0xFFFFFFFF, 0xFFF8BBD0, 0xFF3F001B,
                0xFF7A5260, 0xFFFFFFFF, 0xFFF2DDE4, 0xFF2C111B),
            darkScheme(0xFFFFA7C4, 0xFF4A0021, 0xFF7A1F43, 0xFFFFD1E3,
                0xFFD8B4C1, 0xFF3B1D28, 0xFF55313E, 0xFFF8BBD0)
        ),
        AppPalette(
            ThemeKeys.TEAL, "青碧色",
            lightScheme(0xFF00796B, 0xFFFFFFFF, 0xFFB2DFDB, 0xFF003831,
                0xFF4F6F6A, 0xFFFFFFFF, 0xFFD6E7E4, 0xFF0E2724),
            darkScheme(0xFF80DECB, 0xFF003832, 0xFF004D43, 0xFFB2DFDB,
                0xFF9CB9B4, 0xFF142825, 0xFF2B4541, 0xFFD6E7E4)
        )
    )

    fun get(key: String): AppPalette = items.firstOrNull { it.key == key } ?: items.first()
}

/** 小组件按当前主题与系统明暗模式取色。 */
data class WidgetColors(
    val cardBackground: Int,
    val rowBackground: Int,
    val nowBackground: Int,
    val text: Int,
    val textSecondary: Int,
    val accent: Int,
    val onNow: Int
)

fun widgetColors(context: Context): WidgetColors {
    val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    val scheme = AppPalettes.get(AppSettings.currentThemeKey(context)).let {
        if (dark) it.dark else it.light
    }
    return WidgetColors(
        cardBackground = scheme.surfaceContainerLowest.toArgb(),
        rowBackground = scheme.surfaceContainerLow.toArgb(),
        nowBackground = scheme.primaryContainer.toArgb(),
        text = scheme.onSurface.toArgb(),
        textSecondary = scheme.onSurfaceVariant.toArgb(),
        accent = scheme.primary.toArgb(),
        onNow = scheme.onPrimaryContainer.toArgb()
    )
}

@Composable
fun NEFUTheme(content: @Composable () -> Unit) {
    val palette = AppPalettes.get(AppSettings.themeKey.value)
    val colorScheme = if (isSystemInDarkTheme()) palette.dark else palette.light
    MaterialTheme(colorScheme = colorScheme, content = content)
}
