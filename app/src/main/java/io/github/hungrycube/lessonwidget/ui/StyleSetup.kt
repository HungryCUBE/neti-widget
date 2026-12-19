package io.github.hungrycube.lessonwidget.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import io.github.hungrycube.lessonwidget.ui.design.easeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hungrycube.lessonwidget.core.display.WidgetDisplay
import io.github.hungrycube.lessonwidget.data.CrashLog
import io.github.hungrycube.lessonwidget.data.PhotoFrame
import io.github.hungrycube.lessonwidget.data.WidgetPhotos
import io.github.hungrycube.lessonwidget.render.PhotoInput
import io.github.hungrycube.lessonwidget.render.RenderMode
import io.github.hungrycube.lessonwidget.render.StyleCustom
import io.github.hungrycube.lessonwidget.render.WidgetRenderer
import io.github.hungrycube.lessonwidget.render.WidgetStyle
import io.github.hungrycube.lessonwidget.render.theme.OptionSpec
import io.github.hungrycube.lessonwidget.render.theme.ThemeLoader
import io.github.hungrycube.lessonwidget.ui.design.AppCard
import io.github.hungrycube.lessonwidget.ui.design.AppSwitch
import io.github.hungrycube.lessonwidget.ui.design.CircleButton
import io.github.hungrycube.lessonwidget.ui.design.Dims
import io.github.hungrycube.lessonwidget.ui.design.Hint
import io.github.hungrycube.lessonwidget.ui.design.LucideIcons
import io.github.hungrycube.lessonwidget.ui.design.PillButton
import io.github.hungrycube.lessonwidget.ui.design.PillKind
import io.github.hungrycube.lessonwidget.ui.design.ScreenHeader
import io.github.hungrycube.lessonwidget.ui.design.SectionLabel
import io.github.hungrycube.lessonwidget.ui.design.Segmented
import io.github.hungrycube.lessonwidget.ui.design.Type
import io.github.hungrycube.lessonwidget.ui.design.appColors
import io.github.hungrycube.lessonwidget.ui.design.bounceClick
import io.github.hungrycube.lessonwidget.ui.design.softShadow
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val draftSaver = listSaver<StyleDraft, Any>(
    save = { listOf(HashMap(it.options), it.frame.focusX, it.frame.focusY, it.frame.flip, it.newPhoto?.path.orEmpty()) },
    restore = {
        @Suppress("UNCHECKED_CAST")
        StyleDraft(it[0] as Map<String, String>, PhotoFrame(it[1] as Float, it[2] as Float, it[3] as Boolean),
            (it[4] as String).takeIf(String::isNotEmpty)?.let { path -> File(path).takeIf { file -> file.isFile } })
    },
)

/** Что выбрано на экране настройки стиля: значения настроек, кадр фото и, если выбрали новое фото, — его черновик. */
data class StyleDraft(val options: Map<String, String>, val frame: PhotoFrame, val newPhoto: File? = null)

/**
 * Настройка стиля для виджета: своё фото с кадром и настройки стиля из его файла.
 * Превью рисует тот же код, что и виджет, под пропорции виджета [widthDp]×[heightDp].
 * [currentPhoto] — фото, которое уже есть; новое из галереи кладётся в [draftFile].
 */
