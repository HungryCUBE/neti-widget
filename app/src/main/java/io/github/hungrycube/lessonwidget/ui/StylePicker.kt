package io.github.hungrycube.lessonwidget.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.hungrycube.lessonwidget.core.display.WidgetDisplay
import io.github.hungrycube.lessonwidget.render.RenderMode
import io.github.hungrycube.lessonwidget.render.StyleCustom
import io.github.hungrycube.lessonwidget.render.Styles
import io.github.hungrycube.lessonwidget.render.WidgetRenderer
import io.github.hungrycube.lessonwidget.render.WidgetStyle
import io.github.hungrycube.lessonwidget.ui.design.Dims
import io.github.hungrycube.lessonwidget.ui.design.Segmented
import io.github.hungrycube.lessonwidget.ui.design.SelectMark
import io.github.hungrycube.lessonwidget.ui.design.Type
import io.github.hungrycube.lessonwidget.ui.design.appColors
import io.github.hungrycube.lessonwidget.ui.design.bounceClick
import io.github.hungrycube.lessonwidget.ui.design.cardSurface
import io.github.hungrycube.lessonwidget.ui.design.easeOut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Текущее время для экранов. В тестах подменяется, чтобы картинки не зависели от дня запуска. */
object AppClock {
    @Volatile
    var now: () -> Long = System::currentTimeMillis
}

/** Часы для живого превью и отсчётов: обновляются раз в 30 секунд. */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(AppClock.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = AppClock.now()
        }
    }
    return now
}

private val WidgetStyle.themeKey: String?
    get() = options.keys.firstOrNull { key ->
        key in setOf("netiTheme", "nothingTheme") && !usesPhoto && options.getValue(key).values == listOf("light", "dark", "auto")
    }

val WidgetStyle.needsSetup: Boolean
    get() = usesPhoto || options.isNotEmpty()

/**
 * Карточки стилей с живым превью — картинки рисует тот же код, что и виджет, на фоне-примере стиля.
 * Список строится из каталога стилей, новые появляются сами.
 * [customFor] — настройки и фото виджета для превью стилей, где они есть; [refresh] — перерисовать превью, когда они изменились.
 */
@Composable
fun StylePicker(
    selected: String,
    display: (Long) -> WidgetDisplay,
    onSelect: (String) -> Unit,
    onTheme: (String, String) -> Unit,
    options: Map<String, String>,
    modifier: Modifier = Modifier,
    customFor: (WidgetStyle) -> StyleCustom? = { null },
    refresh: Any? = null,
) {
    val context = LocalContext.current
    val c = appColors
    val now = rememberNow()
    val renderer = remember(context) { WidgetRenderer(context) }
    val styles by produceState<List<WidgetStyle>>(emptyList(), context) {
        value = withContext(Dispatchers.Default) { Styles.all(context) }
    }
    val previews by produceState<Map<String, ImageBitmap>>(emptyMap(), now, refresh, styles) {
        value = withContext(Dispatchers.Default) {
            val d = display(now)
            buildMap {
                for (st in styles) {
                    val key = st.themeKey
                    if (key == null) {
                        put(st.id, renderer.render(st, d, 316f, 168f, RenderMode.PREVIEW, nowMillis = now,
                            density = 2f, custom = customFor(st)).bitmap.asImageBitmap())
                    } else {
                        for (tone in st.options.getValue(key).values) {
                            val custom = StyleCustom(customFor(st)?.options.orEmpty() + (key to tone))
                            put("${st.id}:$tone", renderer.render(st, d, 316f, 168f, RenderMode.PREVIEW,
                                nowMillis = now, density = 2f, custom = custom).bitmap.asImageBitmap())
                        }
                    }
                }
            }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (st in styles) {
            val key = st.themeKey
            val tone = key?.let { options[it] } ?: "light"
            val previewId = if (key == null) st.id else "${st.id}:$tone"
            val isSelected = st.id == selected
            val shape = RoundedCornerShape(Dims.styleCardRadius)
            Column(
                Modifier
                    .fillMaxWidth()
                    .bounceClick(role = Role.RadioButton, onClickLabel = "Выбрать стиль ${st.title}") { onSelect(st.id) }
                    .then(if (isSelected) Modifier.border(2.dp, c.primary, shape) else Modifier)
                    .cardSurface(Dims.styleCardRadius)
                    .padding(8.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(Dims.previewHeight)
                        .clip(RoundedCornerShape(Dims.previewRadius))
                        .background(c.soft),
                ) {
                    Crossfade(previewId, animationSpec = tween(230, easing = easeOut), label = "preview") { id ->
                        previews[id]?.let {
                            Image(it, contentDescription = "Стиль ${st.title}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(st.title, style = Type.itemTitle, color = c.text, modifier = Modifier.weight(1f))
                    SelectMark(isSelected)
                }
                if (key != null) AnimatedVisibility(
                    visible = isSelected,
                    enter = expandVertically(tween(285, easing = easeOut), expandFrom = Alignment.Top) + fadeIn(tween(190)),
                    exit = shrinkVertically(tween(230, easing = easeOut), shrinkTowards = Alignment.Top) + fadeOut(tween(140)),
                ) {
                    Segmented(
                        options = st.options.getValue(key).values,
                        selected = tone,
                        label = { st.options.getValue(key).labels[it] ?: it },
                        onSelect = { if (it != tone) onTheme(key, it) },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        height = 36.dp,
                        themePicker = false,
                    )
                }
            }
        }
    }
}
