package io.github.hungrycube.lessonwidget.data

import android.content.Context
import androidx.core.content.edit
import io.github.hungrycube.lessonwidget.render.Styles
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Настройки приложения. Хранятся только на телефоне. */
class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    // Запоминаем установку при первом запуске этой версии, до выбора группы.
    fun registerCustomizationIntro(updated: Boolean) {
        if (!prefs.contains("customization_120")) {
            prefs.edit { putBoolean("customization_120", updated && defaultGroup != null) }
        }
    }

    val customizationIntro: Boolean get() = prefs.getBoolean("customization_120", false)

    fun dismissCustomizationIntro() {
        prefs.edit { putBoolean("customization_120", false) }
    }

    /** Общая группа расписания и виджета. */
    var defaultGroup: String?
        get() = prefs.getString("default_group", null)
        set(value) = prefs.edit { putString("default_group", value) }

    /** Последние выбранные группы (в приложении и для виджетов), новые первыми. */
    var recentGroups: List<String>
        get() = prefs.getString("recent_groups", null)?.split('|')?.filter { it.isNotBlank() }.orEmpty()
        set(value) = prefs.edit { putString("recent_groups", value.joinToString("|")) }

    fun addRecent(group: String) {
        recentGroups = (listOf(group) + recentGroups.filter { it != group }).take(5)
    }

    /** Тема приложения: «auto» — как в системе, «light», «dark». */
    var theme: String
        get() = prefs.getString("theme", "auto") ?: "auto"
        set(value) = prefs.edit { putString("theme", value) }

    /** Подгруппа: 0 — показывать все. */
    var subgroup: Int
        get() = prefs.getInt("subgroup", 0)
        set(value) = prefs.edit { putInt("subgroup", value) }

    var lastUpdateCheck: Long
        get() = prefs.getLong("last_update_check", 0L)
        set(value) = prefs.edit { putLong("last_update_check", value) }

    /** Только для переноса уже установленных виджетов со старой версии. */
    internal fun legacyConfig(config: WidgetConfig): WidgetConfig = config.copy(
        style = config.style ?: prefs.getString("default_style", Styles.DEFAULT_ID),
        options = config.options ?: prefs.getString("default_options", null)
            ?.let { runCatching { json.decodeFromString(optionsSerializer, it) }.getOrNull() }.orEmpty(),
        photo = config.photo ?: prefs.getString("default_photo", null)
            ?.let { runCatching { json.decodeFromString(PhotoFrame.serializer(), it) }.getOrNull() },
        shortTitles = prefs.getBoolean("short_titles", true),
    )

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        val optionsSerializer = MapSerializer(String.serializer(), String.serializer())
    }
}

/** Общее оформление. Поля group и subgroup нужны для чтения старых записей. */
@Serializable
data class WidgetConfig(
    val group: String? = null,
    val style: String? = null,
    /** 0 — все подгруппы. */
    val subgroup: Int? = null,
    /** Настройки стиля (подложка, затемнение…). */
    val options: Map<String, String>? = null,
    /** Кадр своего фото; само фото — WidgetPhotos.shared(context). */
    val photo: PhotoFrame? = null,
    val shortTitles: Boolean? = null,
)

class WidgetConfigs(private val context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private fun read(key: String): WidgetConfig? = prefs.getString(key, null)?.let {
        runCatching { json.decodeFromString(WidgetConfig.serializer(), it) }.getOrNull()
    }

    fun shared(): WidgetConfig = synchronized(prefs) {
        read("shared") ?: migrate()
    }

    private fun migrate(): WidgetConfig {
        val id = io.github.hungrycube.lessonwidget.widget.Widgets.ids(context).sorted()
            .firstOrNull { prefs.contains(key(it)) }
        val saved = id?.let { read(key(it)) } ?: WidgetConfig()
        val settings = Settings(context)
        if (settings.defaultGroup == null && saved.group != null) {
            settings.defaultGroup = saved.group
            settings.subgroup = saved.subgroup ?: 0
        }
        val config = if (saved.shortTitles == null) settings.legacyConfig(saved) else saved
        val night = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val options = config.options.orEmpty().mapValues { (key, value) ->
            if (value != "auto") value else when (key) {
                "minimalTone" -> if (night) "gray" else "warm"
                "nothingTheme", "netiTheme" -> if (night) "dark" else "light"
                else -> value
            }
        }
        if (id != null) {
            val from = WidgetPhotos.file(context, "$id")
            if (from.isFile) runCatching { WidgetPhotos.copy(from, WidgetPhotos.file(context, WidgetPhotos.DEFAULT)) }
                .onFailure { CrashLog.record(context, "Перенос фото", it) }
        }
        return config.copy(group = null, subgroup = null, options = options).also { save(it) }
    }

    fun save(config: WidgetConfig) = synchronized(prefs) {
        val shared = config.copy(group = null, subgroup = null, shortTitles = config.shortTitles ?: true)
        prefs.edit { putString("shared", json.encodeToString(WidgetConfig.serializer(), shared)) }
    }

    fun remove(appWidgetId: Int) = synchronized(prefs) { prefs.edit { remove(key(appWidgetId)) } }


    private fun key(id: Int) = "w_$id"
}
