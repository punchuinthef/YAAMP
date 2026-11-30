package com.punchuinthef.yaamp.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = Purple80,
    secondary = PurpleGrey80,
    tertiary = Pink80
)

private val LightColorScheme = lightColorScheme(
    primary = Purple40,
    secondary = PurpleGrey40,
    tertiary = Pink40

    /* Other default colors to override
    background = Color(0xFFFFFBFE),
    surface = Color(0xFFFFFBFE),
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onBackground = Color(0xFF1C1B1F),
    onSurface = Color(0xFF1C1B1F),
    */
)

enum class ThemeMode(val label: String) {
    LIGHT("Light"), DARK("Dark"), SYSTEM("Follow System"), OLED("OLED")
}

class AppearanceState(context: android.content.Context) {
    private val prefs = context.applicationContext.getSharedPreferences("appearance", 0)
    var mode by mutableStateOf(ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM)
        private set
    fun select(value: ThemeMode) {
        mode = value
        prefs.edit().putString("theme", value.name).apply()
    }
}

val LocalAppearance = staticCompositionLocalOf<AppearanceState> { error("Appearance not provided") }

@Composable
fun YAAMPTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val appearance = remember(context.applicationContext) { AppearanceState(context.applicationContext) }
    val dark = when (appearance.mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        else -> true
    }
    val base = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) DarkColorScheme else LightColorScheme
    val scheme = if (appearance.mode == ThemeMode.OLED) base.copy(
        background = Color.Black, surface = Color.Black,
        surfaceDim = Color.Black, surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF101010), surfaceContainer = Color(0xFF151515),
        surfaceContainerHigh = Color(0xFF202020), surfaceContainerHighest = Color(0xFF292929),
        surfaceVariant = Color(0xFF202020), surfaceTint = Color.Transparent
    ) else base
    SideEffect {
        (context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalAppearance provides appearance) {
        MaterialTheme(colorScheme = scheme, typography = Typography, content = content)
    }
}
