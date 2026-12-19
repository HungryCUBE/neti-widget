package io.github.hungrycube.lessonwidget.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.hungrycube.lessonwidget.ui.design.CircleButton
import io.github.hungrycube.lessonwidget.data.PhotoFrame
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.hungrycube.lessonwidget.data.CrashLog
import io.github.hungrycube.lessonwidget.data.Settings
import io.github.hungrycube.lessonwidget.data.WidgetConfig
import io.github.hungrycube.lessonwidget.data.WidgetConfigs
import io.github.hungrycube.lessonwidget.data.WidgetPhotos
import io.github.hungrycube.lessonwidget.render.StyleCustom
import io.github.hungrycube.lessonwidget.render.Styles
import io.github.hungrycube.lessonwidget.ui.AppTheme
import io.github.hungrycube.lessonwidget.ui.StyleDraft
import io.github.hungrycube.lessonwidget.ui.StylePicker
import io.github.hungrycube.lessonwidget.ui.StyleSetupScreen
import io.github.hungrycube.lessonwidget.ui.design.Dims
import io.github.hungrycube.lessonwidget.ui.design.LucideIcons
import io.github.hungrycube.lessonwidget.ui.design.PillButton
import io.github.hungrycube.lessonwidget.ui.design.ScreenHeader
import io.github.hungrycube.lessonwidget.ui.design.ScreenTransition
import io.github.hungrycube.lessonwidget.ui.design.SectionLabel
import io.github.hungrycube.lessonwidget.ui.design.appColors
import io.github.hungrycube.lessonwidget.ui.draftSaver
import io.github.hungrycube.lessonwidget.ui.previewDisplay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/* Единая галерея приложения и рабочего стола. */
class ConfigureActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    private lateinit var draftKey: String

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("draftKey", draftKey)
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        appWidgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        draftKey = savedInstanceState?.getString("draftKey") ?: "$appWidgetId-" + java.util.UUID.randomUUID()
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        if (Settings(this).defaultGroup == null) {
            startActivity(Intent(this, io.github.hungrycube.lessonwidget.ui.MainActivity::class.java))
            finish()
            return
        }
        setContent { AppTheme { ConfigureScreen(appWidgetId, draftKey = draftKey, onApply = ::apply, onClose = ::close) } }
    }

    private fun close() {
        WidgetPhotos.draft(applicationContext, draftKey).delete()
        finish()
    }

    private fun apply(config: WidgetConfig, draft: StyleDraft) {
        val app = applicationContext
        if (isFinishing) return
        try {
            if (draft.newPhoto?.isFile == true) WidgetPhotos.commitDraft(app, draftKey, WidgetPhotos.DEFAULT)
        } catch (e: Exception) {
            CrashLog.record(app, "Своё фото виджета $appWidgetId", e)
            android.widget.Toast.makeText(this, "Не удалось сохранить фото", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        WidgetConfigs(app).save(config.copy(options = draft.options, photo = draft.frame))
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                WidgetUpdater.updateAll(app)
            } catch (e: Exception) {
                CrashLog.record(app, "Применение оформления", e)
            }
        }
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) close()
    }
}

