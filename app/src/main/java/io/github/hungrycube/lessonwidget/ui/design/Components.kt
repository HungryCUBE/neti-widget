package io.github.hungrycube.lessonwidget.ui.design

import android.graphics.Paint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Цвета текущей темы (светлая или тёмная, как в системе). */
val appColors: AppColors
    @Composable @ReadOnlyComposable get() = LocalAppColors.current

/** Тень как у CSS box-shadow: смещение [dy] и размытие [blur] под скруглённым прямоугольником. */
fun Modifier.softShadow(color: Color, radius: Dp, fill: Color, blur: Dp = 3.dp, dy: Dp = 1.dp): Modifier =
    if (color.alpha == 0f) this else drawWithCache {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = fill.toArgb()
            setShadowLayer(blur.toPx(), 0f, dy.toPx(), color.toArgb())
        }
        val r = radius.toPx()
        onDrawBehind {
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
            }
        }
    }

internal val easeOut = CubicBezierEasing(0.22f, 0.72f, 0.24f, 1f)
internal val slideSpring = spring<Float>(dampingRatio = 0.93f, stiffness = 390f, visibilityThreshold = 0.001f)

/** Вложенный экран движется поверх предыдущего, который чуть отступает в сторону. */
@Composable
fun <T> ScreenTransition(target: T, depth: (T) -> Int, content: @Composable (T) -> Unit) {
    AnimatedContent(
        targetState = target,
        modifier = Modifier.fillMaxSize().background(appColors.bg),
        transitionSpec = {
            val forward = depth(targetState) > depth(initialState)
            val duration = if (forward) 340 else 295
            val enter = slideInHorizontally(tween(duration, easing = easeOut)) { if (forward) it else -it / 4 }
            val exit = slideOutHorizontally(tween(duration, easing = easeOut)) { if (forward) -it / 4 else it }
            (enter togetherWith exit).apply { targetContentZIndex = if (forward) 1f else -1f }
        },
        label = "navigation",
    ) { page -> content(page) }
}

// Анимируем только слой. Даже короткий тап в прокручиваемом списке успевает показать нажатие.
@Composable
private fun Modifier.bounce(source: MutableInteractionSource): Modifier {
    val pressure = remember { Animatable(0f) }
    LaunchedEffect(source) {
        var animation: Job? = null
        source.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> {
                    animation?.cancel()
                    animation = launch { pressure.animateTo(1f, tween(85, easing = easeOut)) }
                }
                is PressInteraction.Release -> {
                    val press = animation
                    animation = launch {
                        press?.join()
                        pressure.animateTo(0f, spring(dampingRatio = 0.76f, stiffness = 455f))
                    }
                }
                is PressInteraction.Cancel -> {
                    animation?.cancel()
                    animation = launch { pressure.animateTo(0f, tween(145, easing = easeOut)) }
                }
            }
        }
    }
    return graphicsLayer {
        // Ограничиваем ход краёв длинных кнопок и карточек.
        val compression = (5.dp.toPx() / size.width.coerceAtLeast(1f)).coerceAtMost(0.065f)
        scaleX = 1f - compression * pressure.value
        scaleY = scaleX
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = 1f - 0.055f * pressure.value
    }
}

fun Modifier.bounceClick(
    enabled: Boolean = true,
    role: Role? = null,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    bounce(source).clickable(
        interactionSource = source, indication = null, enabled = enabled,
        role = role, onClickLabel = onClickLabel, onClick = onClick,
    )
}

@Composable
fun Modifier.cardSurface(radius: Dp): Modifier {
    val c = appColors
    val shape = RoundedCornerShape(radius)
    val shade = Color.Black.copy(alpha = if (c.dark) 0.42f else 0.115f)
    val edge = Color.White.copy(alpha = if (c.dark) 0.18f else 0.85f)
    return softShadow(shade, radius, c.card, blur = 8.dp, dy = 4.dp)
        .softShadow(shade.copy(alpha = shade.alpha * 0.56f), radius, c.card, blur = 2.dp)
        .clip(shape)
        .background(Brush.verticalGradient(listOf(c.card, c.cardBottom)))
        .border(1.dp, Brush.verticalGradient(listOf(edge, c.cardBorder, c.cardBorder)), shape)
}

@Composable
fun Modifier.buttonSurface(radius: Dp, fill: Color = appColors.soft): Modifier {
    val c = appColors
    val shape = RoundedCornerShape(radius)
    val edge = Color.White.copy(alpha = if (c.dark) 0.16f else 0.6f)
    val sheen = Color.White.copy(alpha = if (fill == c.soft && !c.dark) 0.24f else 0.055f)
    return softShadow(c.segShadow, radius, fill, blur = 5.dp, dy = 2.dp)
        .clip(shape)
        .background(Brush.verticalGradient(listOf(sheen, Color.Transparent)))
        .border(0.75.dp, Brush.verticalGradient(listOf(edge, Color.Transparent)), shape)
}

