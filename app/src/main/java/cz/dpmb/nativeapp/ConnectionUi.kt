package cz.dpmb.nativeapp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.time.Duration
import java.time.OffsetDateTime
import kotlin.math.abs
import kotlin.math.ceil

object ConnectionUi {
    const val COLOR_TIME_RED = 0xFFF4030B.toInt()
    const val COLOR_ON_TIME = 0xFF148E01.toInt()
    const val COLOR_OCC_LOW = 0xFF0E6601.toInt()
    const val COLOR_OCC_MED = 0xFFED7D1E.toInt()
    const val COLOR_OCC_HIGH = 0xFFDA2127.toInt()
    const val COLOR_OCC_CRIT = 0xFF8B0000.toInt()

    fun transitGlyph(lineType: Int): Int = when (lineType) {
        0 -> 0xf179
        1 -> 0xf112
        5 -> 0xf186
        3 -> 0xf14e
        else -> 0xf114
    }

    fun transitIcon(ctx: Context, lineType: Int, color: Int = Colors.GRAY, sizeSp: Float = 20f): TextView =
        Ui.iconView(ctx, 0, sizeSp, color, String(Character.toChars(transitGlyph(lineType))))

    fun lowFloorIcon(ctx: Context, color: Int = Colors.GRAY): TextView =
        Ui.iconView(ctx, 0, 18f, color, String(Character.toChars(0xf18c)))

    fun occupancyBadge(ctx: Context, percent: Int?): View? {
        if (percent == null) return null
        val bg = when {
            percent <= 35 -> COLOR_OCC_LOW
            percent <= 65 -> COLOR_OCC_MED
            percent <= 85 -> COLOR_OCC_HIGH
            else -> COLOR_OCC_CRIT
        }
        return Ui.iconView(ctx, 0, 15f, Colors.WHITE, String(Character.toChars(0xf188))).apply {
            gravity = Gravity.CENTER
            background = Ui.roundRect(bg, Ui.dp(ctx, 6f).toFloat())
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 28f), Ui.dp(ctx, 28f))
            includeFontPadding = false
        }
    }

    fun stopModeBadge(ctx: Context, mode: String): TextView? {
        val m = mode.trim().uppercase()
        if (m.isEmpty()) return null
        return Ui.tv(ctx, m.take(1), 11f, Colors.WHITE, Ui.bold(ctx)).apply {
            gravity = Gravity.CENTER
            background = Ui.roundRect(Color.parseColor("#6B6B6B"), Ui.dp(ctx, 4f).toFloat())
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 18f), Ui.dp(ctx, 18f)).apply {
                marginEnd = Ui.dp(ctx, 6f)
            }
        }
    }

    fun countdownText(ctx: Context, c: Connection): String {
        val target = try {
            OffsetDateTime.parse(c.departureIso)
        } catch (_: Exception) {
            return c.departureTime
        }
        val now = OffsetDateTime.now()
        val today = now.toLocalDate()
        val day = target.toLocalDate()
        val timeText = try {
            target.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
        } catch (_: Exception) {
            c.departureTime
        }
        if (day.isAfter(today)) {
            return if (day == today.plusDays(1)) {
                ctx.t("Zítra v %s", "Tomorrow at %s").format(timeText)
            } else {
                val d = day.format(java.time.format.DateTimeFormatter.ofPattern("d.M."))
                ctx.t("%s v %s", "%s at %s").format(d, timeText)
            }
        }
        if (day.isBefore(today)) {
            val d = day.format(java.time.format.DateTimeFormatter.ofPattern("d.M."))
            return ctx.t("%s v %s", "%s at %s").format(d, timeText)
        }
        val diff = Duration.between(now, target).toMillis()
        val minutes = ceil(diff / 60000.0).toLong()
        return when {
            minutes <= 0L -> ctx.t("Nyní", "Now")
            minutes == 1L -> ctx.t("Za 1 min", "In 1 min")
            else -> ctx.t("Za %d min", "In %d min").format(minutes)
        }
    }

    fun onTimeOrDelay(ctx: Context, delayMinutes: Int): Pair<String, Int> = if (delayMinutes > 0) {
        Pair(ctx.t("zpoždění %d min", "delay %d min").format(delayMinutes), Color.parseColor("#DA2127"))
    } else {
        Pair(ctx.t("Včas", "On time"), COLOR_ON_TIME)
    }

    /** Draws the vertical route line with a dot at the top and/or bottom of the cell. */
    class TimelineColumn(
        ctx: Context,
        private val lineColor: Int,
        private val topDot: Boolean,
        private val bottomDot: Boolean
    ) : View(ctx) {
        private val r = Ui.dp(ctx, 6f).toFloat()
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = Ui.dp(ctx, 4f).toFloat()
            strokeCap = Paint.Cap.ROUND
            color = Color.argb(70, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor))
        }
        private val strongLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = Ui.dp(ctx, 4f).toFloat()
            strokeCap = Paint.Cap.ROUND
            color = Color.argb(110, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor))
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = lineColor
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val x = width / 2f
            val cy = height / 2f
            if (topDot && bottomDot) {
                canvas.drawLine(x, 0f, x, height.toFloat(), strongLinePaint)
                canvas.drawCircle(x, cy, r, dotPaint)
                return
            }
            val topY = if (topDot) cy else 0f
            val bottomY = if (bottomDot) cy else height.toFloat()
            if (bottomY > topY) {
                canvas.drawLine(x, topY, x, bottomY, linePaint)
            }
            if (topDot) canvas.drawCircle(x, cy, r, dotPaint)
            if (bottomDot) canvas.drawCircle(x, cy, r, dotPaint)
        }
    }

    /** Full-width transfer separator between connection parts. */
    fun transferRow(ctx: Context, part: Part): View {
        val text = if (part.transferDuration > 0) {
            ctx.t("Přesun asi %d min", "Transfer about %d min").format(part.transferDuration)
        } else {
            ctx.t("Přestup", "Transfer")
        }
        return Ui.tv(ctx, text, 14f, Colors.GRAY, Ui.regular(ctx)).apply {
            setPadding(Ui.dp(ctx, 26f), Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 8f))
        }
    }
}
