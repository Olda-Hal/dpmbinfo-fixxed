package cz.dpmb.nativeapp

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

private const val VEHICLE_LIST_REFRESH_MS = 60_000L
private const val ICON_WHEELCHAIR = 0xf18c

private fun vehicleLineKey(s: String): Int {
    var any = false
    val sb = StringBuilder()
    for (c in s) {
        if (c.isDigit()) {
            sb.append(c)
            any = true
        }
    }
    if (!any) return Int.MAX_VALUE
    return sb.toString().toIntOrNull() ?: Int.MAX_VALUE
}

private val vehicleComparator = Comparator<Vehicle> { a, b ->
    var c = vehicleLineKey(a.lineName).compareTo(vehicleLineKey(b.lineName))
    if (c != 0) return@Comparator c
    c = a.lineName.compareTo(b.lineName, ignoreCase = true)
    if (c != 0) return@Comparator c
    c = vehicleLineKey(a.serviceName).compareTo(vehicleLineKey(b.serviceName))
    if (c != 0) return@Comparator c
    c = a.serviceName.compareTo(b.serviceName, ignoreCase = true)
    if (c != 0) return@Comparator c
    a.id.compareTo(b.id)
}

class VehicleListActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var adapter: VehicleAdapter
    private lateinit var stateContainer: LinearLayout
    private lateinit var stateText: TextView
    private lateinit var retryButton: TextView

    private var allVehicles: List<Vehicle> = emptyList()
    private var query: String = ""
    private var filter = VehicleFilter()
    private var filterIcon: TextView? = null
    private var fetching = false
    private var firstLoad = true

    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            runRefresh()
            handler.postDelayed(this, VEHICLE_LIST_REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)

        val ctx = this
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        setContentView(root)
        Ui.applyInsets(root)

        root.addView(buildTopBar())

        val body = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(body)

        adapter = VehicleAdapter(ctx) { vehicle ->
            VehicleDetailDialog.show(this@VehicleListActivity, vehicle)
        }
        recycler = RecyclerView(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            layoutManager = LinearLayoutManager(ctx)
            this.adapter = this@VehicleListActivity.adapter
            itemAnimator = null
            setBackgroundColor(Colors.WHITE)
        }
        body.addView(recycler)

        stateContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                setMargins(Ui.dp(ctx, 24f), 0, Ui.dp(ctx, 24f), 0)
            }
        }
        stateText = Ui.tv(ctx, "", 15f, Colors.GRAY).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.15f)
        }
        stateContainer.addView(stateText)

        retryButton = TextView(ctx).apply {
            text = t("Zkusit znovu", "Retry")
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Colors.WHITE)
            typeface = Ui.bold(ctx)
            includeFontPadding = false
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 18f), Ui.dp(ctx, 10f), Ui.dp(ctx, 18f), Ui.dp(ctx, 10f))
            background = Ui.roundRect(Colors.BLUE, Ui.dp(ctx, 8f).toFloat())
            isClickable = true
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(ctx, 14f)
            }
            setOnClickListener {
                firstLoad = true
                runRefresh()
            }
        }
        stateContainer.addView(retryButton)
        body.addView(stateContainer)
    }

    private fun buildTopBar(): LinearLayout {
        val ctx = this
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Colors.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(ctx, 48f)
            )
            setPadding(Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 4f), 0)
        }

        val back = Ui.iconView(ctx, Icons.CHEVRON_LEFT, 22f, Colors.BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 44f), Ui.dp(ctx, 44f))
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener { finish() }
        }
        bar.addView(back)

        val title = Ui.tv(
            ctx,
            t("Seznam vozidel", "Vehicle list"),
            20f,
            Colors.BLACK,
            Ui.bold(ctx)
        ).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(ctx, 4f)
                marginEnd = Ui.dp(ctx, 4f)
            }
        }
        bar.addView(title)

        val filterBtn = Ui.iconView(ctx, Icons.LIST_FILTER, 22f, Colors.BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 44f), Ui.dp(ctx, 44f))
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener { showFilterDialog() }
        }
        filterIcon = filterBtn
        bar.addView(filterBtn)

        val search = Ui.iconView(ctx, Icons.SEARCH, 22f, Colors.BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 44f), Ui.dp(ctx, 44f))
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener { showSearchDialog() }
        }
        bar.addView(search)

        return bar
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refreshRunnable)
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun runRefresh() {
        loadVehicles(showLoading = firstLoad)
    }

    private fun loadVehicles(showLoading: Boolean) {
        if (fetching || isFinishing || isDestroyed) return
        fetching = true
        if (showLoading) {
            showState(t("Načítání seznamu vozidel...", "Loading vehicle list..."), false)
        }
        Api.bg({ Vehicle.parse(Api.getVehicles()) }, { res ->
            fetching = false
            if (isFinishing || isDestroyed) return@bg
            res.onSuccess { list ->
                firstLoad = false
                allVehicles = list
                if (list.isEmpty()) {
                    adapter.submit(emptyList())
                    showState(
                        t(
                            "Aktuálně nejsou k dispozici žádná vozidla",
                            "No vehicles currently available"
                        ),
                        false
                    )
                } else {
                    applyFilter()
                }
            }.onFailure {
                firstLoad = false
                if (allVehicles.isEmpty()) {
                    adapter.submit(emptyList())
                    showState(
                        t(
                            "Při načítání seznamu vozidel nastala chyba",
                            "An error occurred while loading vehicle list"
                        ),
                        true
                    )
                }
            }
        })
    }

    private fun showFilterDialog() {
        VehicleFilterDialog.show(this, filter, showSort = true) { newFilter ->
            filter = newFilter
            filterIcon?.setTextColor(if (filter.hasActiveFilters()) Colors.RED else Colors.BLUE)
            applyFilter()
        }
    }

    private fun applyFilter() {
        val q = query.trim().lowercase()
        val base = allVehicles.filter { filter.matches(it) }
        val sorted = VehicleFilter.filterAndSort(base, filter)
        val filtered = if (q.isEmpty()) {
            sorted
        } else {
            sorted.filter { v ->
                v.lineName.lowercase().contains(q) ||
                    v.serviceName.lowercase().contains(q) ||
                    v.finalStopName.lowercase().contains(q) ||
                    v.id.toString().contains(q)
            }
        }
        adapter.submit(filtered)
        if (allVehicles.isNotEmpty()) {
            if (filtered.isEmpty()) {
                val qDigits = query.trim()
                if (qDigits.matches(Regex("\\d+"))) {
                    val wanted = qDigits.toLongOrNull()
                    showState(t("Vůz %s nenalezen.", "Vehicle %s not found.").format(qDigits), false)
                    if (wanted != null) {
                        Api.bg({ Api.getVehicleHistory(wanted) }, { res ->
                            if (isFinishing || isDestroyed) return@bg
                            if (query.trim() != qDigits) return@bg
                            val o = res.getOrNull()
                            val found = o?.optBoolean("wasFound", false) ?: false
                            if (!found) {
                                showState(
                                    t(
                                        "Vůz %s nenalezen. Ještě nikdy nebyl zaznamenán v provozu.",
                                        "Vehicle %s not found. It has never been recorded in service."
                                    ).format(qDigits),
                                    false
                                )
                            } else {
                                showState(t("Vůz %s momentálně není v provozu.", "Vehicle %s is not currently in service.").format(qDigits), false)
                            }
                        })
                    }
                } else {
                    showState(
                        t("Žádná vozidla neodpovídají hledání", "No vehicles match the search"),
                        false
                    )
                }
            } else {
                hideState()
            }
        }
    }

    private fun showState(text: String, showRetry: Boolean) {
        stateText.text = text
        retryButton.visibility = if (showRetry) View.VISIBLE else View.GONE
        stateContainer.visibility = View.VISIBLE
        recycler.visibility = View.GONE
    }

    private fun hideState() {
        stateContainer.visibility = View.GONE
        recycler.visibility = View.VISIBLE
    }

    private fun showSearchDialog() {
        val ctx = this
        val edit = EditText(ctx).apply {
            hint = ctx.t("Zadejte vozidlo nebo kurz", "Enter vehicle or course")
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            setText(query)
            setSelection(text.length)
            typeface = Ui.regular(ctx)
            setTextColor(Colors.BLACK)
            setHintTextColor(Colors.LIGHT_GRAY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = Ui.roundRect(Colors.FIELD_BG, Ui.dp(ctx, 10f).toFloat())
            val ph = Ui.dp(ctx, 14f)
            val pv = Ui.dp(ctx, 11f)
            setPadding(ph, pv, ph, pv)
        }
        val container = FrameLayout(ctx).apply {
            setPadding(Ui.dp(ctx, 8f), Ui.dp(ctx, 4f), Ui.dp(ctx, 8f), 0)
            addView(
                edit,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val previous = query
        val dialog = AlertDialog.Builder(ctx)
            .setTitle(ctx.t("Vyhledávat", "Search"))
            .setView(container)
            .setPositiveButton(ctx.t("OK", "OK")) { d, _ -> d.dismiss() }
            .setNegativeButton(ctx.t("Zrušit", "Cancel")) { d, _ ->
                query = previous
                applyFilter()
                d.dismiss()
            }
            .create()

        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                applyFilter()
            }
        })
        dialog.setOnCancelListener {
            query = previous
            applyFilter()
        }
        dialog.setOnShowListener {
            edit.requestFocus()
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
        dialog.show()
    }
}

