package cz.dpmb.nativeapp

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

class ConnectionResultsActivity : AppCompatActivity() {

    data class ConnItem(var conn: Connection, var raw: JSONObject) {
        val altCache = HashMap<Int, MutableList<PartOption>>()
        val altIndex = HashMap<Int, Int>()
        val altLoading = HashSet<Int>()
        val pendingDir = HashMap<Int, Int>()
    }

    private val items = mutableListOf<ConnItem>()
    private lateinit var adapter: ResultsAdapter
    private lateinit var recycler: RecyclerView
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var progress: ProgressBar
    private lateinit var noResultView: LinearLayout
    private lateinit var noResultTitle: TextView
    private lateinit var noResultBody: TextView
    private lateinit var noResultButton: TextView
    private lateinit var dayBanner: TextView
    private var downX = 0f
    private var downY = 0f
    private var downRawY = 0f
    private var suppressNextSwipe = false

    private var from = ""
    private var to = ""
    private var timeMode = 0
    private var timeMillis = 0L
    private var lowFloor = false
    private var wheelchair = false
    private var directOnly = false
    private var via = ""
    private var handle = 0L
    private var allowNext = false
    private var allowPrevious = false
    private var loading = false
    private var initialQuery: JSONObject? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)
        from = intent.getStringExtra(EXTRA_FROM) ?: ""
        to = intent.getStringExtra(EXTRA_TO) ?: ""
        timeMode = intent.getIntExtra(EXTRA_TIME_MODE, 0)
        timeMillis = intent.getLongExtra(EXTRA_TIME_MILLIS, 0L)
        lowFloor = intent.getBooleanExtra(EXTRA_LOW_FLOOR, false)
        wheelchair = intent.getBooleanExtra(EXTRA_WHEELCHAIR, false)
        directOnly = intent.getBooleanExtra(EXTRA_DIRECT_ONLY, false)
        via = intent.getStringExtra(EXTRA_VIA) ?: ""

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@ConnectionResultsActivity, 56f))
            setPadding(Ui.dp(this@ConnectionResultsActivity, 4f), 0, Ui.dp(this@ConnectionResultsActivity, 12f), 0)
        }
        bar.addView(Ui.iconView(this, Icons.CHEVRON_LEFT, 24f, Colors.BLUE).apply {
            setPadding(Ui.dp(this@ConnectionResultsActivity, 12f), Ui.dp(this@ConnectionResultsActivity, 10f), Ui.dp(this@ConnectionResultsActivity, 12f), Ui.dp(this@ConnectionResultsActivity, 10f))
            isClickable = true
            setOnClickListener { finish() }
        })
        bar.addView(Ui.tv(this, t("Nalezené spojení", "Connections found"), 24f, Colors.BLACK, Ui.bold(this)).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        root.addView(bar)

        dayBanner = Ui.tv(this, t("Zítřejší spoje", "Tomorrow's connections"), 14f, Colors.GRAY, Ui.medium(this)).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@ConnectionResultsActivity, 2f), 0, Ui.dp(this@ConnectionResultsActivity, 6f))
            visibility = View.GONE
        }
        root.addView(dayBanner)

        val frame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        swipe = SwipeRefreshLayout(this).apply {
            setColorSchemeColors(Colors.RED)
            setOnRefreshListener {
                if (loading) {
                    swipe.isRefreshing = false
                } else if (items.isNotEmpty() && allowPrevious) {
                    loadMore(true)
                } else {
                    loadInitial()
                }
            }
        }
        recycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@ConnectionResultsActivity)
            clipToPadding = false
            setPadding(0, Ui.dp(this@ConnectionResultsActivity, 4f), 0, Ui.dp(this@ConnectionResultsActivity, 20f))
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        adapter = ResultsAdapter()
        recycler.adapter = adapter
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || loading || !allowNext) return
                val lm = rv.layoutManager as? LinearLayoutManager ?: return
                val last = lm.findLastVisibleItemPosition()
                if (last >= adapter.itemCount - 2) {
                    loadMore(false)
                }
            }
        })
        swipe.addView(recycler)
        frame.addView(swipe, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        progress = ProgressBar(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER }
            visibility = View.GONE
        }
        frame.addView(progress)

        noResultView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(Colors.WHITE, Ui.dp(this@ConnectionResultsActivity, 16f).toFloat())
            elevation = Ui.dp(this@ConnectionResultsActivity, 4f).toFloat()
            setPadding(Ui.dp(this@ConnectionResultsActivity, 24f), Ui.dp(this@ConnectionResultsActivity, 24f), Ui.dp(this@ConnectionResultsActivity, 24f), Ui.dp(this@ConnectionResultsActivity, 20f))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER
                setMargins(Ui.dp(this@ConnectionResultsActivity, 20f), 0, Ui.dp(this@ConnectionResultsActivity, 20f), 0)
            }
        }
        noResultTitle = Ui.tv(this, "", 20f, Colors.BLACK, Ui.bold(this)).apply {
            gravity = Gravity.CENTER
        }
        noResultBody = Ui.tv(this, "", 15f, Colors.GRAY, Ui.regular(this)).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(this@ConnectionResultsActivity, 10f), 0, Ui.dp(this@ConnectionResultsActivity, 18f))
            setLineSpacing(0f, 1.15f)
        }
        noResultButton = Ui.tv(this, "", 17f, Colors.WHITE, Ui.bold(this)).apply {
            gravity = Gravity.CENTER
            background = Ui.roundRect(Colors.RED, Ui.dp(this@ConnectionResultsActivity, 10f).toFloat())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@ConnectionResultsActivity, 48f))
            isClickable = true
        }
        noResultView.addView(noResultTitle)
        noResultView.addView(noResultBody)
        noResultView.addView(noResultButton)
        frame.addView(noResultView)
        root.addView(frame)

        setContentView(root)
        Ui.applyInsets(root)
        loadInitial()
    }

    private fun requestDateTime(): String {
        val odt = if (timeMode == 0 || timeMillis <= 0) {
            OffsetDateTime.now().withNano(0)
        } else {
            Instant.ofEpochMilli(timeMillis).atZone(ZoneId.systemDefault()).toOffsetDateTime().withNano(0)
        }
        return odt.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
    }

    private fun setLoading(v: Boolean) {
        loading = v
        progress.visibility = if (v && items.isEmpty()) View.VISIBLE else View.GONE
        swipe.isRefreshing = v && items.isNotEmpty()
    }

    private fun loadInitial() {
        if (loading) return
        setLoading(true)
        noResultView.visibility = View.GONE
        dayBanner.visibility = View.GONE
        val body = JSONObject()
            .put("from", from)
            .put("to", to)
            .put("dateTime", requestDateTime())
            .put("lowFloorOnly", lowFloor)
            .put("wheelchairAccessibleOnly", wheelchair)
            .put("maxCount", 10)
            .put("maxTransfers", if (directOnly) 0 else JSONObject.NULL)
            .put("via", if (via.isNotBlank()) via else JSONObject.NULL)
            .put("returnPath", false)
            .put("isDeparture", timeMode != 2)
        initialQuery = body
        searchInitial(body, retriedTomorrow = false)
    }

    private fun searchInitial(body: JSONObject, retriedTomorrow: Boolean) {
        Api.bg({ Api.searchConnections(body) }, { res ->
            if (isFinishing || isDestroyed) return@bg
            val json = res.getOrNull()
            if (json == null) {
                setLoading(false)
                dayBanner.visibility = View.GONE
                if (items.isEmpty()) showNoResult(
                    t("Hledání spojů selhalo", "Connection search failed"),
                    t("Zkontrolujte připojení k internetu a zkuste to znovu.", "Check your internet connection and try again."),
                    t("Zkusit znovu", "Retry")
                ) else Ui.toast(this, t("Hledání spojů selhalo", "Connection search failed"))
                return@bg
            }
            val arr = json.optJSONArray("connections")
            val count = arr?.length() ?: 0
            if (count == 0 && !retriedTomorrow) {
                try {
                    val odt = OffsetDateTime.parse(body.getString("dateTime"))
                    val retryBody = JSONObject(body.toString())
                    val retryAt = if (body.optBoolean("isDeparture", true)) {
                        odt.toLocalDate().plusDays(1).atStartOfDay(odt.offset).toOffsetDateTime()
                    } else {
                        odt.plusDays(1)
                    }
                    retryBody.put("dateTime", retryAt.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
                    initialQuery = retryBody
                    searchInitial(retryBody, retriedTomorrow = true)
                    return@bg
                } catch (_: Exception) {
                }
            }
            setLoading(false)
            if (count == 0) dayBanner.visibility = View.GONE
            applyResponse(json, "initial")
        })
    }

    private fun loadMore(previous: Boolean) {
        if (loading || items.isEmpty()) return
        setLoading(true)
        val connId = if (previous) items.first().conn.id else items.last().conn.id
        val body = JSONObject()
            .put("connectionId", connId)
            .put("handle", handle)
            .put("listedConnectionCount", items.size)
            .put("maxCount", 10)
            .put("previousConnection", previous)
            .put("returnPath", false)
        Api.bg({ Api.handleConnections(body) }, { res ->
            if (isFinishing || isDestroyed) return@bg
            setLoading(false)
            val json = res.getOrNull()
            if (json == null) {
                Ui.toast(this, t("Načtení dalších spojů se nezdařilo", "Failed to load more connections"))
                return@bg
            }
            val cnt = json.optJSONArray("connections")?.length() ?: 0
            if (cnt == 0) {
                Ui.toast(this, if (previous) t("Žádné dřívější spoje", "No earlier connections") else t("Žádné další spoje", "No later connections"))
                return@bg
            }
            applyResponse(json, if (previous) "prev" else "next")
        })
    }

    private fun applyResponse(json: JSONObject, mode: String) {
        val resp = ConnectionResponse.parse(json)
        handle = resp.handle
        allowNext = resp.allowNext
        allowPrevious = resp.allowPrevious
        val arr = json.optJSONArray("connections")
        val oldById = items.associateBy { it.conn.id }
        val seenIds = HashSet<Long>()
        val list = mutableListOf<ConnItem>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val conn = try {
                    Connection.parse(o)
                } catch (_: Exception) {
                    continue
                }
                if (!seenIds.add(conn.id)) continue
                // Keep an existing item (including any swiped leg alternatives) when the
                // server returns the connection again in a prev/next page.
                val existing = oldById[conn.id]
                if (existing != null) {
                    if (existing.altCache.isEmpty()) {
                        existing.raw = o
                        existing.conn = conn
                    }
                    list.add(existing)
                } else {
                    list.add(ConnItem(conn, o))
                }
            }
        }
        if (list.isEmpty()) {
            if (items.isEmpty()) {
                showNoResult(
                    t("Nenalezeno žádné spojení", "No connection found"),
                    t(
                        "Pro zadané parametry nebylo nalezeno žádné spojení. Zkuste si zkontrolovat zadané parametry.",
                        "No connection matched the entered parameters. Please check them."
                    ),
                    t("Vyhledat znovu", "Search again")
                )
            }
            return
        }
        noResultView.visibility = View.GONE
        val anchorId = when (mode) {
            "next" -> items.lastOrNull()?.conn?.id ?: -1L
            "prev" -> items.firstOrNull()?.conn?.id ?: -1L
            else -> -1L
        }
        items.clear()
        items.addAll(list)
        val firstDep = ConnectionAlternatives.parseIso(items.firstOrNull()?.conn?.departureIso)
        if (firstDep != null && firstDep.toLocalDate().isAfter(LocalDate.now())) {
            dayBanner.visibility = View.VISIBLE
        } else {
            dayBanner.visibility = View.GONE
        }
        adapter.notifyDataSetChanged()
        when (mode) {
            "next" -> {
                val idx = items.indexOfFirst { it.conn.id == anchorId }
                if (idx >= 0) recycler.scrollToPosition(idx)
            }
            "prev" -> {
                val idx = items.indexOfFirst { it.conn.id == anchorId }
                if (idx >= 0) recycler.scrollToPosition(idx)
            }
            else -> recycler.scrollToPosition(0)
        }
    }

    private fun showNoResult(title: String, body: String, button: String) {
        items.clear()
        adapter.notifyDataSetChanged()
        noResultTitle.text = title
        noResultBody.text = body
        noResultButton.text = button
        noResultButton.setOnClickListener {
            noResultView.visibility = View.GONE
            loadInitial()
        }
        noResultView.visibility = View.VISIBLE
    }

    private fun applyPartAlternative(itemIdx: Int, partIdx: Int, option: PartOption) {
        val item = items.getOrNull(itemIdx) ?: return
        try {
            val raw = JSONObject(item.raw.toString())
            val partsArr = raw.optJSONArray("parts") ?: return
            val newParts = JSONArray()
            for (i in 0 until partsArr.length()) {
                if (i == partIdx) newParts.put(JSONObject(option.raw.toString()))
                else newParts.put(partsArr.opt(i) ?: JSONObject())
            }
            raw.put("parts", newParts)
            // recompute connection-level times from parts
            val firstPart = newParts.optJSONObject(0)
            val lastPart = newParts.optJSONObject(newParts.length() - 1)
            if (firstPart != null) {
                raw.put("departureDateTime", firstPart.optString("departureDateTime"))
                raw.put("departureTime", firstPart.optString("departureTime"))
            }
            if (lastPart != null) {
                raw.put("arrivalDateTime", lastPart.optString("arrivalDateTime"))
                raw.put("arrivalTime", lastPart.optString("arrivalTime"))
            }
            val dep = ConnectionAlternatives.parseIso(raw.optString("departureDateTime"))
            val arr = ConnectionAlternatives.parseIso(raw.optString("arrivalDateTime"))
            if (dep != null && arr != null) {
                val mins = java.time.Duration.between(dep, arr).toMinutes().coerceAtLeast(0)
                val h = mins / 60
                val m = mins % 60
                raw.put(
                    "timeLength",
                    if (h > 0) t("%d h %d min", "%d h %d min").format(h, m) else t("%d min", "%d min").format(m)
                )
            }
            var totalKm = 0.0
            var anyKm = false
            for (i in 0 until newParts.length()) {
                val part = newParts.optJSONObject(i) ?: continue
                val dist = part.optString("distance")
                val num = Regex("([0-9]+(?:[.,][0-9]+)?)").find(dist)?.groupValues?.getOrNull(1)
                    ?.replace(',', '.')?.toDoubleOrNull()
                if (num != null) {
                    totalKm += num
                    anyKm = true
                }
            }
            if (anyKm) {
                val kmText = if (totalKm % 1.0 == 0.0) totalKm.toLong().toString() else String.format(java.util.Locale.US, "%.1f", totalKm)
                raw.put("distance", t("%s km", "%s km").format(kmText))
            }
            item.raw = raw
            item.conn = Connection.parse(raw)
            val pos = items.indexOf(item)
            if (pos >= 0) adapter.notifyItemChanged(pos)
        } catch (_: Exception) {
        }
    }

    private fun requestPartMove(itemIdx: Int, partIdx: Int, dir: Int) {
        val item = items.getOrNull(itemIdx) ?: return
        val cache = item.altCache[partIdx]
        if (cache == null) {
            item.pendingDir[partIdx] = dir
            if (!item.altLoading.contains(partIdx)) {
                loadItemAlternatives(itemIdx, partIdx)
            }
            return
        }
        moveItemAlt(itemIdx, partIdx, dir)
    }

    private fun moveItemAlt(itemIdx: Int, partIdx: Int, dir: Int) {
        val item = items.getOrNull(itemIdx) ?: return
        val cache = item.altCache[partIdx] ?: return
        val cur = item.altIndex[partIdx] ?: return
        val next = cur + dir
        if (next !in cache.indices) {
            item.pendingDir[partIdx] = dir
            if (!item.altLoading.contains(partIdx)) {
                loadMoreItemAlternatives(itemIdx, partIdx, dir)
            }
            return
        }
        item.altIndex[partIdx] = next
        applyPartAlternative(itemIdx, partIdx, cache[next])
    }

    private fun itemPartBounds(itemIdx: Int, partIdx: Int): Pair<OffsetDateTime?, OffsetDateTime?> {
        val item = items.getOrNull(itemIdx) ?: return Pair(null, null)
        val parts = item.conn.parts
        val prevArr = if (partIdx > 0) parts.getOrNull(partIdx - 1)?.let { ConnectionAlternatives.parseIso(it.arrivalIso) } else null
        val nextDep = if (partIdx < parts.size - 1) parts.getOrNull(partIdx + 1)?.let { ConnectionAlternatives.parseIso(it.departureIso) } else null
        return Pair(prevArr, nextDep)
    }

    private fun loadItemAlternatives(itemIdx: Int, partIdx: Int) {
        val item = items.getOrNull(itemIdx) ?: return
        val part = item.conn.parts.getOrNull(partIdx) ?: return
        if (!item.altLoading.add(partIdx)) return
        val currentRaw = item.raw.optJSONArray("parts")?.optJSONObject(partIdx)
        val current = PartOption(part, currentRaw?.let { JSONObject(it.toString()) } ?: JSONObject())
        val dep = ConnectionAlternatives.parseIso(part.departureIso)
        val start = dep?.minusMinutes(90) ?: OffsetDateTime.now()
        val (prevArr, nextDep) = itemPartBounds(itemIdx, partIdx)
        Api.bg({ ConnectionAlternatives.searchWithNextDayFallback(part.fromStopName, part.toStopName, start, 25) }, { res ->
            if (isFinishing || isDestroyed) return@bg
            item.altLoading.remove(partIdx)
            val options = res.getOrNull() ?: mutableListOf()
            val finalList = ConnectionAlternatives.buildFinalList(options, current, prevArr, nextDep)
            item.altCache[partIdx] = finalList
            val ck = ConnectionAlternatives.partKey(part)
            val idx = finalList.indexOfFirst { ConnectionAlternatives.partKey(it.part) == ck }.coerceAtLeast(0)
            item.altIndex[partIdx] = idx
            val pending = item.pendingDir.remove(partIdx)
            if (pending != null && pending != 0) {
                val target = idx + pending
                if (target in finalList.indices) {
                    item.altIndex[partIdx] = target
                    applyPartAlternative(itemIdx, partIdx, finalList[target])
                } else {
                    Ui.toast(this, if (pending > 0) t("Žádný další spoj", "No later departure") else t("Žádný předchozí spoj", "No earlier departure"))
                }
            }
        })
    }

    private fun loadMoreItemAlternatives(itemIdx: Int, partIdx: Int, dir: Int) {
        val item = items.getOrNull(itemIdx) ?: return
        val part = item.conn.parts.getOrNull(partIdx) ?: return
        val cache = item.altCache[partIdx] ?: return
        if (!item.altLoading.add(partIdx)) return
        val anchorIso = if (dir > 0) cache.lastOrNull()?.part?.departureIso else cache.firstOrNull()?.part?.departureIso
        val anchorDep = ConnectionAlternatives.parseIso(anchorIso)
            ?: ConnectionAlternatives.parseIso(part.departureIso) ?: OffsetDateTime.now()
        val (prevArr, nextDep) = itemPartBounds(itemIdx, partIdx)
        Api.bg({ ConnectionAlternatives.searchBeyond(part.fromStopName, part.toStopName, anchorDep, dir, 25) }, { res ->
            if (isFinishing || isDestroyed) return@bg
            item.altLoading.remove(partIdx)
            val incoming = res.getOrNull() ?: mutableListOf()
            val old = item.altCache[partIdx] ?: return@bg
            val curPart = item.conn.parts.getOrNull(partIdx)
            val currentOpt = curPart?.let { cp ->
                val rawPart = item.raw.optJSONArray("parts")?.optJSONObject(partIdx)
                PartOption(cp, rawPart?.let { JSONObject(it.toString()) } ?: JSONObject())
            }
            val ck = curPart?.let { ConnectionAlternatives.partKey(it) }
            val merged = old.toMutableList()
            for (opt in incoming) {
                if (merged.none { ConnectionAlternatives.partKey(it.part) == ConnectionAlternatives.partKey(opt.part) }) {
                    merged.add(opt)
                }
            }
            val finalList = if (currentOpt != null)
                ConnectionAlternatives.buildFinalList(merged, currentOpt, prevArr, nextDep)
            else merged
            val grew = finalList.size > old.size ||
                finalList.any { opt -> old.none { ConnectionAlternatives.partKey(it.part) == ConnectionAlternatives.partKey(opt.part) } }
            item.altCache[partIdx] = finalList
            val idx = finalList.indexOfFirst { ConnectionAlternatives.partKey(it.part) == ck }.coerceAtLeast(0)
            item.altIndex[partIdx] = idx
            val pending = item.pendingDir.remove(partIdx) ?: dir
            if (pending != 0) {
                val target = idx + pending
                if (target in finalList.indices) {
                    item.altIndex[partIdx] = target
                    applyPartAlternative(itemIdx, partIdx, finalList[target])
                } else if (!grew) {
                    Ui.toast(this, if (pending > 0) t("Žádný další spoj", "No later departure") else t("Žádný předchozí spoj", "No earlier departure"))
                }
            }
        })
    }

    private fun findSwipeTarget(rawY: Float): Pair<Int, Int>? {
        for (ci in 0 until recycler.childCount) {
            val child = recycler.getChildAt(ci)
            val loc = IntArray(2)
            child.getLocationOnScreen(loc)
            if (rawY < loc[1] || rawY > loc[1] + child.height) continue
            val vh = recycler.getChildViewHolder(child)
            if (vh !is ResultsAdapter.CardVH) continue
            val itemIdx = vh.itemIndex
            if (itemIdx !in items.indices) continue
            for ((pi, pv) in vh.partViews.withIndex()) {
                val pl = IntArray(2)
                pv.getLocationOnScreen(pl)
                if (rawY >= pl[1] && rawY <= pl[1] + pv.height) return Pair(itemIdx, pi)
            }
        }
        return null
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                downRawY = ev.rawY
                suppressNextSwipe = false
            }
            MotionEvent.ACTION_UP -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                val threshold = Ui.dp(this, 72f).toFloat()
                if (abs(dx) > threshold && abs(dx) > abs(dy) * 1.4f) {
                    val target = findSwipeTarget(downRawY)
                    if (target != null) {
                        suppressNextSwipe = true
                        requestPartMove(target.first, target.second, if (dx < 0f) +1 else -1)
                        return true
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun openDetail(position: Int) {
        val item = items.getOrNull(position) ?: return
        val itemsArr = JSONArray()
        for (it in items) itemsArr.put(it.raw)
        val i = Intent(this, ConnectionDetailActivity::class.java)
        i.putExtra(ConnectionDetailActivity.EXTRA_CONNECTION_JSON, item.raw.toString())
        i.putExtra(ConnectionDetailActivity.EXTRA_ITEMS_JSON, itemsArr.toString())
        i.putExtra(ConnectionDetailActivity.EXTRA_INDEX, position)
        i.putExtra(ConnectionDetailActivity.EXTRA_QUERY_JSON, initialQuery?.toString() ?: "")
        i.putExtra(ConnectionDetailActivity.EXTRA_HANDLE, handle)
        i.putExtra(ConnectionDetailActivity.EXTRA_ALLOW_NEXT, allowNext)
        i.putExtra(ConnectionDetailActivity.EXTRA_ALLOW_PREV, allowPrevious)
        startActivity(i)
    }

    private fun stopTitle(name: String, platform: String): CharSequence {
        if (platform.isBlank()) return name
        val sb = SpannableStringBuilder(name)
        sb.append(" ")
        val start = sb.length
        sb.append(platform)
        sb.setSpan(ForegroundColorSpan(Colors.GRAY), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(RelativeSizeSpan(0.82f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    private fun addTimelineRows(card: LinearLayout, ctx: android.content.Context, p: Part) {
        val route = p.route
        if (route.isEmpty()) return
        val from = minOf(p.routeFromIndex, p.routeToIndex).coerceIn(0, route.size - 1)
        val to = maxOf(p.routeFromIndex, p.routeToIndex).coerceIn(0, route.size - 1)
        val fromStop = route[from]
        val toStop = route[to]
        val color = Ui.lineColor(ctx, p.lineName).first
        val rowH = Ui.dp(ctx, 46f)
        val interH = Ui.dp(ctx, 26f)
        val timeW = Ui.dp(ctx, 64f)

        val fromRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH)
        }
        fromRow.addView(ConnectionUi.TimelineColumn(ctx, color, topDot = true, bottomDot = false).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 24f), rowH)
        })
        fromRow.addView(Ui.tv(ctx, fromStop.departureTime.ifBlank { fromStop.arrivalTime }, 19f, Colors.BLACK, Ui.medium(ctx)).apply {
            layoutParams = LinearLayout.LayoutParams(timeW, ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        fromRow.addView(Ui.tv(ctx, stopTitle(fromStop.stopName, fromStop.platform), 19f, Colors.BLACK, Ui.semibold(ctx)).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
        if (fromStop.zone > 0) {
            fromRow.addView(Ui.tv(ctx, fromStop.zone.toString(), 15f, Colors.GRAY).apply {
                setPadding(Ui.dp(ctx, 8f), 0, 0, 0)
            })
        }
        card.addView(fromRow)

        val intermediates = (to - from - 1).coerceAtLeast(0)
        if (intermediates > 0) {
            val interRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, interH)
            }
            interRow.addView(ConnectionUi.TimelineColumn(ctx, color, topDot = false, bottomDot = false).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 24f), interH)
            })
            val label = if (intermediates == 1) t("1 mezizastávka", "1 intermediate stop")
            else t("%d mezizastávky", "%d intermediate stops").format(intermediates)
            interRow.addView(Ui.tv(ctx, label, 14f, Colors.GRAY, Ui.regular(ctx)).apply {
                typeface = Typeface.create(Ui.regular(ctx), Typeface.ITALIC)
            })
            card.addView(interRow)
        }

        val toRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH)
        }
        toRow.addView(ConnectionUi.TimelineColumn(ctx, color, topDot = false, bottomDot = true).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 24f), rowH)
        })
        toRow.addView(Ui.tv(ctx, toStop.arrivalTime.ifBlank { toStop.departureTime }, 19f, Colors.BLACK, Ui.medium(ctx)).apply {
            layoutParams = LinearLayout.LayoutParams(timeW, ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        toRow.addView(Ui.tv(ctx, stopTitle(toStop.stopName, toStop.platform), 19f, Colors.BLACK, Ui.semibold(ctx)).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
        if (toStop.zone > 0) {
            toRow.addView(Ui.tv(ctx, toStop.zone.toString(), 15f, Colors.GRAY).apply {
                setPadding(Ui.dp(ctx, 8f), 0, 0, 0)
            })
        }
        card.addView(toRow)

        val (stText, stColor) = ConnectionUi.onTimeOrDelay(ctx, p.delay)
        val statusRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(ctx, 2f)
                bottomMargin = Ui.dp(ctx, 4f)
            }
        }
        statusRow.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 24f), 1) })
        statusRow.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(timeW, 1) })
        statusRow.addView(Ui.tv(ctx, stText, 14f, stColor, Ui.semibold(ctx)))
        card.addView(statusRow)
    }

    private inner class ResultsAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private val TYPE_EARLIER = 0
        private val TYPE_CARD = 1

        private fun hasEarlierRow(): Boolean = false

        override fun getItemCount(): Int = items.size + if (hasEarlierRow()) 1 else 0

        override fun getItemViewType(position: Int): Int =
            if (hasEarlierRow() && position == 0) TYPE_EARLIER else TYPE_CARD

        inner class EarlierVH(v: View) : RecyclerView.ViewHolder(v)
        inner class CardVH(v: View) : RecyclerView.ViewHolder(v) {
            val card: LinearLayout = v as LinearLayout
            var itemIndex: Int = -1
            val partViews = mutableListOf<View>()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val ctx = parent.context
            if (viewType == TYPE_EARLIER) {
                val tv = Ui.tv(ctx, ctx.t("Dřívější spoje", "Earlier connections"), 15f, Colors.BLUE, Ui.semibold(ctx)).apply {
                    gravity = Gravity.CENTER
                    layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 44f))
                    isClickable = true
                }
                return EarlierVH(tv)
            }
            val card = Ui.card(ctx, 16f, 2f).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(Ui.dp(ctx, 12f), Ui.dp(ctx, 4f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
                }
                setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 14f), Ui.dp(ctx, 16f), Ui.dp(ctx, 14f))
                isClickable = true
                val out = android.util.TypedValue()
                if (ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)) {
                    foreground = ContextCompat.getDrawable(ctx, out.resourceId)
                }
            }
            return CardVH(card)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val ctx = holder.itemView.context
            if (holder is EarlierVH) {
                holder.itemView.setOnClickListener { loadMore(true) }
                return
            }
            val vh = holder as CardVH
            val card = vh.card
            val idx = if (hasEarlierRow()) position - 1 else position
            val item = items.getOrNull(idx) ?: return
            val c = item.conn
            vh.itemIndex = idx
            vh.partViews.clear()
            card.removeAllViews()

            val header = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            header.addView(Ui.tv(ctx, ConnectionUi.countdownText(ctx, c), 15f, ConnectionUi.COLOR_TIME_RED, Ui.bold(ctx)).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            header.addView(Ui.tv(ctx, "${c.timeLength} | ${c.distance}", 15f, Colors.GRAY, Ui.regular(ctx)))
            header.addView(Ui.iconView(ctx, 0, 20f, Colors.BLUE, String(Character.toChars(0xf151))).apply {
                setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 4f), Ui.dp(ctx, 2f), Ui.dp(ctx, 4f))
                isClickable = true
                setOnClickListener { ConnectionMapLauncher.open(this@ConnectionResultsActivity, initialQuery?.toString() ?: "", c.id, item.raw.toString()) }
            })
            card.addView(header)

            card.addView(View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 1f)).apply {
                    topMargin = Ui.dp(ctx, 10f)
                    bottomMargin = Ui.dp(ctx, 8f)
                }
                setBackgroundColor(Colors.DIVIDER)
            })

            for ((pi, p) in c.parts.withIndex()) {
                val partContainer = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                }
                if (pi > 0) partContainer.addView(ConnectionUi.transferRow(ctx, p))
                card.addView(partContainer)
                vh.partViews.add(partContainer)
                val partHeader = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 2f))
                }
                partHeader.addView(ConnectionUi.transitIcon(ctx, p.lineType, Colors.GRAY, 20f).apply {
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 26f), Ui.dp(ctx, 26f)).apply { marginEnd = Ui.dp(ctx, 8f) }
                })
                partHeader.addView(Ui.lineBadge(ctx, p.lineName, 14f).apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = Ui.dp(ctx, 12f)
                    }
                })
                val locRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    isClickable = true
                    setOnClickListener { startActivity(Intent(ctx, VehicleMapActivity::class.java)) }
                }
                locRow.addView(Ui.tv(ctx, t("Poloha", "Location"), 16f, Colors.BLUE, Ui.semibold(ctx)))
                locRow.addView(Ui.iconView(ctx, Icons.CHEVRON_RIGHT, 13f, Colors.BLUE).apply {
                    setPadding(Ui.dp(ctx, 4f), 0, 0, 0)
                })
                partHeader.addView(locRow)
                if (p.isLowFloor) {
                    partHeader.addView(ConnectionUi.lowFloorIcon(ctx).apply {
                        setPadding(Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 4f), 0)
                    })
                }
                ConnectionUi.occupancyBadge(ctx, p.occupancyPercent)?.let {
                    partHeader.addView(it, LinearLayout.LayoutParams(Ui.dp(ctx, 28f), Ui.dp(ctx, 28f)).apply { marginStart = Ui.dp(ctx, 6f) })
                }
                partContainer.addView(partHeader)

                addTimelineRows(partContainer, ctx, p)
            }

            card.setOnClickListener { openDetail(idx) }
        }
    }

    companion object {
        const val EXTRA_FROM = "from"
        const val EXTRA_TO = "to"
        const val EXTRA_TIME_MODE = "time_mode"
        const val EXTRA_TIME_MILLIS = "time_millis"
        const val EXTRA_LOW_FLOOR = "low_floor"
        const val EXTRA_WHEELCHAIR = "wheelchair"
        const val EXTRA_DIRECT_ONLY = "direct_only"
        const val EXTRA_VIA = "via"
    }
}
