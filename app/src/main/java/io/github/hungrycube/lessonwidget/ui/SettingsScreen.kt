package io.github.hungrycube.lessonwidget.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.hungrycube.lessonwidget.BuildConfig
import io.github.hungrycube.lessonwidget.core.display.Phase
import io.github.hungrycube.lessonwidget.core.display.WidgetDisplay
import io.github.hungrycube.lessonwidget.core.groups.Faculties
import io.github.hungrycube.lessonwidget.core.groups.describe
import io.github.hungrycube.lessonwidget.core.groups.subgroupCount
import io.github.hungrycube.lessonwidget.data.GroupsRepository
import io.github.hungrycube.lessonwidget.data.ReleaseInfo
import io.github.hungrycube.lessonwidget.data.ScheduleRepository
import io.github.hungrycube.lessonwidget.data.Settings
import io.github.hungrycube.lessonwidget.data.UpdateChecker
import io.github.hungrycube.lessonwidget.data.humanMessage
import io.github.hungrycube.lessonwidget.render.Demo
import io.github.hungrycube.lessonwidget.ui.design.AppCard
import io.github.hungrycube.lessonwidget.ui.design.Dims
import io.github.hungrycube.lessonwidget.ui.design.Hint
import io.github.hungrycube.lessonwidget.ui.design.LucideIcons
import io.github.hungrycube.lessonwidget.ui.design.PillButton
import io.github.hungrycube.lessonwidget.ui.design.PillKind
import io.github.hungrycube.lessonwidget.ui.design.ScreenHeader
import io.github.hungrycube.lessonwidget.ui.design.Segmented
import io.github.hungrycube.lessonwidget.ui.design.SettingsSection
import io.github.hungrycube.lessonwidget.ui.design.Type
import io.github.hungrycube.lessonwidget.ui.design.appColors
import io.github.hungrycube.lessonwidget.ui.design.buttonSurface
import io.github.hungrycube.lessonwidget.widget.WidgetUpdater
import io.github.hungrycube.lessonwidget.widget.Widgets
import kotlinx.coroutines.launch

/** Данные для превью стилей: реальное расписание группы, а если его нет — момент из макета. */
fun previewDisplay(context: Context, group: String?, subgroup: Int?, now: Long, shortTitles: Boolean = true): WidgetDisplay {
    val d = Widgets.displayFor(context, group, subgroup, now, shortTitles)
    return if (group == null || d.phase == Phase.NO_DATA) Demo.display(now) else d
}

/** Подпись выбранной группы: «ФМА · бакалавриат, специалитет» из списка групп или факультет из заголовка расписания. */
fun groupSubtitle(context: Context, group: String?): String? {
    if (group == null) return null
    GroupsRepository(context).find(group)?.describe()?.takeIf { it.isNotEmpty() }?.let { return it }
    return Faculties.fromTitle(ScheduleRepository(context).load(group)?.title, group)
}