@Composable
internal fun ConfigureScreen(
    appWidgetId: Int,
    onApply: (WidgetConfig, StyleDraft) -> Unit,
    onClose: () -> Unit,
    draftKey: String = "$appWidgetId",
) {
    val context = LocalContext.current
    val c = appColors
    val settings = remember { Settings(context) }
    val existing = remember { WidgetConfigs(context).shared() }
    val fromHome = appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID
    var installed by remember { mutableStateOf(Widgets.ids(context).firstOrNull()) }
    androidx.compose.runtime.DisposableEffect(context) {
        val lifecycle = (context as? ComponentActivity)?.lifecycle
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) installed = Widgets.ids(context).firstOrNull()
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    val group = settings.defaultGroup
    val effectiveSubgroup = settings.subgroup.takeIf { it > 0 }
    var style by rememberSaveable { mutableStateOf(existing.style ?: Styles.DEFAULT_ID) }
    var short by rememberSaveable { mutableStateOf(existing.shortTitles ?: true) }
    var setup by rememberSaveable { mutableStateOf(false) }
    val draftFile = remember { WidgetPhotos.draft(context, draftKey) }
    var draft by rememberSaveable(stateSaver = draftSaver) {
        mutableStateOf(StyleDraft(existing.options.orEmpty(), existing.photo ?: PhotoFrame()))
    }
    val currentPhoto = WidgetPhotos.shared(context)
    val widgetSize = remember(installed) { installed?.let { widgetSizeDp(context, it) } ?: (316f to 168f) }
    fun config() = WidgetConfig(style = style, shortTitles = short)
    fun merged(next: StyleDraft) = next.copy(options = draft.options + next.options)
    fun change(next: StyleDraft) {
        draft = next
        if (!fromHome) {
            onApply(config(), next)
            if (next.newPhoto?.isFile == false) draft = next.copy(newPhoto = null)
        }
    }
    fun add() {
        val manager = AppWidgetManager.getInstance(context)
        val provider = android.content.ComponentName(context, ScheduleWidgetReceiver::class.java)
        val sent = runCatching {
            manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(provider, null, null)
        }.getOrDefault(false)
        if (!sent) android.widget.Toast.makeText(context,
            "Удерживайте пустое место на рабочем столе → Виджеты → Расписание НЭТИ", android.widget.Toast.LENGTH_LONG).show()
    }
    val scroll = rememberScrollState()
    val showDivider by remember { derivedStateOf { scroll.value > 0 } }
    ScreenTransition(setup, depth = { if (it) 1 else 0 }) { editing ->
        if (editing) {
            val st = Styles.byId(context, style)
            StyleSetupScreen(
                style = st,
                initial = draft,
                currentPhoto = currentPhoto,
                draftFile = draftFile,
                widthDp = widgetSize.first,
                heightDp = widgetSize.second,
                display = { now -> previewDisplay(context, group, effectiveSubgroup, now, short) },
                onChange = { change(merged(it)) },
                onBack = { setup = false },
                onDone = {
                    if (fromHome) onApply(config(), merged(it))
                    else {
                        change(merged(it))
                        setup = false
                    }
                },
                shortTitles = short,
                onShortTitles = { short = it },
            )
            return@ScreenTransition
        }

        BackHandler(onBack = onClose)
        Column(Modifier.fillMaxSize().background(c.bg)) {
            ScreenHeader(
                "Виджет расписания",
                onBack = onClose,
                divider = showDivider,
                backIcon = if (fromHome) LucideIcons.close else LucideIcons.back,
                backDescription = if (fromHome) "Отменить" else "Назад",
                actions = {
                    if (fromHome) CircleButton(LucideIcons.check, "Готово", onClick = { onApply(config(), draft) })
                },
            )
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(scroll)
                    .navigationBarsPadding()
                    .padding(start = Dims.side, end = Dims.side, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                if (fromHome) {
                    PillButton("Открыть расписание", onClick = {
                        context.startActivity(openAppIntent(context, appWidgetId, group))
                    }, modifier = Modifier.fillMaxWidth())
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabel("Стиль")
                    val photoFile = draft.newPhoto?.takeIf { it.isFile } ?: currentPhoto
                    StylePicker(
                        selected = style,
                        display = { now -> previewDisplay(context, group, effectiveSubgroup, now, short) },
                        onSelect = { if (style != it) { style = it; change(draft) } },
                        onAdd = if (!fromHome && installed == null) ::add else null,
                        onSetup = { style = it; setup = true },
                        options = draft.options,
                        onTheme = { key, tone ->
                            change(draft.copy(options = draft.options + (key to tone)))
                        },
                        customFor = { st ->
                            if (!st.usesPhoto && st.options.isEmpty()) {
                                null
                            } else {
                                StyleCustom(draft.options, if (st.usesPhoto) WidgetPhotos.input(photoFile, draft.frame) else null)
                            }
                        },
                        refresh = listOf(group, effectiveSubgroup, short, draft.frame, photoFile?.lastModified()),
                    )
                }
            }
        }
    }
}

/** Размер виджета в dp, как его видит лаунчер в портрете; если ещё неизвестен — стандартный 4×2. */
private fun widgetSizeDp(context: android.content.Context, appWidgetId: Int): Pair<Float, Float> {
    val size = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)?.let(WidgetSizes::from)?.portrait
    return if (size != null) size.width.value to size.height.value else 316f to 168f
}
