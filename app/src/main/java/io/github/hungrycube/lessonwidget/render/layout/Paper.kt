package io.github.hungrycube.lessonwidget.render.layout

import io.github.hungrycube.lessonwidget.render.Align
import io.github.hungrycube.lessonwidget.render.Frame
import io.github.hungrycube.lessonwidget.render.agenda
import io.github.hungrycube.lessonwidget.render.card
import kotlin.math.max

/**
 * Лист: шапка, крупное название, подпись курсивом, внизу «время — следующая пара». Маркер показывает прогресс.
 * Линейки и поле рисует фон стиля (слои rules и line). metrics: textLeft — где начинается текст (правее поля).
 * Роль nextTitle — название следующей пары, next — время и аудитория. Цвет number — номер пары.
 */
internal fun Frame.paper() {
    card()
    val step = if (flag("lines")) 22f else 12f
    if (!flag("plain")) {
        var y = step
        while (y < H - 6f) {
            if (flag("dots")) {
                var x = step
                while (x < W - 6f) {
                    p.circle(x, y, .85f, c("track"))
                    x += step
                }
            } else p.rect(6f, y, W - 6f, y + .55f, c("track"))
            y += step
        }
        if (flag("grid")) {
            var x = step
            while (x < W - 6f) {
                p.rect(x, 6f, x + .55f, H - 6f, c("track"))
                x += step
            }
        }
    }
    val header = role("header")
    val title = role("title")
    val details = role("details")
    val next = role("next")
    val left = m("textLeft", 40f)
    var y = top
    val headerLeft = when {
        f == null -> sv("headerNone")
        isLesson -> sv("headerLesson")
        upcoming -> sv("headerUpcoming")
        else -> sv("headerNextDay")
    }
    val num = if (d.countdownTo != null) counterText() else s("numberBadge")
    val nw = num?.let { p.text(it, r, y, header.typo, c("accent"), Align.END) + 10f } ?: 0f
    p.text(headerLeft, left, y, header.typo, header.color, maxWidth = r - left - nw)
    y += p.lineHeight(header.typo) + 6f

    val bodyLh = p.lineHeight(details.typo)
    val nextTitle = role("nextTitle", "details")
    val nextT = nextTitle.typo
    val bottomLh = p.lineHeight(nextT)
    val avail = mainBottom - y
    val titleMin = p.lineHeight(title.typo) * 0.86f
    val showNext = avail >= titleMin + bodyLh + bottomLh + 4f
    val showDetails = avail >= titleMin + bodyLh + (if (showNext) bottomLh else 0f) + 2f
    val fitted = p.fit(d.title, title.typo, r - left, avail - (if (showNext) bottomLh else 0f) - (if (showDetails) bodyLh else 0f) - 4f)
    for ((index, line) in fitted.lines.withIndex()) {
        val bottom = y + (index + 1) * fitted.lineHeight
        val end = minOf(r, left + p.width(line, fitted.typo) + 3f)
        p.roundRect(left - 3f, bottom - fitted.lineHeight * .38f, end, bottom - 2f, 2f, c("marker"))
    }
    p.drawFitted(fitted, left, y, title.color)
    y += fitted.height
    if (showDetails) {
        y += 2f
        val room = s("roomLabel")
        val w = room?.let { p.width(it, details.typo) } ?: 0f
        val inset = if (w > 0 && w < r - left - 14f) 5f else 0f
        if (inset > 0) p.roundRectStroke(left, y, left + w + 10f, y + bodyLh, bodyLh / 2, c("accent"))
        p.text(detailsText(), left + inset, y, details.typo, details.color, maxWidth = r - left - inset)
        y += bodyLh
    }
    val end = mainBottom - if (showNext) bottomLh else 0f
    if (end - y >= 10f) d.progress?.let {
        val mid = (end + y) / 2
        p.roundRect(left, mid - 2f, r, mid + 2f, 2f, c("track"))
        p.roundRect(left, mid - 2f, left + (r - left) * it, mid + 2f, 2f, c("accent"))
    }

    if (showNext) {
        val rowTop = mainBottom - bottomLh
        val base = p.baseline(rowTop, nextT)
        val n = d.next
        if (n != null) {
            var rx = r
            n.room?.let { rx -= p.textAtBaseline(it, rx, base, next.typo, next.color, Align.END) + 10f }
            var x = left
            x += p.textAtBaseline(sv("nextPrefix"), x, base, next.typo, next.color)
            val name = p.ellipsize(n.title, nextT, max(0f, rx - x))
            p.textAtBaseline(name, x, base, nextT, nextTitle.color)
        } else {
            p.textAtBaseline(p.ellipsize(nextParts().first, nextT, r - left), left, base, nextT, c("secondary"))
        }
    }
    if (large) agenda(mainH + 2f, H - pad.bottom, left = left)
}