/** Шрифты из лицензий в assets — то, что реально лежит в приложении. */
private fun usedFonts(context: Context): String {
    val pretty = mapOf("inter_tight" to "Inter Tight", "jetbrains_mono" to "JetBrains Mono", "roboto_flex" to "Roboto Flex", "open_sans" to "Open Sans")
    return runCatching { context.assets.list("licenses")?.toList() }.getOrNull().orEmpty()
        .filter { it.startsWith("OFL-") }
        .map { it.removePrefix("OFL-").substringBefore('.') }
        .sorted()
        .joinToString(", ") { pretty[it] ?: it.replaceFirstChar { ch -> ch.uppercaseChar() } }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onChangeGroup: () -> Unit, onWidget: () -> Unit = {}) {
    val context = LocalContext.current
    val c = appColors
    val settings = remember { Settings(context) }
    val scope = rememberCoroutineScope()
    val group = settings.defaultGroup
    val schedule = remember(group) { group?.let { ScheduleRepository(context).load(it) } }
    val subtitle = remember(group) { groupSubtitle(context, group) }
    var subgroup by remember { mutableIntStateOf(settings.subgroup) }
    fun widgetsChanged() {
        scope.launch { WidgetUpdater.updateAll(context) }
    }

    val scroll = rememberScrollState()
    val showDivider by remember { derivedStateOf { scroll.value > 0 } }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(c.bg)) {
        ScreenHeader("Настройки", onBack, divider = showDivider)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .navigationBarsPadding()
                .padding(start = Dims.side, end = Dims.side, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            SettingsSection("Группа") {
                AppCard(padding = PaddingValues(start = 18.dp, top = 12.dp, end = 12.dp, bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(group ?: "Не выбрана", style = Type.groupCode, color = c.text)
                            Text(subtitle ?: if (group == null) "Выберите свою группу" else "НГТУ НЭТИ", style = Type.caption, color = c.sec)
                        }
                        PillButton(
                            if (group == null) "Выбрать" else "Изменить",
                            onClick = onChangeGroup,
                            kind = if (group == null) PillKind.Primary else PillKind.Soft,
                        )
                    }
                }
            }
            // Подгруппы — по данным выбранной группы; если пары не делятся, секции нет.
            val count = maxOf(schedule?.subgroupCount() ?: 0, subgroup)
            if (count > 0) {
                SettingsSection("Подгруппа") {
                    Segmented(
                        options = listOf(0) + (1..count).toList(),
                        selected = subgroup,
                        label = { if (it == 0) "Все" else "$it" },
                        onSelect = { n ->
                            subgroup = n
                            settings.subgroup = n
                            widgetsChanged()
                        },
                    )
                    Hint("Пары другой подгруппы не показываются.")
                }
            }
            SettingsSection("Виджет") {
                PillButton("Выбрать стиль и настроить", onClick = onWidget, modifier = Modifier.fillMaxWidth())
            }
            SettingsSection("Тема приложения") {
                Segmented(
                    options = listOf("auto", "light", "dark"),
                    selected = ThemeChoice.mode,
                    label = {
                        when (it) {
                            "light" -> "Светлая"
                            "dark" -> "Тёмная"
                            else -> "Авто"
                        }
                    },
                    onSelect = { ThemeChoice.set(context, it) },
                )
                Hint("«Авто» — как в системе. На виджет не влияет, у него свой стиль.")
            }
            SettingsSection("Обновления") { UpdateCard() }
            SettingsSection("Автор и отзывы") { AuthorCard() }
            SettingsSection("Виджет отстаёт?") { WidgetLagCard() }
            SettingsSection("Отчёт об ошибке") { CrashReportCard() }
            SettingsSection("О приложении") { AboutCard() }
        }
    }
}

private sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Failed(val message: String) : UpdateState
}

@Composable
private fun UpdateCard() {
    val context = LocalContext.current
    val c = appColors
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    fun check() {
        state = UpdateState.Checking
        scope.launch {
            state = try {
                val rel = UpdateChecker.latest()
                Settings(context).lastUpdateCheck = System.currentTimeMillis()
                if (UpdateChecker.isNewer(rel.version)) UpdateState.Available(rel) else UpdateState.UpToDate
            } catch (e: Exception) {
                UpdateState.Failed(e.humanMessage())
            }
        }
    }
    AppCard(padding = PaddingValues(start = 18.dp, top = 12.dp, end = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Версия ${BuildConfig.VERSION_NAME}", style = Type.itemTitle, color = c.text)
                val (text, color) = when (val s = state) {
                    UpdateState.UpToDate -> "Установлена · это последняя версия" to c.sec
                    is UpdateState.Available -> "Доступна ${s.release.version}" to c.text
                    is UpdateState.Failed -> "Не удалось проверить: ${s.message}" to c.warn
                    else -> "Установлена" to c.sec
                }
                Text(text, style = Type.caption, color = color)
            }
            val s = state
            if (s is UpdateState.Available) {
                UpdateButton(s.release)
            } else {
                PillButton("Проверить", onClick = ::check, loading = s == UpdateState.Checking)
            }
        }
        val s = state
        if (s is UpdateState.Available) {
            s.release.body?.takeIf { it.isNotBlank() }?.let {
                Text(it.trim(), style = Type.small, color = c.sec, maxLines = 12, modifier = Modifier.padding(top = 10.dp, end = 6.dp))
            }
            Hint("В RuStore новая версия может появиться позже. Если скачаете APK с GitHub, откройте файл и нажмите «Обновить».", Modifier.padding(top = 8.dp, end = 6.dp))
        }
    }
}

