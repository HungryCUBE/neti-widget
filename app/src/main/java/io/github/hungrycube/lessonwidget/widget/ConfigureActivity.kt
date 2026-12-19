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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.hungrycube.lessonwidget.ui.design.CircleButton
import io.github.hungrycube.lessonwidget.data.PhotoFrame
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.hungrycube.lessonwidget.core.groups.subgroupCount
import io.github.hungrycube.lessonwidget.data.CrashLog
import io.github.hungrycube.lessonwidget.data.ScheduleRepository
import io.github.hungrycube.lessonwidget.data.Settings
import io.github.hungrycube.lessonwidget.data.WidgetConfig
import io.github.hungrycube.lessonwidget.data.WidgetConfigs
import io.github.hungrycube.lessonwidget.data.WidgetPhotos
import io.github.hungrycube.lessonwidget.render.StyleCustom
import io.github.hungrycube.lessonwidget.render.Styles
import io.github.hungrycube.lessonwidget.ui.AppTheme
import io.github.hungrycube.lessonwidget.ui.GroupPickerScreen
import io.github.hungrycube.lessonwidget.ui.StyleDraft
import io.github.hungrycube.lessonwidget.ui.StylePicker
import io.github.hungrycube.lessonwidget.ui.StyleSetupScreen
import io.github.hungrycube.lessonwidget.ui.design.AppCard
import io.github.hungrycube.lessonwidget.ui.design.Dims
import io.github.hungrycube.lessonwidget.ui.design.Hint
import io.github.hungrycube.lessonwidget.ui.design.LucideIcons
import io.github.hungrycube.lessonwidget.ui.design.PillButton
import io.github.hungrycube.lessonwidget.ui.design.PillKind
import io.github.hungrycube.lessonwidget.ui.design.ScreenHeader
import io.github.hungrycube.lessonwidget.ui.design.ScreenTransition
import io.github.hungrycube.lessonwidget.ui.design.SectionLabel
import io.github.hungrycube.lessonwidget.ui.design.Segmented
import io.github.hungrycube.lessonwidget.ui.design.SelectMark
import io.github.hungrycube.lessonwidget.ui.design.SettingsSection
import io.github.hungrycube.lessonwidget.ui.design.Type
import io.github.hungrycube.lessonwidget.ui.design.appColors
import io.github.hungrycube.lessonwidget.ui.design.bounceClick
import io.github.hungrycube.lessonwidget.ui.groupSubtitle
import io.github.hungrycube.lessonwidget.ui.draftSaver
import io.github.hungrycube.lessonwidget.ui.previewDisplay
import io.github.hungrycube.lessonwidget.work.RefreshScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Настройка виджета: при добавлении на рабочий стол и по карандашу в приложении. */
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
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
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
        val settings = Settings(app)
        val key = "$appWidgetId"
        if (isFinishing) return
        try {
            if (draft.newPhoto?.isFile == true) WidgetPhotos.commitDraft(app, draftKey, key)
        } catch (e: Exception) {
            CrashLog.record(app, "Своё фото виджета $appWidgetId", e)
            android.widget.Toast.makeText(this, "Не удалось сохранить фото", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        WidgetConfigs(app).set(
            appWidgetId,
            config.copy(
                options = draft.options.takeIf { it.isNotEmpty() },
                photo = draft.frame,
            ),
        )
        if (settings.defaultGroup == null && config.group != null) settings.defaultGroup = config.group
        WidgetPhotos.draft(app, draftKey).delete()
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))

        val id = appWidgetId
        val group = config.group ?: settings.defaultGroup
        finish()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                WidgetUpdater.update(app, id)
                if (group == null) return@launch
                val repo = ScheduleRepository(app)
                if (repo.load(group) == null) {
                    try {
                        repo.refresh(group)
                        WidgetUpdater.update(app, id)
                    } catch (e: Exception) {
                        RefreshScheduler.refreshNow(app)
                    }
                }
                repo.deleteUnused(Widgets.groupsInUse(app))
            } catch (e: Exception) {
                // Без этого ошибка в фоне уронила бы всё приложение.
                CrashLog.record(app, "Настройка виджета $id", e)
            }
        }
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
    val existing = remember { WidgetConfigs(context).get(appWidgetId) }
    val appGroup = settings.defaultGroup
    var useAppGroup by rememberSaveable { mutableStateOf(existing?.group == null && appGroup != null) }
    var ownGroup by rememberSaveable { mutableStateOf(existing?.group) }
    var picking by rememberSaveable { mutableStateOf(appGroup == null && existing?.group == null) }
    var style by rememberSaveable { mutableStateOf(existing?.style ?: Styles.DEFAULT_ID) }
    var subgroup by rememberSaveable { mutableStateOf(existing?.subgroup) }
    var short by rememberSaveable { mutableStateOf(existing?.shortTitles ?: true) }
    var setup by rememberSaveable { mutableStateOf(false) }
    val draftFile = remember { WidgetPhotos.draft(context, draftKey) }
    var draft by rememberSaveable(stateSaver = draftSaver) {
        mutableStateOf(StyleDraft(existing?.options.orEmpty(), existing?.photo ?: PhotoFrame()))
    }
    val currentPhoto = WidgetPhotos.fileFor(context, appWidgetId)
    val widgetSize = remember { widgetSizeDp(context, appWidgetId) }

    fun config() = WidgetConfig(group = if (useAppGroup) null else ownGroup, style = style, subgroup = subgroup, shortTitles = short)
    val hasGroup = (if (useAppGroup) appGroup else ownGroup) != null
    fun merged(next: StyleDraft) = next.copy(options = draft.options + next.options)

    val scroll = rememberScrollState()
    val showDivider by remember { derivedStateOf { scroll.value > 0 } }
    val page = when {
        setup -> WidgetPage.STYLE
        picking -> WidgetPage.GROUP
        else -> WidgetPage.OVERVIEW
    }
    ScreenTransition(page, depth = { if (it == WidgetPage.OVERVIEW) 0 else 1 }) { current ->
        if (current == WidgetPage.STYLE) {
            val st = Styles.byId(context, style)
            val g = if (useAppGroup) appGroup else ownGroup
            StyleSetupScreen(
                style = st,
                initial = draft,
                currentPhoto = currentPhoto,
                draftFile = draftFile,
                widthDp = widgetSize.first,
                heightDp = widgetSize.second,
                display = { now -> previewDisplay(context, g, (subgroup ?: settings.subgroup).takeIf { it > 0 }, now, short) },
                onChange = { draft = merged(it) },
                onBack = { setup = false },
                onDone = { onApply(config(), merged(it)) },
                shortTitles = short,
                onShortTitles = { short = it },
            )
            return@ScreenTransition
        }

        if (current == WidgetPage.GROUP) {
            val canBack = appGroup != null || ownGroup != null
            GroupPickerScreen(
                title = "Группа для виджета",
                current = if (useAppGroup) appGroup else ownGroup,
                onBack = { if (canBack) picking = false else onClose() },
                onPicked = {
                    ownGroup = it
                    useAppGroup = false
                    picking = false
                },
            )
            return@ScreenTransition
        }

        val group = if (useAppGroup) appGroup else ownGroup
        val effectiveSubgroup = (subgroup ?: settings.subgroup).takeIf { it > 0 }
        val subgroups = remember(group) { group?.let { ScheduleRepository(context).load(it) }?.subgroupCount() ?: 0 }
        BackHandler(onBack = onClose)
        Column(Modifier.fillMaxSize().background(c.bg)) {
            ScreenHeader(
                "Виджет расписания",
                onBack = onClose,
                divider = showDivider,
                backIcon = LucideIcons.close,
                backDescription = "Отменить",
                actions = {
                    CircleButton(LucideIcons.check, "Готово", enabled = hasGroup, onClick = { onApply(config(), draft) })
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
                if (existing != null && !picking) {
                    PillButton("Открыть расписание", onClick = {
                        context.startActivity(openAppIntent(context, appWidgetId, existing.group ?: appGroup))
                    }, modifier = Modifier.fillMaxWidth())
                }
                SettingsSection("Группа") {
                    AppCard(padding = PaddingValues(0.dp)) {
                        if (appGroup != null) {
                            ChoiceRow(
                                title = "Как в приложении",
                                subtitle = listOfNotNull(appGroup, groupSubtitle(context, appGroup)).joinToString(" · "),
                                selected = useAppGroup,
                                divider = false,
                                onClick = { useAppGroup = true },
                            )
                        }
                        ChoiceRow(
                            title = ownGroup ?: "Своя группа",
                            subtitle = if (ownGroup != null) groupSubtitle(context, ownGroup) ?: "Своя группа" else "Любая группа любого факультета",
                            selected = !useAppGroup,
                            divider = appGroup != null,
                            onClick = { if (ownGroup == null) picking = true else useAppGroup = false },
                        ) {
                            PillButton(if (ownGroup == null) "Выбрать" else "Изменить", onClick = { picking = true })
                        }
                    }
                }
                val maxSub = maxOf(subgroups, subgroup ?: 0)
                if (maxSub > 0) {
                    SettingsSection("Подгруппа") {
                        Segmented(
                            options = listOf<Int?>(null, 0) + (1..maxSub).toList(),
                            selected = subgroup,
                            label = {
                                when (it) {
                                    null -> "Как в прил."
                                    0 -> "Все"
                                    else -> "$it"
                                }
                            },
                            onSelect = { subgroup = it },
                        )
                        Hint("«Как в прил.» — подгруппа из настроек приложения.")
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabel("Стиль")
                    val photoFile = draft.newPhoto?.takeIf { it.isFile } ?: currentPhoto
                    StylePicker(
                        selected = style,
                        display = { now -> previewDisplay(context, group, effectiveSubgroup, now, short) },
                        onSelect = { style = it },
                        onSetup = { style = it; setup = true },
                        options = draft.options,
                        onTheme = { key, tone ->
                            draft = draft.copy(options = draft.options + (key to tone))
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

private enum class WidgetPage { OVERVIEW, STYLE, GROUP }

/** Строка выбора в карточке: отметка, заголовок с подписью и, если нужно, кнопка справа. */
@Composable
private fun ChoiceRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    divider: Boolean,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val c = appColors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .drawBehind {
                if (divider) drawLine(c.cardBorder, Offset(16.dp.toPx(), 0.5.dp.toPx()), Offset(size.width, 0.5.dp.toPx()), strokeWidth = 1.dp.toPx())
            }
            .bounceClick(onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectMark(selected)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Type.rowTitle, color = c.text)
            if (!subtitle.isNullOrEmpty()) Text(subtitle, style = Type.caption, color = c.sec)
        }
        trailing()
    }
}

/** Размер виджета в dp, как его видит лаунчер в портрете; если ещё неизвестен — стандартный 4×2. */
private fun widgetSizeDp(context: android.content.Context, appWidgetId: Int): Pair<Float, Float> {
    val size = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)?.let(WidgetSizes::from)?.portrait
    return if (size != null) size.width.value to size.height.value else 316f to 168f
}
