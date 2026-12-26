package cz.dpmb.nativeapp

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Html
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

object Colors {
    val RED = Color.parseColor("#DA2127")
    val BLUE = Color.parseColor("#3A71B2")
    val BLACK = Color.parseColor("#000000")
    val GRAY = Color.parseColor("#5D5D5D")
    val LIGHT_GRAY = Color.parseColor("#8A8A8A")
    val DIVIDER = Color.parseColor("#D1D1D1")
    val ALERT_BG = Color.parseColor("#FEEFE2")
    val ALERT_TEXT = Color.parseColor("#B25212")
    val BUTTON_DISABLED = Color.parseColor("#EC9093")
    val FIELD_BG = Color.parseColor("#F2F2F2")
    val WHITE = Color.WHITE
    val GREEN = Color.parseColor("#2E8B57")
}

object Icons {
    const val WARNING = 0xf104
    const val BUS = 0xf112
    const val CHEVRON_LEFT = 0xf11e
    const val CHEVRON_RIGHT = 0xf120
    const val CHEVRON_DOWN = 0xf11c
    const val HEART_FILLED = 0xf141
    const val HEART = 0xf142
    const val LIST_FILTER = 0xf13c
    const val LIST = 0xf153
    const val BOLT = 0xf154
    const val ARROW_POINTER = 0xf159
    const val CLOSE = 0xf174
    const val SWAP_VERTICAL = 0xf17c
    const val CLOCK = 0xf182
    const val PIN = 0xf193
    const val MORE = 0xf132
    const val HOME = 0xf144
    const val SEARCH = 0xf16e
    const val CARD = 0xf12c
    const val GEAR = 0xf170
    const val PLUS = 0xf162
    const val INFO = 0xf146
}

object Ui {
    fun dp(ctx: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

    fun sp(ctx: Context, v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, ctx.resources.displayMetrics)

    fun font(ctx: Context, res: Int): Typeface =
        ResourcesCompat.getFont(ctx, res) ?: Typeface.DEFAULT

    fun regular(ctx: Context) = font(ctx, R.font.open_sans_regular)
    fun medium(ctx: Context) = font(ctx, R.font.open_sans_medium)
    fun semibold(ctx: Context) = font(ctx, R.font.open_sans_semibold)
    fun bold(ctx: Context) = font(ctx, R.font.open_sans_bold)

    fun tv(ctx: Context, text: CharSequence = "", sizeSp: Float = 16f, color: Int = Colors.BLACK, typeface: Typeface = regular(ctx)): TextView =
        TextView(ctx).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            this.typeface = typeface
            includeFontPadding = false
        }

    fun iconView(ctx: Context, code: Int, sizeSp: Float = 22f, color: Int = Colors.BLUE, glyph: String = code.toGlyph()): TextView =
        TextView(ctx).apply {
            typeface = font(ctx, R.font.dpmb_icons)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            text = glyph
            includeFontPadding = false
            gravity = Gravity.CENTER
        }

    private fun Int.toGlyph(): String = String(Character.toChars(this))

    fun roundRect(color: Int, radiusPx: Float, strokeColor: Int? = null, strokeWidthPx: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = radiusPx
            if (strokeColor != null) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }

    fun roundRectStroke(color: Int, radiusPx: Float, strokeColor: Int, strokeWidthPx: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = radiusPx
            setStroke(strokeWidthPx, strokeColor)
        }

    fun card(ctx: Context, radiusDp: Float = 16f, elevationDp: Float = 3f): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = roundRect(Colors.WHITE, dp(ctx, radiusDp).toFloat())
            elevation = dp(ctx, elevationDp).toFloat()
            clipToOutline = false
        }

    fun divider(ctx: Context): View =
        View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1f))
            setBackgroundColor(Colors.DIVIDER)
        }

    fun spacer(ctx: Context, heightDp: Float): View =
        View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, heightDp))
        }

    fun marginParams(w: Int, h: Int, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h).apply {
            setMargins(l, t, r, b)
        }

    fun setupWindow(activity: android.app.Activity) {
        val window = activity.window
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
    }

    fun applyInsets(root: View) {
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    fun htmlSpanned(s: String?): android.text.Spanned {
        if (s.isNullOrBlank()) return android.text.SpannableString("")
        val spaced = s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n\n")
        return Html.fromHtml(spaced, Html.FROM_HTML_MODE_LEGACY)
    }

    fun stripHtml(s: String?): String {
        if (s.isNullOrBlank()) return ""
        val spaced = s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n\n")
        val text = Html.fromHtml(spaced, Html.FROM_HTML_MODE_LEGACY).toString()
        return text.replace(Regex("[ \\t]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim()
    }

    fun fmtTime(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        return try {
            OffsetDateTime.parse(iso).format(DateTimeFormatter.ofPattern("HH:mm"))
        } catch (e: Exception) {
            iso.takeLast(14).take(5)
        }
    }

    fun fmtDateTime(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        return try {
            OffsetDateTime.parse(iso).format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
        } catch (e: Exception) {
            iso
        }
    }

    fun fmtDate(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        return try {
            OffsetDateTime.parse(iso).format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        } catch (e: Exception) {
            iso
        }
    }

    fun lineColor(ctx: Context, lineName: String): Pair<Int, Int> {
        val pair = App.lineColors[lineName]
        if (pair != null) return pair
        // fallback by line number parity
        return Pair(Colors.BLUE, Colors.WHITE)
    }

    fun lineBadge(ctx: Context, lineName: String, textSizeSp: Float = 14f): TextView {
        val (bg, fg) = lineColor(ctx, lineName)
        return TextView(ctx).apply {
            text = lineName
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            setTextColor(fg)
            typeface = bold(ctx)
            includeFontPadding = false
            gravity = Gravity.CENTER
            minWidth = dp(ctx, 34f)
            setPadding(dp(ctx, 7f), dp(ctx, 3f), dp(ctx, 7f), dp(ctx, 3f))
            background = roundRect(bg, dp(ctx, 5f).toFloat())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    fun toast(ctx: Context, msg: String) {
        android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
    }
}

fun Context.t(cs: String, en: String): String = if (App.lang == "en") en else cs
