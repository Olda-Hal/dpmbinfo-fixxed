package cz.dpmb.nativeapp

import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class EventsActivity : AppCompatActivity() {

    private lateinit var progress: ProgressBar
    private lateinit var scroll: ScrollView
    private lateinit var list: LinearLayout
    private lateinit var errorBox: LinearLayout
    private lateinit var errorText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)
        buildUi()
        loadEvents()
    }

    private fun buildUi() {
        val ctx: Context = this
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        setContentView(root)
        Ui.applyInsets(root)

        val topBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 4f), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(ctx, 60f)
            )
        }
        topBar.addView(Ui.iconView(ctx, Icons.CHEVRON_LEFT, 26f, Colors.BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 44f), Ui.dp(ctx, 44f))
            setOnClickListener { finish() }
        })
        topBar.addView(
            Ui.tv(ctx, t("Mimořádné události", "Extraordinary events"), 24f, Colors.BLACK, Ui.bold(ctx)).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(Ui.dp(ctx, 4f), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(topBar)

        val content = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(content)

        progress = ProgressBar(ctx).apply {
            indeterminateTintList = ColorStateList.valueOf(Colors.BLUE)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        content.addView(progress)

        scroll = ScrollView(ctx).apply {
            visibility = View.GONE
            isFillViewport = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(ctx, 6f), 0, Ui.dp(ctx, 16f))
            setClipChildren(false)
            setClipToPadding(false)
        }
        scroll.addView(
            list,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        content.addView(scroll)

        errorBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
            setPadding(Ui.dp(ctx, 24f), Ui.dp(ctx, 24f), Ui.dp(ctx, 24f), Ui.dp(ctx, 24f))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        errorText = Ui.tv(ctx, "", 15f, Colors.GRAY, Ui.regular(ctx)).apply {
            gravity = Gravity.CENTER
        }
        errorBox.addView(
            errorText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        val retry = Ui.tv(ctx, t("Zkusit znovu", "Retry"), 15f, Colors.WHITE, Ui.bold(ctx)).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 22f), Ui.dp(ctx, 10f), Ui.dp(ctx, 22f), Ui.dp(ctx, 10f))
            background = Ui.roundRect(Colors.BLUE, Ui.dp(ctx, 8f).toFloat())
            setOnClickListener { loadEvents() }
        }
        errorBox.addView(
            retry,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 16f) }
        )
        content.addView(errorBox)
    }

    private fun loadEvents() {
        progress.visibility = View.VISIBLE
        scroll.visibility = View.GONE
        errorBox.visibility = View.GONE
        Api.bg({ EventItem.parse(Api.getEvents()) }, onMain@{ res ->
            if (isFinishing || isDestroyed) return@onMain
            res.onSuccess { items -> renderEvents(items) }
                .onFailure { err ->
                    showError(err.message ?: t("Chyba sítě", "Network error"))
                }
        })
    }

    private fun renderEvents(items: List<EventItem>) {
        progress.visibility = View.GONE
        errorBox.visibility = View.GONE
        scroll.visibility = View.VISIBLE
        list.removeAllViews()
        if (items.isEmpty()) {
            list.addView(
                Ui.tv(this, t("Žádné mimořádné události", "No extraordinary events"), 16f, Colors.GRAY, Ui.regular(this)).apply {
                    gravity = Gravity.CENTER
                    setPadding(Ui.dp(this@EventsActivity, 24f), Ui.dp(this@EventsActivity, 48f), Ui.dp(this@EventsActivity, 24f), Ui.dp(this@EventsActivity, 24f))
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            return
        }
        for (item in items) list.addView(buildCard(item))
    }

    private fun showError(msg: String) {
        progress.visibility = View.GONE
        scroll.visibility = View.GONE
        errorText.text = t("Nepodařilo se načíst data", "Failed to load data") + "\n" + msg
        errorBox.visibility = View.VISIBLE
    }

    private fun validityText(from: String, to: String): String {
        val f = Ui.fmtDateTime(from)
        val e = Ui.fmtDateTime(to)
        return when {
            f.isNotEmpty() && e.isNotEmpty() -> t("Platnost: od $f do $e", "Validity: from $f to $e")
            f.isNotEmpty() -> t("Platnost: od $f", "Validity: from $f")
            e.isNotEmpty() -> t("Platnost: do $e", "Validity: until $e")
            else -> ""
        }
    }

    private fun buildLineBadges(lines: List<String>): HorizontalScrollView {
        val ctx: Context = this
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (raw in lines) {
            val name = raw.trim()
            if (name.isEmpty()) continue
            val badge = Ui.lineBadge(ctx, name, 11f)
            badge.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = Ui.dp(ctx, 4f) }
            row.addView(badge)
        }
        return HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(ctx, 8f) }
            addView(
                row,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
    }

    private fun buildCard(e: EventItem): View {
        val ctx: Context = this
        val card = Ui.card(ctx, 12f, 2f).apply {
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 12f), Ui.dp(ctx, 12f), Ui.dp(ctx, 12f))
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(Ui.dp(ctx, 12f), Ui.dp(ctx, 6f), Ui.dp(ctx, 12f), Ui.dp(ctx, 6f))
            }
        }
        if (e.title.isNotBlank()) {
            card.addView(Ui.tv(ctx, e.title, 17f, Colors.BLACK, Ui.bold(ctx)))
        }
        val valid = validityText(e.validFrom, e.validTo)
        if (valid.isNotEmpty()) {
            card.addView(Ui.tv(ctx, valid, 13f, Colors.GRAY, Ui.regular(ctx)).apply {
                setPadding(0, Ui.dp(ctx, 4f), 0, 0)
            })
        }
        if (e.affectedLines.isNotEmpty()) {
            card.addView(buildLineBadges(e.affectedLines))
        }
        val placeCause = listOf(e.place.trim(), e.cause.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
        if (placeCause.isNotEmpty()) {
            card.addView(Ui.tv(ctx, placeCause, 14f, Colors.GRAY, Ui.regular(ctx)).apply {
                setPadding(0, Ui.dp(ctx, 6f), 0, 0)
            })
        }
        if (e.delay > 0) {
            card.addView(Ui.tv(ctx, t("Zpoždění ${e.delay} min", "Delay ${e.delay} min"), 14f, Colors.RED, Ui.semibold(ctx)).apply {
                setPadding(0, Ui.dp(ctx, 6f), 0, 0)
            })
        }
        val body = Ui.htmlSpanned(e.text)
        if (body.isNotEmpty()) {
            card.addView(Ui.tv(ctx, body, 15f, Colors.BLACK, Ui.regular(ctx)).apply {
                setPadding(0, Ui.dp(ctx, 8f), 0, 0)
                setLineSpacing(0f, 1.15f)
                movementMethod = android.text.method.LinkMovementMethod.getInstance()
            })
        }
        if (e.lat != 0.0 || e.lon != 0.0) {
            card.isClickable = true
            val out = android.util.TypedValue()
            if (ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)) {
                card.foreground = androidx.core.content.ContextCompat.getDrawable(ctx, out.resourceId)
            }
            card.setOnClickListener {
                val i = android.content.Intent(ctx, MapPointActivity::class.java)
                i.putExtra(MapPointActivity.EXTRA_LAT, e.lat)
                i.putExtra(MapPointActivity.EXTRA_LON, e.lon)
                i.putExtra(MapPointActivity.EXTRA_TITLE, e.title)
                ctx.startActivity(i)
            }
        }
        return card
    }
}