@Composable
fun StyleSetupScreen(
    style: WidgetStyle,
    initial: StyleDraft,
    currentPhoto: File?,
    draftFile: File,
    widthDp: Float,
    heightDp: Float,
    display: (Long) -> WidgetDisplay,
    onChange: (StyleDraft) -> Unit,
    onBack: () -> Unit,
    onDone: ((StyleDraft) -> Unit)? = null,
    shortTitles: Boolean = true,
    onShortTitles: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val c = appColors
    val scope = rememberCoroutineScope()
    val now = rememberNow()
    var local by rememberSaveable(style.id, stateSaver = draftSaver) {
        mutableStateOf(initial.copy(options = ThemeLoader.optionValues(style.options, initial.options)))
    }
    val options = local.options
    val frame = local.frame
    val newPhoto = local.newPhoto
    var version by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val aspect = widthDp / heightDp

    val photoFile = newPhoto ?: currentPhoto
    val bitmap by produceState<Bitmap?>(null, photoFile, version) {
        value = withContext(Dispatchers.IO) { WidgetPhotos.load(photoFile) }
    }
    var dragging by remember { mutableStateOf(false) }
    fun renderWith(photo: PhotoInput?): ImageBitmap? = runCatching {
        WidgetRenderer(context).render(
            style, display(now), widthDp, heightDp, RenderMode.WIDGET,
            nowMillis = now, density = 2f, dynamicColor = style.id != "wallpaper", custom = StyleCustom(options, photo),
        ).bitmap.asImageBitmap()
    }.getOrNull()
    // Полное превью и кадр, для которого оно нарисовано. Пока палец двигает фото, не перерисовывается:
    // целиком виджет рисуется сотни миллисекунд, и фото шло бы за пальцем рывками.
    val preview by produceState<Pair<PhotoFrame, ImageBitmap?>?>(null, bitmap, options, frame, now, dragging, shortTitles) {
        if (dragging) return@produceState
        val f = frame
        value = f to withContext(Dispatchers.Default) { renderWith(bitmap?.let { PhotoInput(it, f.focusX, f.focusY, f.flip) }) }
    }
    // Текст и подложка без самого фото — поверх фото, которое во время перетаскивания рисуется прямо на экране.
    val overlay by produceState<ImageBitmap?>(null, bitmap, options, now, shortTitles) {
        val f = frame
        value = withContext(Dispatchers.Default) { bitmap?.let { renderWith(PhotoInput(it, f.focusX, f.focusY, f.flip, visible = false)) } }
    }
    val photoImage = remember(bitmap) { bitmap?.asImageBitmap() }
    val cardRadius = remember(style) { style.spec(emptyList()).background.radius }
    // Пока палец двигает фото или новое превью ещё рисуется — фото на экране и готовые текст с подложкой поверх.
    val live = style.usesPhoto && photoImage != null && overlay != null && (dragging || preview?.first != frame)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        error = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { WidgetPhotos.import(context, uri, draftFile) }
                    .onFailure { CrashLog.record(context, "Своё фото: сохранение", it) }
                    .getOrDefault(false)
            }
            importing = false
            if (ok) {
                local = local.copy(newPhoto = draftFile, frame = PhotoFrame(flip = frame.flip))
                version++
            } else {
                error = "Не получилось открыть это фото. Попробуйте другое."
            }
        }
    }
    var closing by remember { mutableStateOf(false) }
    fun close() {
        if (closing) return
        closing = true
        onChange(local)
        onBack()
    }
    fun pickPhoto() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    val clear = options["nothingBg"] == "clear" || options["minimalBg"] == "clear"
    val backdrop by produceState<ImageBitmap?>(null, style, options.filterKeys { style.options[it]?.type == "choice" }) {
        value = withContext(Dispatchers.Default) { WidgetRenderer(context).previewBackdrop(style, options).asImageBitmap() }
    }
    // Пока фото нет, нажатие в любом месте превью открывает галерею.
    val tapToPick = style.usesPhoto && bitmap == null && !importing

    BackHandler(onBack = ::close)
    val scroll = rememberScrollState()
    val showDivider by remember { derivedStateOf { scroll.value > 0 } }
    Column(Modifier.fillMaxSize().background(c.bg)) {
        ScreenHeader(style.title, ::close, divider = showDivider) {
            if (onDone != null) CircleButton(LucideIcons.check, "Готово", enabled = !importing, onClick = {
                onDone(local)
            })
        }
        Column(
            Modifier
                .weight(1f)
                .navigationBarsPadding()
                .padding(start = Dims.side, end = Dims.side, top = 6.dp, bottom = 28.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 500) 116.dp else 210.dp)
                    .softShadow(c.segShadow, 26.dp, c.previewBackdrop, 8.dp, 4.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(c.previewBackdrop)
                    .then(if (tapToPick) Modifier.bounceClick(onClickLabel = "Выбрать фото", onClick = ::pickPhoto) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                backdrop?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                Box(
                    Modifier
                        .padding(horizontal = 12.dp, vertical = 22.dp)
                        .aspectRatio(aspect, matchHeightConstraintsFirst = true)
                        .pointerInput(bitmap) {
                            val bmp = bitmap ?: return@pointerInput
                            detectDragGestures(
                                onDragStart = { dragging = true },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                            ) { change, amount ->
                                change.consume()
                                // Палец тянет фото: кадр сдвигается в обратную сторону, в пикселях фото.
                                val frame = local.frame
                                val input = PhotoInput(bmp, frame.focusX, frame.focusY, frame.flip)
                                val crop = input.crop(aspect)
                                val kx = crop.width().toFloat() / size.width / bmp.width
                                val ky = crop.height().toFloat() / size.height / bmp.height
                                val (x, y) = input.clampFocus(aspect, frame.focusX - amount.x * kx, frame.focusY - amount.y * ky)
                                local = local.copy(frame = frame.copy(focusX = x, focusY = y))
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val full = preview?.second
                    if (live) {
                        val img = photoImage!!
                        val bmp = bitmap!!
                        Canvas(Modifier.fillMaxSize()) {
                            // Тот же кадр, что посчитает виджет, со скруглением карточки.
                            val crop = PhotoInput(bmp, frame.focusX, frame.focusY, frame.flip).crop(aspect)
                            val r = cardRadius * size.width / widthDp
                            clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r))) }) {
                                scale(if (frame.flip) -1f else 1f, 1f) {
                                    drawImage(
                                        img,
                                        srcOffset = IntOffset(crop.left, crop.top),
                                        srcSize = IntSize(crop.width(), crop.height()),
                                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                    )
                                }
                            }
                        }
                        overlay?.let { Image(it, contentDescription = "Превью виджета", modifier = Modifier.fillMaxSize()) }
                    } else if (full != null) {
                        if (style.usesPhoto) Image(full, "Превью виджета", Modifier.fillMaxSize())
                        else Crossfade(full, animationSpec = tween(220, easing = easeOut), label = "widgetStyle") {
                            Image(it, "Превью виджета", Modifier.fillMaxSize())
                        }
                    } else {
                        CircularProgressIndicator(color = Color.White)
                    }
                }
                if (style.usesPhoto && bitmap != null) {
                    Text(
                        "Двигайте фото пальцем, чтобы выбрать кадр",
                        style = Type.badge.copy(fontSize = 11.sp),
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                    )
                }
            }
            Column(Modifier.weight(1f).verticalScroll(scroll)) {
                if (style.usesPhoto) {
                    Row(
                        Modifier.padding(top = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PillButton(
                            "Выбрать из галереи",
                            onClick = ::pickPhoto,
                            kind = PillKind.Primary,
                            icon = LucideIcons.image,
                            height = Dims.pillTall,
                            loading = importing,
                            modifier = Modifier.weight(1f),
                        )
                        CircleButton(
                            LucideIcons.flip,
                            "Отразить фото",
                            onClick = { local = local.copy(frame = frame.copy(flip = !frame.flip, focusX = 1f - frame.focusX)) },
                            enabled = bitmap != null,
                            size = Dims.pillTall,
                            iconSize = 18.dp,
                        )
                    }
                    error?.let { Text(it, style = Type.caption, color = c.warn, modifier = Modifier.padding(top = 8.dp)) }
                    if (bitmap == null && !importing) {
                        Hint(
                            "Фото ещё не выбрано — нажмите на превью или «Выбрать из галереи». Фото хранится только на телефоне, в уменьшенной копии.",
                            Modifier.padding(top = 10.dp),
                        )
                    }
                }
                if (style.options.isNotEmpty()) {
                    Column(Modifier.padding(top = 20.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        for ((name, o) in style.options) {
                            if (name == style.id + "Hue" && options[style.id + "Accent"] != "custom") continue
                            if (name == "netiAccent" && options["netiTags"] == "mono") continue
                            val update = { v: String -> local = local.copy(options = local.options + (name to v)) }
                            if (o.type == "choice" && o.values.size <= 3) {
                                OptionRow(o, options[name].orEmpty(), update)
                            } else {
                                AppCard(padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                                    OptionRow(o, options[name].orEmpty(), update)
                                }
                            }
                        }
                    }
                }
                if (clear) Hint("На рабочем столе под текстом будут ваши обои. Подберите светлую или тёмную тему для читаемости.", Modifier.padding(top = 12.dp))
                if (!style.usesPhoto && style.options.isNotEmpty()) {
                    Text("Вернуть исходное оформление", style = Type.label, color = c.primary,
                        modifier = Modifier.padding(top = 12.dp).bounceClick {
                            local = local.copy(options = ThemeLoader.optionValues(style.options, emptyMap()))
                        }.padding(vertical = 14.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Короткие названия", style = Type.button, color = c.text, modifier = Modifier.weight(1f))
                    AppSwitch(shortTitles, onCheckedChange = onShortTitles, contentDescription = "Короткие названия предметов")
                }
            }
        }
    }
}

/** Одна настройка стиля: выбор из нескольких, число ползунком или переключатель. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionRow(o: OptionSpec, value: String, onChange: (String) -> Unit) {
    val c = appColors
    when (o.type) {
        "choice" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel(o.label)
            if (o.label == "Акцент" && o.values.containsAll(swatches.keys)) AccentGrid(o, value, onChange)
            else if (o.values.size > 3) ChoiceGrid(o, value, onChange)
            else Segmented(
                options = o.values,
                selected = value,
                label = { o.labels[it] ?: it },
                onSelect = onChange,
                height = 38.dp,
                textSize = 13.sp,
            )
        }
        "range" -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val v = value.toFloatOrNull() ?: o.min
            Row {
                Text(o.label, style = Type.label, color = c.sec, modifier = Modifier.weight(1f))
                Text("${v.roundToInt()}${o.unit}", style = Type.label, color = c.text)
            }
            Slider(
                value = v,
                onValueChange = { onChange(it.roundToInt().toString()) },
                valueRange = o.min..o.max,
                thumb = {
                    Box(Modifier.size(27.dp).softShadow(c.segShadow, 14.dp, Color.White, 5.dp, 2.dp))
                },
                track = { slider ->
                    val fraction = (slider.value - o.min) / (o.max - o.min).coerceAtLeast(1f)
                    val track = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                    if (o.unit == "°") {
                        val colors = remember { (0..360 step 30).map { Color.hsv(it.toFloat(), .68f, .98f) } }
                        Box(track.background(Brush.horizontalGradient(colors)))
                    } else Box(track.background(c.clearBg)) {
                        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).background(c.primary))
                    }
                },
            )
        }
        else -> Row(Modifier.heightIn(min = Dims.touch), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(o.label, style = Type.button, color = c.text)
                o.hint?.let { Text(it, style = Type.small, color = c.sec) }
            }
            AppSwitch(value == "on", onCheckedChange = { onChange(if (it) "on" else "off") }, contentDescription = o.label)
        }
    }
}


private val swatches = mapOf(
    "ice" to 0xFFA8C7FA, "mint" to 0xFF75EBC6, "lime" to 0xFFC2F970,
    "orange" to 0xFFFF9F43, "red" to 0xFFFF7373, "purple" to 0xFFC4ABFF,
)

@Composable
internal fun ChoiceGrid(o: OptionSpec, value: String, onChange: (String) -> Unit) {
    val c = appColors
    val columns = if (o.values.size == 4) 2 else 3
    val rows = o.values.chunked(columns)
    for (row in rows) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (key in row) {
                val active = key == value
                val bg by animateColorAsState(if (active) c.primary else c.soft, tween(190), label = "choice")
                val shape = RoundedCornerShape(14.dp)
                Row(Modifier.weight(1f).clip(shape).background(bg)
                    .semantics { selected = active }
                    .bounceClick(role = androidx.compose.ui.semantics.Role.RadioButton) { onChange(key) }
                    .heightIn(min = 44.dp).padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
                    Text(o.labels[key] ?: key, style = Type.label, fontSize = 13.sp,
                        color = if (active) c.onPrimary else c.text)
                }
            }
            repeat(columns - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}


@Composable
private fun AccentGrid(o: OptionSpec, value: String, onChange: (String) -> Unit) {
    val c = appColors
    Row(Modifier.fillMaxWidth()) {
        for ((key, rgb) in swatches) {
            val active = key == value
            val ring by animateColorAsState(if (active) c.primary else Color.Transparent, tween(170), label = "swatch")
            Box(Modifier.weight(1f).height(48.dp)
                .semantics { selected = active; contentDescription = o.labels[key] ?: key }
                .bounceClick(role = androidx.compose.ui.semantics.Role.RadioButton) { onChange(key) },
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(38.dp).border(2.dp, ring, CircleShape).padding(5.dp)
                    .background(Color(rgb), CircleShape).border(1.dp, c.text.copy(alpha = .15f), CircleShape))
            }
        }
    }
    ChoiceGrid(o.copy(values = o.values.filterNot { it in swatches }), value, onChange)
}
