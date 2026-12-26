package cz.dpmb.nativeapp

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

object DateTimeWheelSheet {

    fun show(activity: Activity, initialMode: Int, initialMillis: Long, onDone: (Int, Long) -> Unit) {
        val ctx = activity
        val now = System.currentTimeMillis()
        val millis = if (initialMillis > 0L) initialMillis else now
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val initDateTime = Instant.ofEpochMilli(millis).atZone(zone)
        val initDate = initDateTime.toLocalDate()
        val dayOffset = ChronoUnit.DAYS.between(today, initDate).coerceIn(0L, 30L).toInt()

        val locale = if (App.lang == "cs") Locale.forLanguageTag("cs-CZ") else Locale.US
        val dateFmt = DateTimeFormatter.ofPattern(if (App.lang == "cs") "EEE, d. M." else "EEE, MMM d", locale)
        val dateLabels = (0..30).map { i ->
            val d = today.plusDays(i.toLong())
            if (i == 0) ctx.t("Dnes", "Today") else d.format(dateFmt)
        }
        val hourLabels = (0..23).map { String.format(Locale.US, "%02d", it) }
        val minLabels = (0..59).map { String.format(Locale.US, "%02d", it) }

        val itemH = Ui.dp(ctx, 44f)
        val sheet = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(Colors.WHITE)
                val r = Ui.dp(ctx, 18f).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            setPadding(0, 0, 0, Ui.dp(ctx, 24f))
        }

        var arrivalSelected = initialMode == 2

