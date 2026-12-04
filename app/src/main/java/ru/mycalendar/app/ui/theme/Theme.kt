package ru.mycalendar.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * ВЕСЬ ВИЗУАЛЬНЫЙ СТИЛЬ ЗДЕСЬ.
 * Палитра повторяет макет: песочный фон, белые карточки, чёрные акценты.
 */
@Immutable
data class AppColors(
    val bg: Color,          // фон экрана
    val card: Color,        // карточки, пилюли дней
    val ink: Color,         // главный акцент: выбранный день, кнопки, навигация
    val onInk: Color,       // текст на акценте
    val inkSoft: Color,     // второстепенный текст на акценте
    val accentText: Color,  // "4 события" в выбранной пилюле
    val text: Color,
    val muted: Color,       // второстепенный текст
    val iconBg: Color,      // кружок под иконкой события
    val chip: Color,        // светлый чип статуса
    val salmon: Color,      // отклонено / день рождения
    val onSalmon: Color,
    val green: Color,       // точка "подтверждено"
    val grayDot: Color,
    val busy: Color,        // занятые блоки в слот-пикере
    val dashed: Color,      // пунктир свободного окна
)

val LightAppColors = AppColors(
    bg = Color(0xFFE9E6E0),
    card = Color(0xFFFFFFFF),
    ink = Color(0xFF141414),
    onInk = Color(0xFFFFFFFF),
    inkSoft = Color(0xFF9C9A95),
    accentText = Color(0xFFF2E38A),
    text = Color(0xFF141414),
    muted = Color(0xFF8F8B84),
    iconBg = Color(0xFFF3F1ED),
    chip = Color(0xFFEFEDE8),
    salmon = Color(0xFFE38B6F),
    onSalmon = Color(0xFF2A140C),
    green = Color(0xFF9CC47E),
    grayDot = Color(0xFF8F8B84),
    busy = Color(0xFFE4E1DB),
    dashed = Color(0xFFC9C5BD),
)

val DarkAppColors = AppColors(
    bg = Color(0xFF151413),
    card = Color(0xFF221F1D),
    ink = Color(0xFFF2EFE9),
    onInk = Color(0xFF141414),
    inkSoft = Color(0xFF6E6B66),
    accentText = Color(0xFF8A6D00),
    text = Color(0xFFF2EFE9),
    muted = Color(0xFF9A968F),
    iconBg = Color(0xFF2D2A27),
    chip = Color(0xFF2D2A27),
    salmon = Color(0xFFE38B6F),
    onSalmon = Color(0xFF2A140C),
    green = Color(0xFF9CC47E),
    grayDot = Color(0xFF9A968F),
    busy = Color(0xFF34312E),
    dashed = Color(0xFF4A4642),
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

/** Короткий доступ к палитре: Ui.c.ink */
object Ui {
    val c: AppColors
        @Composable get() = LocalAppColors.current
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val c = if (dark) DarkAppColors else LightAppColors
    // схема Material нужна для стандартных диалогов (выбор даты и времени)
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.ink, onPrimary = c.onInk, background = c.bg, onBackground = c.text,
            surface = c.card, onSurface = c.text, surfaceVariant = c.chip, onSurfaceVariant = c.muted,
            primaryContainer = c.chip, onPrimaryContainer = c.text, secondaryContainer = c.chip,
            onSecondaryContainer = c.text, surfaceContainerHigh = c.card, error = c.salmon,
        )
    } else {
        lightColorScheme(
            primary = c.ink, onPrimary = c.onInk, background = c.bg, onBackground = c.text,
            surface = c.card, onSurface = c.text, surfaceVariant = c.chip, onSurfaceVariant = c.muted,
            primaryContainer = c.chip, onPrimaryContainer = c.text, secondaryContainer = c.chip,
            onSecondaryContainer = c.text, surfaceContainerHigh = c.card, error = c.salmon,
        )
    }
    CompositionLocalProvider(LocalAppColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
    }
}