/** Карточка с мягкой тенью и подсвеченным краем. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(start = 18.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
    radius: Dp = Dims.cardRadius,
    spacing: Dp = 0.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.bounceClick(onClick = onClick) else Modifier)
            .cardSurface(radius)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** Круглая кнопка 44 dp с иконкой на фоне soft. */
@Composable
fun CircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = Dims.touch,
    iconSize: Dp = 19.dp,
    iconModifier: Modifier = Modifier,
) {
    val c = appColors
    Box(
        modifier
            .size(size)
            .bounceClick(enabled = enabled, role = Role.Button, onClick = onClick)
            .buttonSurface(size / 2)
            .semantics { this.contentDescription = contentDescription }
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = c.text, modifier = iconModifier.size(iconSize))
    }
}

enum class PillKind { Primary, Soft, Outline }

/** Кнопка-пилюля высотой 44–46 dp. */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: PillKind = PillKind.Soft,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    height: Dp = Dims.pill,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val c = appColors
    val shape = RoundedCornerShape(height / 2)
    val (bg, fg) = when (kind) {
        PillKind.Primary -> c.primary to c.onPrimary
        PillKind.Soft -> c.soft to c.text
        PillKind.Outline -> c.card to c.text
    }
    Row(
        modifier
            .height(height)
            .bounceClick(enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .buttonSurface(height / 2, bg)
            .then(if (kind == PillKind.Outline) Modifier.border(1.5.dp, c.cardBorderStrong, shape) else Modifier)
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(color = fg, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        }
        Text(text, style = Type.button, color = fg, maxLines = 1)
        if (trailingIcon != null) Icon(trailingIcon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
    }
}

/** Сегменты «Сегодня / Неделя», «Все / 1 / 2». */
@Composable
fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    textSize: TextUnit = 14.sp,
    themePicker: Boolean = false,
    position: (() -> Float)? = null,
) {
    if (options.isEmpty()) return
    val c = appColors
    val inner = if (themePicker) height / 2 else Dims.segInner
    val outer = RoundedCornerShape(if (themePicker) height else Dims.segOuter)
    val active = if (themePicker) c.primary else c.seg
    val activeText = if (themePicker) c.onPrimary else c.text
    val progress = position ?: run {
        val index = options.indexOf(selected).coerceAtLeast(0)
        val animated = animateFloatAsState(index.toFloat(), slideSpring, label = "segment")
        animated::value
    }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    Box(
        modifier.fillMaxWidth()
            .clip(outer)
            .background(if (themePicker) c.clearBg else c.soft)
            .border(0.75.dp, c.cardBorder, outer)
            .padding(if (themePicker) 2.dp else 4.dp),
    ) {
        // Один индикатор. При свайпе берём координату пейджера напрямую без второй анимации.
        Box(
            Modifier.fillMaxWidth(1f / options.size).height(height)
                .graphicsLayer { translationX = direction * size.width * progress() }
                .buttonSurface(inner, active),
        )
        // Меняем цвет глифов ровно под индикатором, в том числе между двумя позициями.
        Row(
            Modifier.fillMaxWidth().selectableGroup()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val width = size.width / options.size
                    val x = if (direction == 1) progress() else options.lastIndex - progress()
                    drawRect(activeText, Offset(x * width, 0f), Size(width, size.height), blendMode = BlendMode.SrcAtop)
                },
        ) {
            for (option in options) {
                val source = remember { MutableInteractionSource() }
                Row(
                    Modifier.weight(1f).height(height).bounce(source)
                        .selectable(
                            selected = option == selected, interactionSource = source, indication = null,
                            role = Role.Tab, onClick = { onSelect(option) },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    if (themePicker) {
                        Icon(if (option == "light") LucideIcons.sun else LucideIcons.moon, null, Modifier.size(21.dp), tint = c.text)
                    }
                    Text(
                        label(option), style = Type.segmentSelected.copy(fontSize = textSize),
                        color = if (themePicker) c.text else c.sec, maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun AppSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, contentDescription: String, modifier: Modifier = Modifier) {
    val c = appColors
    val source = remember { MutableInteractionSource() }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val position = animateFloatAsState(if (checked) 1f else 0f, slideSpring, label = "switch")
    Box(
        modifier.bounce(source)
            .size(width = 52.dp, height = 32.dp)
            .clip(CircleShape)
            .drawBehind { drawRect(lerp(c.clearBg, c.primary, position.value)) }
            .toggleable(interactionSource = source, indication = null, value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .semantics { this.contentDescription = contentDescription }
            .padding(3.dp),
    ) {
        Box(
            Modifier.size(26.dp)
                .graphicsLayer {
                    translationX = direction * 20.dp.toPx() * position.value
                }
                .softShadow(c.segShadow, 13.dp, c.switchOff)
                .clip(CircleShape)
                .drawBehind { drawRect(lerp(c.switchOff, c.onPrimary, position.value)) },
        )
    }
}

/** Отметка выбора: круг 24 primary с галочкой или пустое кольцо 22. */
@Composable
fun SelectMark(selected: Boolean, modifier: Modifier = Modifier) {
    val c = appColors
    val fill = animateFloatAsState(if (selected) 1f else 0f, slideSpring, label = "selection")
    Box(Modifier.size(24.dp).then(modifier), contentAlignment = Alignment.Center) {
        Box(Modifier.size(22.dp).border(2.dp, c.ter, CircleShape))
        Box(
            Modifier.size(24.dp).graphicsLayer {
                alpha = fill.value
                scaleX = 0.72f + 0.28f * fill.value
                scaleY = scaleX
            }.clip(CircleShape).background(c.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(LucideIcons.check, contentDescription = null, tint = c.onPrimary, modifier = Modifier.size(15.dp))
        }
    }
}

/** Подпись секции «Группа», «Подгруппа»: 13/600 sec. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = Type.label, color = appColors.sec, modifier = modifier)
}

/** Подсказка под настройкой: 12.5 ter. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier, textAlign: TextAlign? = null) {
    Text(text, style = Type.hint, color = appColors.ter, modifier = modifier, textAlign = textAlign)
}

/** Секция настроек: подпись и содержимое с промежутком 8. */
@Composable
fun SettingsSection(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title)
        content()
    }
}

/** Бейдж-пилюля: «через 8 ч 26 мин», «прошла». */
@Composable
fun Badge(text: String, primary: Boolean) {
    val c = appColors
    Text(
        text,
        style = Type.badge,
        color = if (primary) c.onPrimary else c.sec,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (primary) c.primary else c.soft)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** При прокрутке под шапкой появляется разделитель. */
@Composable
fun ScreenHeader(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    divider: Boolean = false,
    backIcon: ImageVector = LucideIcons.back,
    backDescription: String = "Назад",
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = appColors
    Row(
        modifier
            .fillMaxWidth()
            .background(c.bg)
            .drawBehind {
                if (divider) {
                    val y = size.height - 0.5.dp.toPx()
                    drawLine(c.cardBorder, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
            }
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            CircleButton(backIcon, backDescription, onBack, iconSize = 20.dp)
        } else {
            Box(Modifier.width(6.dp))
        }
        Text(title, style = Type.screenTitle, color = c.text, modifier = Modifier.weight(1f), maxLines = 1)
        actions()
    }
}

/** Точка статуса 6 dp. */
@Composable
fun StatusDot(color: Color) {
    Box(Modifier.size(6.dp).clip(CircleShape).background(color))
}

/**
 * Текст, который сначала переносится на вторую строку, а если и так не влезает — уменьшается.
 * Для заголовка группы: длинные коды не обрезаются до нечитаемости.
 */
@Composable
fun AutoShrinkText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, minScale: Float = 0.7f, maxLines: Int = 2) {
    var scale by remember(text) { mutableFloatStateOf(1f) }
    Text(
        text,
        style = style.copy(
            fontSize = style.fontSize * scale,
            lineHeight = if (style.lineHeight.isSpecified) style.lineHeight * scale else style.lineHeight,
        ),
        color = color,
        maxLines = maxLines,
        modifier = modifier,
        onTextLayout = { r ->
            if ((r.hasVisualOverflow || r.didOverflowWidth) && scale > minScale) scale = (scale - 0.06f).coerceAtLeast(minScale)
        },
    )
}

/** Пустое состояние: иконка в круге, заголовок, пояснение и, если нужно, кнопка. */
@Composable
fun EmptyState(
    icon: ImageVector?,
    title: String,
    text: String?,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    loading: Boolean = false,
) {
    val c = appColors
    AppCard(modifier, padding = PaddingValues(20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(c.soft), contentAlignment = Alignment.Center) {
                if (loading) {
                    CircularProgressIndicator(color = c.text, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else if (icon != null) {
                    Icon(icon, contentDescription = null, tint = c.text, modifier = Modifier.size(20.dp))
                }
            }
            Column(Modifier.weight(1f).heightIn(min = 44.dp), verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
                Text(title, style = Type.rowTitle, color = c.text)
                if (text != null) Text(text, style = Type.detail, color = c.sec)
            }
        }
        if (action != null && onAction != null) {
            PillButton(action, onAction, kind = PillKind.Primary, height = Dims.pillTall, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
        }
    }
}
