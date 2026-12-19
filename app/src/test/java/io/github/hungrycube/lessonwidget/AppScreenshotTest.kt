package io.github.hungrycube.lessonwidget

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import java.time.Duration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.test.core.app.ApplicationProvider
import io.github.hungrycube.lessonwidget.core.parse.NstuParser
import io.github.hungrycube.lessonwidget.core.parse.ScheduleAssembler
import io.github.hungrycube.lessonwidget.core.time.NOVOSIBIRSK
import io.github.hungrycube.lessonwidget.data.GroupsRepository
import io.github.hungrycube.lessonwidget.data.PhotoFrame
import io.github.hungrycube.lessonwidget.data.ScheduleRepository
import io.github.hungrycube.lessonwidget.data.Settings
import io.github.hungrycube.lessonwidget.data.WidgetPhotos
import io.github.hungrycube.lessonwidget.render.Styles
import io.github.hungrycube.lessonwidget.ui.AppClock
import io.github.hungrycube.lessonwidget.ui.AppTheme
import io.github.hungrycube.lessonwidget.ui.GroupPickerScreen
import io.github.hungrycube.lessonwidget.ui.ScheduleScreen
import io.github.hungrycube.lessonwidget.ui.SettingsScreen
import io.github.hungrycube.lessonwidget.ui.StyleDraft
import io.github.hungrycube.lessonwidget.ui.StyleSetupScreen
import io.github.hungrycube.lessonwidget.ui.previewDisplay
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Экраны приложения в светлой и тёмной теме (app/build/screenshots/app). Данные — настоящие страницы ЭМ-63 из samples,
 * время зафиксировано, поэтому картинки не зависят от дня сборки. Сравнивать с design/mockups/app-*.html.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppScreenshotTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val out = File(System.getProperty("screenshots.dir") ?: "build/screenshots", "app").apply { mkdirs() }
    private val samples = File(System.getProperty("samples.dir") ?: "../samples")

    private fun nsk(y: Int, m: Int, d: Int, h: Int, min: Int) =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, NOVOSIBIRSK).toInstant().toEpochMilli()

    private fun setNow(millis: Long) {
        AppClock.now = { millis }
        val s = ScheduleAssembler.assemble(
            group = "ЭМ-63",
            semester = NstuParser.parseSchedulePage(File(samples, "schedule_EM-63_semester.html").readText()),
            week = NstuParser.parseSchedulePage(File(samples, "schedule_EM-63_week.html").readText()),
            fetchedAt = millis - 18 * 60_000L,
            today = LocalDate.of(2026, 10, 26),
        )
        ScheduleRepository(context).save(s)
    }

    @Before
    fun setUp() {
        GroupsRepository(context).store(NstuParser.parseGroups(File(samples, "groups.html").readText()))
        Settings(context).apply {
            defaultGroup = "ЭМ-63"
            // Без сети: автоматическая проверка версии в тестах не нужна.
            lastUpdateCheck = System.currentTimeMillis()
            recentGroups = listOf("ЭМ-63", "АВТ-308", "ПМ-41")
        }
        setNow(nsk(2026, 10, 28, 10, 50))
    }

    @After
    fun tearDown() {
        AppClock.now = System::currentTimeMillis
    }

    private fun idle(times: Int) = repeat(times) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(100)
    }

    private fun shot(name: String, dark: Boolean, wait: Int = 10, content: @Composable () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { AppTheme(dark = dark) { content() } }
        idle(wait)
        val view = activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun home(name: String, dark: Boolean, mode: Int = 0, group: String? = "ЭМ-63") =
        shot(name, dark) { ScheduleScreen(group, onSettings = {}, onPickGroup = {}, onConfigureWidget = null, initialMode = mode) }

    @Test
    fun homeDuringLesson() {
        home("home_light", dark = false)
        home("home_dark", dark = true)
    }

    @Test
    fun swipeKeepsScheduleHeaderInPlace() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            AppTheme(dark = false) { ScheduleScreen("ЭМ-63", {}, {}, null) }
        }
        idle(8)
        val view = activity.window.decorView
        val clock = shadowOf(Looper.getMainLooper())
        fun capture(): Bitmap {
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            return image
        }
        val start = SystemClock.uptimeMillis()
        fun touch(action: Int, x: Float) {
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, view.width * x, view.height * 0.48f, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
            clock.idleFor(Duration.ofMillis(32))
        }
        val today = capture()
        touch(MotionEvent.ACTION_DOWN, 0.9f)
        for (step in 1..5) touch(MotionEvent.ACTION_MOVE, 0.9f - step * 0.10f)
        val moving = capture()
        touch(MotionEvent.ACTION_MOVE, 0.13f)
        touch(MotionEvent.ACTION_UP, 0.1f)
        clock.idleFor(Duration.ofMillis(700))
        val week = capture()

        fun Bitmap.section(top: Int, height: Int) = Bitmap.createBitmap(this, 0, top, width, height)
        // Фиксированный экран xhdpi. Сравниваем шапку, сегменты и список отдельно.
        for (frame in listOf(moving, week)) {
            check(today.section(0, 210).sameAs(frame.section(0, 210)))
            check(!today.section(230, 90).sameAs(frame.section(230, 90)))
            check(!today.section(380, 500).sameAs(frame.section(380, 500)))
        }
        check(!moving.section(230, 90).sameAs(week.section(230, 90)))
        File(out, "home_swipe.png").outputStream().use { moving.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun homeEveningShowsTomorrow() {
        setNow(nsk(2026, 10, 27, 20, 30))
        home("home_evening_light", dark = false)
        home("home_evening_dark", dark = true)
    }

    @Test
    fun homeWeekAndEmpty() {
        home("home_week_light", dark = false, mode = 1)
        home("home_week_dark", dark = true, mode = 1)
        home("home_nogroup_light", dark = false, group = null)
        setNow(nsk(2026, 11, 1, 12, 0))
        home("home_sunday_dark", dark = true)
    }

    @Test
    @Config(qualifiers = "w390dp-h3000dp-xhdpi")
    fun settings() {
        shot("settings_light", dark = false, wait = 60) { SettingsScreen(onBack = {}, onChangeGroup = {}) }
        shot("settings_dark", dark = true, wait = 60) { SettingsScreen(onBack = {}, onChangeGroup = {}) }
    }

    @Test
    @Config(qualifiers = "w390dp-h1400dp-xhdpi")
    fun galleryAppliesInApp() = gallery(false)

    @Test
    @Config(qualifiers = "w390dp-h1400dp-xhdpi")
    fun galleryWaitsForCheckFromHome() = gallery(true)

    private fun gallery(fromHome: Boolean) {
        val configs = io.github.hungrycube.lessonwidget.data.WidgetConfigs(context)
        configs.save(io.github.hungrycube.lessonwidget.data.WidgetConfig(style = "glass", options = mapOf("glassTone" to "frost")))
        var saved: StyleDraft? = null
        var saves = 0
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            AppTheme(dark = false) {
                io.github.hungrycube.lessonwidget.widget.ConfigureScreen(if (fromHome) 44 else android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID, { config, draft ->
                    check(config.style == "glass")
                    saves++
                    saved = draft
                }, {})
            }
        }
        val view = activity.window.decorView
        val clock = shadowOf(Looper.getMainLooper())
        fun settle() = clock.idleFor(Duration.ofMillis(500))
        repeat(70) { idle(1); clock.idleFor(Duration.ofMillis(32)) }
        settle()
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        File(out, if (fromHome) "gallery_home.png" else "gallery.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        fun tap(x: Int, y: Int) {
            val start = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x * 2f, y * 2f, 0)
                view.dispatchTouchEvent(e)
                e.recycle()
                clock.idleFor(Duration.ofMillis(32))
            }
            settle()
        }
        // Фиксированная ширина 390 dp, xhdpi. «Дымчатое», затем галочка в шапке.
        check(saves == 0)
        tap(296, if (fromHome) 434 else 368)
        if (fromHome) {
            check(saves == 0)
            tap(352, 36)
        }
        check(saves == 1 && saved?.options?.get("glassTone") == "smoke") { "saves=$saves, draft=$saved" }
    }

    @Test
    fun groupPicker() {
        shot("picker_search_light", dark = false) { GroupPickerScreen("Выбор группы", "ЭМ-63", onBack = {}, onPicked = {}, initialQuery = "эм6") }
        shot("picker_search_dark", dark = true) { GroupPickerScreen("Выбор группы", "ЭМ-63", onBack = {}, onPicked = {}, initialQuery = "ЭМ") }
        shot("picker_recent_light", dark = false) { GroupPickerScreen("Группа для виджета", "ЭМ-63", onBack = {}, onPicked = {}) }
        shot("picker_nothing_dark", dark = true) { GroupPickerScreen("Выбор группы", null, onBack = {}, onPicked = {}, initialQuery = "ЯЯ-999") }
    }

    @Test
    fun personalizedScreens() {
        for ((id, choices) in listOf(
            "oled" to mapOf("oledDial" to "ticks", "oledAccent" to "mint"),
            "minimal" to mapOf("minimalTone" to "gray", "minimalAccent" to "custom"),
            "neti" to mapOf("netiTags" to "outline"),
        )) {
            val style = Styles.byId(context, id)
            shot("setup_$id", dark = id == "oled", wait = 60) {
                StyleSetupScreen(style, StyleDraft(choices, PhotoFrame()), null, WidgetPhotos.draft(context, "test"),
                    316f, 168f, { now -> previewDisplay(context, "ЭМ-63", null, now) }, {}, {}, onDone = {})
            }
        }
    }

    @Test
    fun photoSetupPlaceholder() {
        val style = Styles.byId(context, "photo")
        val draft = WidgetPhotos.draft(context, "test")
        shot("photo_setup_light", dark = false, wait = 30) {
            StyleSetupScreen(
                style = style,
                initial = StyleDraft(emptyMap(), PhotoFrame()),
                currentPhoto = null,
                draftFile = draft,
                widthDp = 316f,
                heightDp = 168f,
                display = { now -> previewDisplay(context, "ЭМ-63", null, now) },
                onChange = {},
                onBack = {},
            )
        }
    }

    @Test
    fun customizationAfterUpgrade() {
        val settings = Settings(context)
        settings.registerCustomizationIntro(true)
        check(settings.customizationIntro)
        shot("intro", false) { ScheduleScreen("ЭМ-63", {}, {}, {}) }
        settings.dismissCustomizationIntro()
        settings.registerCustomizationIntro(true)
        check(!settings.customizationIntro)
    }

    @Test
    fun freshInstallSkipsIntroOnSubsequentUpdates() {
        val settings = Settings(context)
        settings.registerCustomizationIntro(false)
        settings.registerCustomizationIntro(true)
        check(!settings.customizationIntro)
    }

    @Test
    @Config(qualifiers = "w432dp-h768dp-xhdpi")
    fun storeListing() {
        val icon = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(icon)
        for (id in listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
            val layer = requireNotNull(context.getDrawable(id))
            layer.setBounds(-128, -128, 640, 640)
            layer.draw(canvas)
        }
        File(out, "store_icon.png").outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shot("store_day", false) { ScheduleScreen("ЭМ-63", {}, {}, {}) }
        shot("store_week", true) { ScheduleScreen("ЭМ-63", {}, {}, {}, initialMode = 1) }
        setNow(nsk(2026, 10, 28, 21, 0))
        shot("store_evening", false) { ScheduleScreen("ЭМ-63", {}, {}, {}) }
    }
}