        // Header
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 58f))
            setPadding(Ui.dp(ctx, 16f), 0, Ui.dp(ctx, 16f), 0)
        }
        val cancel = Ui.tv(ctx, ctx.t("Zrušit", "Cancel"), 17f, Colors.GRAY, Ui.regular(ctx)).apply {
            setPadding(Ui.dp(ctx, 4f), Ui.dp(ctx, 10f), Ui.dp(ctx, 4f), Ui.dp(ctx, 10f))
        }
        header.addView(cancel)

        val segmentedWrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val segmented = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.roundRectStroke(Color.TRANSPARENT, Ui.dp(ctx, 18f).toFloat(), Color.parseColor("#CFCFCF"), Ui.dp(ctx, 1f))
            setPadding(Ui.dp(ctx, 2f), Ui.dp(ctx, 2f), Ui.dp(ctx, 2f), Ui.dp(ctx, 2f))
        }
        val segDeparture = Ui.tv(ctx, ctx.t("Odjezd", "Departure"), 15f, Colors.BLACK, Ui.semibold(ctx)).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 18f), Ui.dp(ctx, 7f), Ui.dp(ctx, 18f), Ui.dp(ctx, 7f))
        }
        val segArrival = Ui.tv(ctx, ctx.t("Příjezd", "Arrival"), 15f, Colors.BLACK, Ui.semibold(ctx)).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 18f), Ui.dp(ctx, 7f), Ui.dp(ctx, 18f), Ui.dp(ctx, 7f))
        }
        segmented.addView(segDeparture)
        segmented.addView(segArrival)
        segmentedWrap.addView(segmented)
        header.addView(segmentedWrap)

        val done = Ui.tv(ctx, ctx.t("Hotovo", "Done"), 17f, Colors.BLUE, Ui.bold(ctx)).apply {
            setPadding(Ui.dp(ctx, 4f), Ui.dp(ctx, 10f), Ui.dp(ctx, 4f), Ui.dp(ctx, 10f))
        }
        header.addView(done)
        sheet.addView(header)

        fun updateSegments() {
            val radius = Ui.dp(ctx, 16f).toFloat()
            if (arrivalSelected) {
                segDeparture.setBackgroundColor(Color.TRANSPARENT)
                segDeparture.setTextColor(Colors.BLACK)
                segArrival.background = Ui.roundRect(Colors.BLUE, radius)
                segArrival.setTextColor(Colors.WHITE)
            } else {
                segArrival.setBackgroundColor(Color.TRANSPARENT)
                segArrival.setTextColor(Colors.BLACK)
                segDeparture.background = Ui.roundRect(Colors.BLUE, radius)
                segDeparture.setTextColor(Colors.WHITE)
            }
        }
        updateSegments()

        // Wheel area
        val wheelArea = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, itemH * 5)
        }
        val highlight = View(ctx).apply {
            background = Ui.roundRect(Color.parseColor("#EFEFEF"), Ui.dp(ctx, 10f).toFloat())
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, itemH, Gravity.CENTER).apply {
                setMargins(Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 14f), 0)
            }
        }
        wheelArea.addView(highlight)
        val columns = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val dateWheel = WheelColumn(ctx, dateLabels, dayOffset, itemH) {}
        val hourWheel = WheelColumn(ctx, hourLabels, initDateTime.hour, itemH) {}
        val minWheel = WheelColumn(ctx, minLabels, initDateTime.minute, itemH) {}
        columns.addView(dateWheel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.9f))
        columns.addView(hourWheel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        columns.addView(minWheel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        wheelArea.addView(columns)
        sheet.addView(wheelArea)

        val dialog = Dialog(ctx)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setContentView(sheet)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.setCanceledOnTouchOutside(true)

        segDeparture.setOnClickListener {
            arrivalSelected = false
            updateSegments()
        }
        segArrival.setOnClickListener {
            arrivalSelected = true
            updateSegments()
        }
        cancel.setOnClickListener { dialog.dismiss() }
        done.setOnClickListener {
            val date = today.plusDays(dateWheel.selectedIndex.toLong())
            val hour = hourWheel.selectedIndex.coerceIn(0, 23)
            val minute = minWheel.selectedIndex.coerceIn(0, 59)
            val outMillis = date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
            onDone(if (arrivalSelected) 2 else 1, outMillis)
            dialog.dismiss()
        }
        dialog.show()
        sheet.postDelayed({
            dateWheel.scrollToInitial()
            hourWheel.scrollToInitial()
            minWheel.scrollToInitial()
        }, 40)
    }

    private class WheelColumn(
        ctx: Context,
        private val labels: List<String>,
        initialIndex: Int,
        private val itemH: Int,
        private val onChange: () -> Unit
    ) : RecyclerView(ctx) {

        private val initialTarget: Int = initialIndex.coerceIn(0, labels.lastIndex)
        var selectedIndex: Int = initialTarget
            private set
        private var initialApplied = false

        private val wheelAdapter = WheelAdapter()

        init {
            layoutManager = LinearLayoutManager(ctx)
            adapter = wheelAdapter
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            setPadding(0, itemH * 2, 0, itemH * 2)
            setBackgroundColor(Color.TRANSPARENT)
            LinearSnapHelper().attachToRecyclerView(this)
            addOnScrollListener(object : OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    updateSelection()
                }

                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == SCROLL_STATE_IDLE) {
                        updateSelection()
                    }
                }
            })
        }

        fun scrollToInitial() {
            initialApplied = true
            selectedIndex = initialTarget
            (layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(initialTarget, 0)
            applyStyles()
        }

        private fun updateSelection() {
            if (!initialApplied || childCount == 0) return
            val cy = height / 2f
            var bestPos = -1
            var bestDist = Float.MAX_VALUE
            for (i in 0 until childCount) {
                val ch = getChildAt(i)
                val d = abs((ch.top + ch.bottom) / 2f - cy)
                if (d < bestDist) {
                    bestDist = d
                    bestPos = getChildAdapterPosition(ch)
                }
            }
            if (bestPos in labels.indices && bestPos != selectedIndex) {
                selectedIndex = bestPos
                applyStyles()
                onChange()
            }
        }

        fun applyStyles() {
            for (i in 0 until childCount) {
                val ch = getChildAt(i)
                val pos = getChildAdapterPosition(ch)
                style(ch as? TextView, pos == selectedIndex)
            }
        }

        private fun style(tv: TextView?, selected: Boolean) {
            if (tv == null) return
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (selected) 21f else 16f)
            tv.setTextColor(if (selected) Colors.BLACK else Color.parseColor("#A6A6A6"))
            tv.typeface = if (selected) Ui.regular(context) else Ui.regular(context)
        }

        private inner class WheelAdapter : RecyclerView.Adapter<WheelAdapter.VH>() {
            inner class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
                val tv = TextView(parent.context).apply {
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, itemH)
                    setTextColor(Color.parseColor("#A6A6A6"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    typeface = Ui.regular(parent.context)
                }
                return VH(tv)
            }

            override fun onBindViewHolder(holder: VH, position: Int) {
                holder.tv.text = labels[position]
                style(holder.tv, position == selectedIndex)
            }

            override fun getItemCount(): Int = labels.size
        }
    }
}
