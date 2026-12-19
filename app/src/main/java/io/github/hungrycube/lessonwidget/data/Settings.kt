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

    /** Группа по умолчанию — для приложения и виджетов без своей группы. */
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

/** Настройки одного виджета. null в поле — «как в приложении». */
@Serializable
data class WidgetConfig(
    val group: String? = null,
    val style: String? = null,
    /** 0 — все подгруппы. */
    val subgroup: Int? = null,
    /** Настройки стиля (подложка, затемнение…). */
    val options: Map<String, String>? = null,
    /** Кадр своего фото; само фото — WidgetPhotos.file(<appWidgetId>). */
    val photo: PhotoFrame? = null,
    val shortTitles: Boolean? = null,
)

class WidgetConfigs(private val context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun get(appWidgetId: Int): WidgetConfig? = synchronized(prefs) {
        val raw = prefs.getString(key(appWidgetId), null) ?: return null
        val saved = runCatching { json.decodeFromString(WidgetConfig.serializer(), raw) }.getOrNull() ?: return null
        if (saved.shortTitles != null) return saved
        val config = Settings(context).legacyConfig(saved)
        val night = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val options = config.options.orEmpty().mapValues { (key, value) ->
            if (value != "auto") value else when (key) {
                "minimalTone" -> if (night) "gray" else "warm"
                "nothingTheme", "netiTheme" -> if (night) "dark" else "light"
                else -> value
            }
        }
        if (config.style == "photo") {
            val from = WidgetPhotos.file(context, WidgetPhotos.DEFAULT)
            val to = WidgetPhotos.file(context, "$appWidgetId")
            if (from.isFile && !to.isFile) runCatching { WidgetPhotos.copy(from, to) }
                .onFailure { CrashLog.record(context, "Перенос фото", it) }
        }
        config.copy(options = options).also { set(appWidgetId, it) }
    }

    fun set(appWidgetId: Int, config: WidgetConfig) = synchronized(prefs) {
        val saved = config.copy(shortTitles = config.shortTitles ?: true)
        prefs.edit { putString(key(appWidgetId), json.encodeToString(WidgetConfig.serializer(), saved)) }
    }

    fun remove(appWidgetId: Int) = synchronized(prefs) { prefs.edit { remove(key(appWidgetId)) } }

    fun ids(): List<Int> = prefs.all.keys.mapNotNull { it.removePrefix("w_").toIntOrNull() }

    private fun key(id: Int) = "w_$id"
}
