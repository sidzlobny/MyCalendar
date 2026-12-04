package ru.mycalendar.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.mycalendar.app.ui.theme.Ui

@Composable
fun AppIcon(@DrawableRes res: Int, tint: Color = Ui.c.text, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Icon(painterResource(res), contentDescription = null, tint = tint, modifier = modifier.size(size))
}

/** Круглая кнопка: чёрная (как "+" в макете) или белая. */
@Composable
fun CircleIconButton(
    @DrawableRes res: Int,
    onClick: () -> Unit,
    dark: Boolean = true,
    size: Dp = 52.dp,
    contentDescription: String? = null,
) {
    val c = Ui.c
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (dark) c.ink else c.card)
            .clickable(onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AppIcon(res, tint = if (dark) c.onInk else c.text, size = size * 0.46f)
    }
}

/** Белая пилюля с иконкой и текстом (как "Sep 2026" в макете). */
@Composable
fun PillButton(text: String, onClick: () -> Unit, @DrawableRes icon: Int? = null, dark: Boolean = false) {
    val c = Ui.c
    Row(
        Modifier
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(if (dark) c.ink else c.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            AppIcon(icon, tint = if (dark) c.onInk else c.text, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = if (dark) c.onInk else c.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

enum class ChipStyle { DARK, SALMON, LIGHT }

/** Чип статуса: тёмный ("Завершено"), лососевый ("Отклонено") или светлый с точкой. */
@Composable
fun StatusChip(text: String, style: ChipStyle, dot: Color? = null) {
    val c = Ui.c
    val (bg, fg) = when (style) {
        ChipStyle.DARK -> c.ink to c.onInk
        ChipStyle.SALMON -> c.salmon to c.onSalmon
        ChipStyle.LIGHT -> c.chip to c.text
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            ColorDot(dot, 8.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Чип-слот для выбора значения (длительность, время напоминания). */
@Composable
fun SlotChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Ui.c
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) c.ink else c.chip)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (selected) c.onInk else c.text,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
fun ColorDot(color: Color, size: Dp = 10.dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(color)
    )
}

/** Кружок с инициалами (как "MB" у Maya в макете). */
@Composable
fun InitialsAvatar(name: String, size: Dp = 28.dp) {
    val c = Ui.c
    val initials = name.split(' ', '.', '_', '-').filter { it.isNotBlank() }.take(2)
        .joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(c.busy),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = c.text)
    }
}

/** Белая карточка-секция с крупным скруглением. */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Ui.c
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(c.card)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.text)
        }
        content()
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null) {
    val c = Ui.c
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = c.text, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = c.muted, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = c.ink,
                checkedThumbColor = c.onInk,
                uncheckedTrackColor = c.chip,
                uncheckedThumbColor = c.muted,
                uncheckedBorderColor = c.chip,
            ),
        )
    }
}

/** Пунктирная рамка (свободное окно в расписании). */
fun Modifier.dashedBorder(color: Color, radius: Dp = 22.dp): Modifier = drawBehind {
    val stroke = 1.3.dp.toPx()
    drawRoundRect(
        color = color,
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
    )
}

@Composable
fun ScreenTitle(text: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    val c = Ui.c
    Column(modifier) {
        Text(text, fontSize = 32.sp, fontWeight = FontWeight.Medium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) Text(subtitle, fontSize = 14.sp, color = c.muted, maxLines = 1)
    }
}