private class VehicleAdapter(
    private val ctx: Context,
    private val onClick: (Vehicle) -> Unit
) : RecyclerView.Adapter<VehicleAdapter.VH>() {

    private var items: List<Vehicle> = emptyList()

    fun submit(list: List<Vehicle>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(
        val root: LinearLayout,
        val badgeSlot: LinearLayout,
        val name: TextView,
        val service: TextView,
        val lowFloor: TextView,
        val delay: TextView,
        val number: TextView
    ) : RecyclerView.ViewHolder(root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val c = parent.context

        val outer = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            val attrs = TypedValue()
            if (c.theme.resolveAttribute(android.R.attr.selectableItemBackground, attrs, true)) {
                setBackgroundResource(attrs.resourceId)
            }
        }

        val row = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(c, 60f)
            setPadding(Ui.dp(c, 16f), Ui.dp(c, 8f), Ui.dp(c, 16f), Ui.dp(c, 8f))
        }

        val badgeSlot = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(badgeSlot)

        val column = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(c, 10f)
                marginEnd = Ui.dp(c, 8f)
            }
        }
        val name = Ui.tv(c, "", 16f, Colors.BLACK).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val service = Ui.tv(c, "", 12f, Colors.GRAY).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(c, 2f)
            }
        }
        column.addView(name)
        column.addView(service)
        row.addView(column)

        val lowFloor = Ui.iconView(c, ICON_WHEELCHAIR, 14f, Colors.BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = Ui.dp(c, 8f)
            }
        }
        row.addView(lowFloor)

        val right = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(Ui.dp(c, 96f), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val delay = Ui.tv(c, "", 13f, Colors.GRAY, Ui.semibold(c)).apply {
            gravity = Gravity.END
        }
        val number = Ui.tv(c, "", 11f, Colors.LIGHT_GRAY).apply {
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
                topMargin = Ui.dp(c, 2f)
            }
        }
        right.addView(delay)
        right.addView(number)
        row.addView(right)

        outer.addView(row)
        outer.addView(Ui.divider(c))

        return VH(outer, badgeSlot, name, service, lowFloor, delay, number)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val v = items[position]
        val c = holder.itemView.context

        holder.badgeSlot.removeAllViews()
        holder.badgeSlot.addView(Ui.lineBadge(c, v.lineName, 14f))

        holder.name.text = v.finalStopName.ifBlank { c.t("Neznámá konečná zastávka", "Unknown terminal stop") }
        holder.service.text = c.t("kurz ${v.serviceName.ifBlank { "—" }}", "service ${v.serviceName.ifBlank { "—" }}")
        holder.lowFloor.visibility = if (v.isLowFloor) View.VISIBLE else View.GONE

        val onTime = v.delayMinutes <= 0
        holder.delay.text = if (onTime) {
            c.t("Včas", "On time")
        } else {
            c.t("zpoždění ${v.delayMinutes} min", "delay ${v.delayMinutes} min")
        }
        holder.delay.setTextColor(if (onTime) Colors.GREEN else Colors.RED)
        holder.number.text = v.id.toString()

        holder.root.setOnClickListener { onClick(v) }
    }

    override fun getItemCount(): Int = items.size
}
