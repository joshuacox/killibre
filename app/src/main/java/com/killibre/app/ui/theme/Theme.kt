package com.killibre.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.killibre.app.data.AlertCategory

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF006773),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF9EEFFD),
    onPrimaryContainer = Color(0xFF001F24),
    secondary = Color(0xFF4A6267),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCDE7ED),
    onSecondaryContainer = Color(0xFF051F23),
    tertiary = Color(0xFF4F5E7E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD7E2FF),
    onTertiaryContainer = Color(0xFF0B1B37),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF6FAFA),
    onBackground = Color(0xFF171D1E),
    surface = Color(0xFFF6FAFA),
    onSurface = Color(0xFF171D1E),
    surfaceVariant = Color(0xFFDBE4E6),
    onSurfaceVariant = Color(0xFF3F484A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F4F5),
    surfaceContainer = Color(0xFFEAEFEF),
    surfaceContainerHigh = Color(0xFFE4E9EA),
    surfaceContainerHighest = Color(0xFFDEE3E4),
    outline = Color(0xFF6F797B),
    outlineVariant = Color(0xFFBFC8CA)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF6DD3E3),
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFF9EEFFD),
    secondary = Color(0xFFB1CBD0),
    onSecondary = Color(0xFF1C3439),
    secondaryContainer = Color(0xFF334B4F),
    onSecondaryContainer = Color(0xFFCDE7ED),
    tertiary = Color(0xFFB7C6EB),
    onTertiary = Color(0xFF21304D),
    tertiaryContainer = Color(0xFF384765),
    onTertiaryContainer = Color(0xFFD7E2FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1415),
    onBackground = Color(0xFFDEE3E4),
    surface = Color(0xFF0E1415),
    onSurface = Color(0xFFDEE3E4),
    surfaceVariant = Color(0xFF3F484A),
    onSurfaceVariant = Color(0xFFBFC8CA),
    surfaceContainerLowest = Color(0xFF090F10),
    surfaceContainerLow = Color(0xFF171D1E),
    surfaceContainer = Color(0xFF1B2122),
    surfaceContainerHigh = Color(0xFF252B2C),
    surfaceContainerHighest = Color(0xFF303637),
    outline = Color(0xFF899294),
    outlineVariant = Color(0xFF3F484A)
)

@Immutable
data class KillibreSemanticColors(
    val blockedSuccess: Color,
    val onBlockedSuccess: Color,
    val blockedContainer: Color,
    val onBlockedContainer: Color,
    val warningAmber: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val urgentLow: Color,
    val lowGlucose: Color,
    val highGlucose: Color,
    val signalLoss: Color,
    val sensorOther: Color
) {
    fun colorFor(category: AlertCategory): Color = when (category) {
        AlertCategory.URGENT_LOW -> urgentLow
        AlertCategory.LOW -> lowGlucose
        AlertCategory.HIGH -> highGlucose
        AlertCategory.SIGNAL_LOSS -> signalLoss
        AlertCategory.SENSOR_OTHER -> sensorOther
    }
}

private val LightSemanticColors = KillibreSemanticColors(
    blockedSuccess = Color(0xFF136F46),
    onBlockedSuccess = Color(0xFFFFFFFF),
    blockedContainer = Color(0xFFD4F5E2),
    onBlockedContainer = Color(0xFF072B1A),
    warningAmber = Color(0xFF9E5A00),
    warningContainer = Color(0xFFFFE6C2),
    onWarningContainer = Color(0xFF331B00),
    urgentLow = Color(0xFFC62828),
    lowGlucose = Color(0xFFD97706),
    highGlucose = Color(0xFFEA580C),
    signalLoss = Color(0xFF2563EB),
    sensorOther = Color(0xFF006773)
)

private val DarkSemanticColors = KillibreSemanticColors(
    blockedSuccess = Color(0xFF6FE0A8),
    onBlockedSuccess = Color(0xFF00381F),
    blockedContainer = Color(0xFF0C4D30),
    onBlockedContainer = Color(0xFFD4F5E2),
    warningAmber = Color(0xFFFFB74D),
    warningContainer = Color(0xFF4B2B00),
    onWarningContainer = Color(0xFFFFE0B2),
    urgentLow = Color(0xFFFF6B6B),
    lowGlucose = Color(0xFFFBBF24),
    highGlucose = Color(0xFFFB923C),
    signalLoss = Color(0xFF60A5FA),
    sensorOther = Color(0xFF6DD3E3)
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

@Composable
fun KillibreTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    androidx.compose.runtime.CompositionLocalProvider(
        LocalSemanticColors provides semanticColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