@Composable
private fun AuthorCard() {
    val context = LocalContext.current
    val c = appColors
    AppCard(spacing = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).buttonSurface(22.dp), contentAlignment = Alignment.Center) {
                Text("Т", style = Type.avatar, color = c.text)
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text("Сделано Тёмой", style = Type.itemTitle, color = c.text)
                Text("@jackkidney", style = Type.caption, color = c.sec)
            }
        }
        Text(
            "Если виджет где-то ошибается, чего-то не хватает или есть идея для нового стиля — напишите в Telegram. " +
                "Буду рад любому отзыву, даже короткому.",
            style = Type.detail,
            color = c.sec,
        )
        PillButton(
            "Написать в Telegram",
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/jackkidney"))) },
            kind = PillKind.Primary,
            icon = LucideIcons.send,
            height = Dims.pillTall,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AboutCard() {
    val context = LocalContext.current
    val c = appColors
    val fonts = remember { usedFonts(context) }
    AppCard(spacing = 8.dp) {
        Text(
            "Неофициальное приложение. Не связано с НГТУ НЭТИ и не одобрено университетом. " +
                "Расписание берётся с публичной страницы nstu.ru раз в сутки. Если что-то расходится — верно расписание на сайте.",
            style = Type.detail,
            color = c.text,
        )
        Text(
            "Приложение ничего не собирает и не отправляет, кроме запросов к сайту НГТУ и проверки версий на GitHub.",
            style = Type.small,
            color = c.ter,
        )
        Text("Шрифты: $fonts — SIL Open Font License. Иконки — Lucide (ISC).", style = Type.small, color = c.ter)
        PillButton(
            "Проект на GitHub",
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${BuildConfig.GITHUB_REPO}"))) },
            kind = PillKind.Outline,
            trailingIcon = LucideIcons.external,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}


@Composable
internal fun UpdateButton(release: ReleaseInfo) {
    var choosing by androidx.compose.runtime.saveable.rememberSaveable(release.tag) { mutableStateOf(false) }
    val context = LocalContext.current
    fun open(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            choosing = false
        } catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(context, "Не удалось открыть ссылку. Проверьте браузер.", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    PillButton("Обновить", onClick = { choosing = true }, kind = PillKind.Primary)
    if (choosing) androidx.compose.ui.window.Dialog(onDismissRequest = { choosing = false }) {
        AppCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(18.dp)) {
            Text("Как обновить приложение?", style = Type.itemTitle, color = appColors.text)
            Text("Версия " + release.version, style = Type.small, color = appColors.sec)
            PillButton("Через RuStore", onClick = {
                open("https://www.rustore.ru/catalog/app/io.github.hungrycube.lessonwidget")
            }, modifier = Modifier.padding(top = 16.dp).fillMaxWidth(), kind = PillKind.Primary)
            PillButton("Скачать APK с GitHub", onClick = {
                open(release.apk?.downloadUrl ?: release.pageUrl)
            }, modifier = Modifier.padding(top = 8.dp).fillMaxWidth())
            Hint("Если в RuStore обновления ещё нет, скачайте APK или попробуйте позже.", Modifier.padding(top = 12.dp))
            PillButton("Отмена", onClick = { choosing = false }, modifier = Modifier.padding(top = 12.dp).fillMaxWidth())
        }
    }
}
