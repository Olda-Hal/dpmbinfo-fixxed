package cz.dpmb.nativeapp

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar

class SearchFormView(private val ctx: Context, private val advanced: Boolean = false) : LinearLayout(ctx) {

    private lateinit var fromText: TextView
    private lateinit var toText: TextView
    private lateinit var fromCircle: View
    private lateinit var toCircle: View
    private lateinit var timeText: TextView
    private lateinit var advChevron: TextView
    private lateinit var advContent: LinearLayout
    private lateinit var button: LinearLayout
    private lateinit var buttonText: TextView
    private lateinit var buttonIcon: TextView
    private lateinit var cbLowFloor: CheckBox
    private lateinit var cbWheelchair: CheckBox
    private lateinit var cbDirect: CheckBox
    private lateinit var viaText: TextView
    private lateinit var viaClear: TextView
    private var advExpanded = false

    init {
        orientation = VERTICAL
        background = Ui.roundRect(Colors.WHITE, Ui.dp(ctx, 16f).toFloat())
        elevation = Ui.dp(ctx, 3f).toFloat()
        clipToOutline = false
        setPadding(0, Ui.dp(ctx, 6f), 0, Ui.dp(ctx, 10f))

        // FROM
        val fromRow = row()
        fromCircle = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 22f), Ui.dp(ctx, 22f)).apply { marginEnd = Ui.dp(ctx, 16f) }
            background = Ui.roundRectStroke(Color.TRANSPARENT, Ui.dp(ctx, 11f).toFloat(), Colors.RED, Ui.dp(ctx, 2f))
        }
        fromRow.addView(fromCircle)
        fromText = Ui.tv(ctx, "", 18f, Colors.GRAY).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        fromRow.addView(fromText)
        val swap = Ui.iconView(ctx, Icons.SWAP_VERTICAL, 24f, Colors.BLUE).apply {
            setPadding(Ui.dp(ctx, 6f), Ui.dp(ctx, 6f), Ui.dp(ctx, 2f), Ui.dp(ctx, 6f))
            contentDescription = ctx.t("Prohodit místa odjezdu a příjezdu", "Swap departure and arrival locations")
            setOnClickListener {
                val tmp = SearchState.from
                SearchState.from = SearchState.to
                SearchState.to = tmp
                refresh()
                onStateChanged?.invoke()
            }
        }
        fromRow.addView(swap)
        fromRow.setOnClickListener { openPicker("from", 1001) }
        addView(fromRow)
        addView(cardDivider())

        // TO
        val toRow = row()
        toCircle = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 22f), Ui.dp(ctx, 22f)).apply { marginEnd = Ui.dp(ctx, 16f) }
            background = Ui.roundRect(Colors.RED, Ui.dp(ctx, 11f).toFloat())
        }
        toRow.addView(toCircle)
        toText = Ui.tv(ctx, "", 18f, Colors.GRAY).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        toRow.addView(toText)
        // invisible spacer to keep text from touching edge
        toRow.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 30f), 1) })
        toRow.setOnClickListener { openPicker("to", 1002) }
        addView(toRow)
        addView(cardDivider())

        // TIME
        val timeRow = row()
        val clock = Ui.iconView(ctx, Icons.CLOCK, 22f, Colors.BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 22f), Ui.dp(ctx, 22f)).apply { marginEnd = Ui.dp(ctx, 16f) }
            gravity = Gravity.CENTER
        }
        timeRow.addView(clock)
        timeText = Ui.tv(ctx, "", 18f, Colors.BLACK).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        timeRow.addView(timeText)
        timeRow.setOnClickListener { showTimePicker() }
        addView(timeRow)

        // ADVANCED
        if (advanced) {
            addView(cardDivider())
            val advRow = row()
            advChevron = Ui.iconView(ctx, Icons.CHEVRON_DOWN, 18f, Colors.BLUE).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 22f), Ui.dp(ctx, 22f)).apply { marginEnd = Ui.dp(ctx, 16f) }
                gravity = Gravity.CENTER
            }
            advRow.addView(advChevron)
            advRow.addView(Ui.tv(ctx, ctx.t("Pokročilé vyhledávání", "Advanced search"), 18f, Colors.BLACK).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            advRow.setOnClickListener {
                advExpanded = !advExpanded
                advContent.visibility = if (advExpanded) VISIBLE else GONE
                advChevron.rotation = if (advExpanded) 180f else 0f
            }
            addView(advRow)
            advContent = LinearLayout(ctx).apply {
                orientation = VERTICAL
                visibility = GONE
                setPadding(Ui.dp(ctx, 54f), 0, Ui.dp(ctx, 16f), Ui.dp(ctx, 4f))
            }
            cbLowFloor = checkBox(ctx.t("Bezbariérové spojení", "Low-floor connection"))
            cbWheelchair = checkBox(ctx.t("Vozíčkáři přístupné", "Wheelchair accessible"))
            cbDirect = checkBox(ctx.t("Jen přímé spojení", "Only direct connections"))
            advContent.addView(cbLowFloor)
            advContent.addView(cbWheelchair)
            advContent.addView(cbDirect)
            val viaRow = LinearLayout(ctx).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 4f))
                isClickable = true
                setOnClickListener { openPicker("via", 1003) }
            }
            viaText = Ui.tv(ctx, ctx.t("Přes (nepovinné)", "Via (optional)"), 15f, Colors.GRAY).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            viaRow.addView(viaText)
            viaClear = Ui.iconView(ctx, Icons.CLOSE, 16f, Colors.GRAY).apply {
                setPadding(Ui.dp(ctx, 6f), Ui.dp(ctx, 6f), Ui.dp(ctx, 2f), Ui.dp(ctx, 6f))
                visibility = View.GONE
                setOnClickListener {
                    SearchState.via = null
                    refresh()
                    onStateChanged?.invoke()
                }
            }
            viaRow.addView(viaClear)
            advContent.addView(viaRow)
            addView(advContent)
        }

        addView(cardDivider())

        // SEARCH BUTTON
        button = LinearLayout(ctx).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 48f)).apply {
                setMargins(Ui.dp(ctx, 16f), Ui.dp(ctx, 8f), Ui.dp(ctx, 16f), Ui.dp(ctx, 4f))
            }
            background = Ui.roundRect(Colors.BUTTON_DISABLED, Ui.dp(ctx, 10f).toFloat())
            isClickable = true
            setOnClickListener { startSearch() }
        }
        buttonIcon = Ui.iconView(ctx, Icons.SEARCH, 20f, Colors.WHITE)
        buttonText = Ui.tv(ctx, ctx.t("Vyhledat spojení", "Search connections"), 18f, Colors.WHITE, Ui.bold(ctx)).apply {
            setPadding(Ui.dp(ctx, 8f), 0, 0, 0)
        }
        button.addView(buttonIcon)
        button.addView(buttonText)
        addView(button)

        refresh()
    }

    var onStateChanged: (() -> Unit)? = null

    private fun row(): LinearLayout = LinearLayout(ctx).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 56f))
        setPadding(Ui.dp(ctx, 16f), 0, Ui.dp(ctx, 16f), 0)
        isClickable = true
        val out = TypedValue()
        if (ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)) {
            setBackgroundResource(out.resourceId)
        }
    }

    private fun cardDivider(): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 1f)).apply {
            setMargins(Ui.dp(ctx, 16f), 0, Ui.dp(ctx, 16f), 0)
        }
        setBackgroundColor(Colors.DIVIDER)
    }

    private fun checkBox(label: String): CheckBox = CheckBox(ctx).apply {
        text = label
        textSize = 15f
        setTextColor(Colors.BLACK)
        typeface = Ui.regular(ctx)
        buttonTintList = ColorStateList.valueOf(Colors.RED)
        setPadding(0, Ui.dp(ctx, 2f), 0, Ui.dp(ctx, 2f))
        setOnCheckedChangeListener { _, checked ->
            if (this@SearchFormView::cbLowFloor.isInitialized && this === cbLowFloor) SearchState.lowFloor = checked
            if (this@SearchFormView::cbWheelchair.isInitialized && this === cbWheelchair) SearchState.wheelchair = checked
            if (this@SearchFormView::cbDirect.isInitialized && this === cbDirect) SearchState.directOnly = checked
        }
    }

    private fun openPicker(mode: String, requestCode: Int) {
        val act = ctx as? Activity ?: return
        val i = Intent(ctx, StopPickerActivity::class.java)
        i.putExtra(StopPickerActivity.EXTRA_MODE, mode)
        i.putExtra(
            StopPickerActivity.EXTRA_TITLE,
            when (mode) {
                "from" -> ctx.t("Odkud", "From")
                "to" -> ctx.t("Kam", "To")
                else -> ctx.t("Přes", "Via")
            }
        )
        act.startActivityForResult(i, requestCode)
    }

    private fun showTimePicker() {
        val act = ctx as? Activity ?: return
        val initialMillis = if (SearchState.timeMode == 0) System.currentTimeMillis() else SearchState.timeMillis
        DateTimeWheelSheet.show(act, SearchState.timeMode, initialMillis) { mode, millis ->
            SearchState.timeMode = mode
            SearchState.timeMillis = millis
            refresh()
            onStateChanged?.invoke()
        }
    }

    private fun startSearch() {
        val from = SearchState.from ?: return
        val to = SearchState.to ?: return
        val i = Intent(ctx, ConnectionResultsActivity::class.java)
        i.putExtra(ConnectionResultsActivity.EXTRA_FROM, from.name)
        i.putExtra(ConnectionResultsActivity.EXTRA_TO, to.name)
        i.putExtra(ConnectionResultsActivity.EXTRA_TIME_MODE, SearchState.timeMode)
        i.putExtra(ConnectionResultsActivity.EXTRA_TIME_MILLIS, SearchState.timeMillis)
        i.putExtra(ConnectionResultsActivity.EXTRA_LOW_FLOOR, if (advanced) SearchState.lowFloor else false)
        i.putExtra(ConnectionResultsActivity.EXTRA_WHEELCHAIR, if (advanced) SearchState.wheelchair else false)
        i.putExtra(ConnectionResultsActivity.EXTRA_DIRECT_ONLY, if (advanced) SearchState.directOnly else false)
        i.putExtra(ConnectionResultsActivity.EXTRA_VIA, if (advanced) SearchState.via?.name ?: "" else "")
        ctx.startActivity(i)
    }

    fun refresh() {
        val from = SearchState.from
        val to = SearchState.to
        fromText.text = from?.name ?: ctx.t("Odkud", "From")
        fromText.setTextColor(if (from == null) Colors.LIGHT_GRAY else Colors.BLACK)
        fromText.typeface = if (from == null) Ui.regular(ctx) else Ui.medium(ctx)
        toText.text = to?.name ?: ctx.t("Kam", "To")
        toText.setTextColor(if (to == null) Colors.LIGHT_GRAY else Colors.BLACK)
        toText.typeface = if (to == null) Ui.regular(ctx) else Ui.medium(ctx)

        timeText.text = when (SearchState.timeMode) {
            1 -> ctx.t("Odjezd v %s", "Departure at %s").format(fmtTimeOfDay(SearchState.timeMillis))
            2 -> ctx.t("Příjezd v %s", "Arrival at %s").format(fmtTimeOfDay(SearchState.timeMillis))
            else -> ctx.t("Odjezd nyní", "Departing now")
        }

        if (advanced) {
            if (this::cbLowFloor.isInitialized) {
                cbLowFloor.isChecked = SearchState.lowFloor
                cbWheelchair.isChecked = SearchState.wheelchair
                cbDirect.isChecked = SearchState.directOnly
                val via = SearchState.via
                viaText.text = if (via != null) ctx.t("Přes: %s", "Via: %s").format(via.name) else ctx.t("Přes (nepovinné)", "Via (optional)")
                viaText.setTextColor(if (via != null) Colors.BLACK else Colors.GRAY)
                viaText.typeface = if (via != null) Ui.medium(ctx) else Ui.regular(ctx)
                viaClear.visibility = if (via != null) View.VISIBLE else View.GONE
            }
        }

        val enabled = from != null && to != null
        button.background = Ui.roundRect(if (enabled) Colors.RED else Colors.BUTTON_DISABLED, Ui.dp(ctx, 10f).toFloat())
        button.isEnabled = enabled
    }

    private fun fmtTimeOfDay(millis: Long): String {
        if (millis <= 0) return "--:--"
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        return String.format("%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }
}
