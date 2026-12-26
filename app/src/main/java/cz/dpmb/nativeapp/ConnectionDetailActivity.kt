package cz.dpmb.nativeapp

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

class ConnectionDetailActivity : AppCompatActivity() {

    private var rawConnection = ""
    private var connectionObj: JSONObject? = null
    private val parts = mutableListOf<PartOption>()
    private val partsRaw = mutableListOf<JSONObject>()
    private val altCache = HashMap<Int, MutableList<PartOption>>()
    private val altIndex = HashMap<Int, Int>()
    private val altLoading = HashSet<Int>()
    private val pendingDir = HashMap<Int, Int>()
    private val partViews = ArrayList<View>()

    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private var downX = 0f
    private var downY = 0f
    private var downRawY = 0f
    private var suppressNextSwipe = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)
        rawConnection = intent.getStringExtra(EXTRA_CONNECTION_JSON) ?: ""
        if (rawConnection.isBlank()) {
            val itemsJson = intent.getStringExtra(EXTRA_ITEMS_JSON)
            if (!itemsJson.isNullOrBlank()) {
                try {
                    val arr = JSONArray(itemsJson)
                    val idx = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, (arr.length() - 1).coerceAtLeast(0))
                    arr.optJSONObject(idx)?.let { rawConnection = it.toString() }
                } catch (_: Exception) {
                }
            }
        }
        if (rawConnection.isBlank()) {
            finish()
            return
        }
        try {
            val obj = JSONObject(rawConnection)
            connectionObj = obj
            val arr = obj.optJSONArray("parts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val po = arr.optJSONObject(i) ?: continue
                    val tmp = Connection.parse(JSONObject().put("parts", JSONArray().put(po)))
                    val part = tmp.parts.firstOrNull() ?: continue
                    parts.add(PartOption(part, po))
                    partsRaw.add(JSONObject(po.toString()))
                }
            }
        } catch (_: Exception) {
        }
        if (parts.isEmpty()) {
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@ConnectionDetailActivity, 56f))
            setPadding(Ui.dp(this@ConnectionDetailActivity, 4f), 0, Ui.dp(this@ConnectionDetailActivity, 12f), 0)
        }
        bar.addView(Ui.iconView(this, Icons.CHEVRON_LEFT, 24f, Colors.BLUE).apply {
            setPadding(Ui.dp(this@ConnectionDetailActivity, 12f), Ui.dp(this@ConnectionDetailActivity, 10f), Ui.dp(this@ConnectionDetailActivity, 12f), Ui.dp(this@ConnectionDetailActivity, 10f))
            isClickable = true
            setOnClickListener { finish() }
        })
        bar.addView(Ui.tv(this, t("Detail cesty", "Journey detail"), 24f, Colors.BLACK, Ui.bold(this)).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        root.addView(bar)

        scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@ConnectionDetailActivity, 16f), Ui.dp(this@ConnectionDetailActivity, 4f), Ui.dp(this@ConnectionDetailActivity, 16f), Ui.dp(this@ConnectionDetailActivity, 24f))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        Ui.applyInsets(root)
        render()
    }

    private fun parseIso(s: String?): OffsetDateTime? = ConnectionAlternatives.parseIso(s)

    private fun stopTitle(name: String, platform: String): CharSequence {
        if (platform.isBlank()) return name
        val sb = SpannableStringBuilder(name)
        sb.append(" ")
        val start = sb.length
        sb.append(platform)
        sb.setSpan(ForegroundColorSpan(Colors.GRAY), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(RelativeSizeSpan(0.8f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    private fun isUsefulRemark(s: String): Boolean {
        val lower = s.lowercase()
        if (lower.startsWith("dopravní podnik města brna")) return false
        return true
    }

    private fun render(preserveScroll: Boolean = false) {
        val savedY = if (preserveScroll) scroll.scrollY else 0
        val conn = try {
            Connection.parse(connectionObj ?: JSONObject(rawConnection))
        } catch (_: Exception) {
            null
        }
        content.removeAllViews()
        partViews.clear()

        for ((pi, option) in parts.withIndex()) {
            val p = option.part
            val partContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            if (pi > 0) {
                partContainer.addView(ConnectionUi.transferRow(this, p).apply {
                    setPadding(Ui.dp(this@ConnectionDetailActivity, 0f), Ui.dp(this@ConnectionDetailActivity, 12f), 0, Ui.dp(this@ConnectionDetailActivity, 4f))
                })
                partContainer.addView(Ui.divider(this))
            }

            // header: transit icon + badge + Direction <toStop> + occupancy + low floor
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(this@ConnectionDetailActivity, 6f), 0, Ui.dp(this@ConnectionDetailActivity, 6f))
            }
            header.addView(ConnectionUi.transitIcon(this, p.lineType, Colors.GRAY, 20f).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@ConnectionDetailActivity, 28f), Ui.dp(this@ConnectionDetailActivity, 28f)).apply {
                    marginEnd = Ui.dp(this@ConnectionDetailActivity, 10f)
                }
            })
            header.addView(Ui.lineBadge(this, p.lineName, 14f).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@ConnectionDetailActivity, 12f)
                }
            })
            val dirText = SpannableStringBuilder()
            dirText.append(t("Směr ", "Direction "))
            val dirStart = dirText.length
            dirText.append(p.toStopName)
            dirText.setSpan(StyleSpan(android.graphics.Typeface.BOLD), dirStart, dirText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            header.addView(Ui.tv(this, dirText, 16f, Colors.GRAY, Ui.regular(this)).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
            ConnectionUi.occupancyBadge(this, p.occupancyPercent)?.let { badge ->
                header.addView(badge, LinearLayout.LayoutParams(Ui.dp(this@ConnectionDetailActivity, 28f), Ui.dp(this@ConnectionDetailActivity, 28f)).apply {
                    marginStart = Ui.dp(this@ConnectionDetailActivity, 8f)
                })
            }
            if (p.isLowFloor) {
                header.addView(ConnectionUi.lowFloorIcon(this, Colors.GRAY).apply {
                    setPadding(Ui.dp(this@ConnectionDetailActivity, 10f), 0, 0, 0)
                })
            }
            partContainer.addView(header)

            // Alternatives pager row (swipe on this part or arrows)
            val options = altCache[pi]
            val curIdx = altIndex[pi] ?: 0
            val total = options?.size ?: 1
            val altRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@ConnectionDetailActivity, 28f))
            }
            val loadingThis = altLoading.contains(pi)
            val leftArrow = Ui.iconView(this, Icons.CHEVRON_LEFT, 16f, if (options == null || curIdx > 0) Colors.BLUE else Colors.LIGHT_GRAY).apply {
                setPadding(Ui.dp(this@ConnectionDetailActivity, 4f), Ui.dp(this@ConnectionDetailActivity, 6f), Ui.dp(this@ConnectionDetailActivity, 6f), Ui.dp(this@ConnectionDetailActivity, 6f))
                isClickable = true
                setOnClickListener { if (!suppressNextSwipe) requestMove(pi, -1) }
            }
            val rightArrow = Ui.iconView(this, Icons.CHEVRON_RIGHT, 16f, if (options == null || curIdx < total - 1) Colors.BLUE else Colors.LIGHT_GRAY).apply {
                setPadding(Ui.dp(this@ConnectionDetailActivity, 6f), Ui.dp(this@ConnectionDetailActivity, 6f), Ui.dp(this@ConnectionDetailActivity, 4f), Ui.dp(this@ConnectionDetailActivity, 6f))
                isClickable = true
                setOnClickListener { if (!suppressNextSwipe) requestMove(pi, +1) }
            }
            altRow.addView(leftArrow)
            val altText = Ui.tv(
                this,
                if (loadingThis) t("Načítám alternativy…", "Loading alternatives…") else "${curIdx + 1} / $total",
                13f, Colors.GRAY, Ui.regular(this)
            )
            altRow.addView(altText)
            altRow.addView(rightArrow)
            altRow.addView(Ui.tv(this, t("  swipni pro jiný spoj", "  swipe for another departure"), 12f, Colors.LIGHT_GRAY))
            partContainer.addView(altRow)
            partContainer.addView(Ui.divider(this))

            // full route stops list
            val route = p.route
            if (route.isNotEmpty()) {
                val lo = minOf(p.routeFromIndex, p.routeToIndex).coerceIn(0, route.size - 1)
                val hi = maxOf(p.routeFromIndex, p.routeToIndex).coerceIn(0, route.size - 1)
                val color = Ui.lineColor(this, p.lineName).first
                val rowH = Ui.dp(this@ConnectionDetailActivity, 44f)
                for ((i, stop) in route.withIndex()) {
                    val used = i in lo..hi
                    val isFirst = i == 0
                    val isLast = i == route.size - 1
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH)
                    }
                    row.addView(ConnectionUi.TimelineColumn(this, color, topDot = !isFirst, bottomDot = !isLast).apply {
                        layoutParams = LinearLayout.LayoutParams(Ui.dp(this@ConnectionDetailActivity, 24f), rowH)
                    })
                    val time = stop.departureTime.ifBlank { stop.arrivalTime }
                    row.addView(Ui.tv(this, time, 16f, ConnectionUi.COLOR_TIME_RED, if (used) Ui.semibold(this) else Ui.medium(this)).apply {
                        layoutParams = LinearLayout.LayoutParams(Ui.dp(this@ConnectionDetailActivity, 66f), ViewGroup.LayoutParams.WRAP_CONTENT)
                    })
                    row.addView(Ui.tv(this, stopTitle(stop.stopName, stop.platform), 17f, if (used) Colors.BLACK else Colors.GRAY, if (used) Ui.bold(this) else Ui.regular(this)).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    ConnectionUi.stopModeBadge(this, stop.stopMode)?.let { row.addView(it) }
                    if (stop.zone > 0) {
                        row.addView(Ui.tv(this, stop.zone.toString(), 14f, Colors.GRAY).apply {
                            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@ConnectionDetailActivity, 42f), ViewGroup.LayoutParams.WRAP_CONTENT)
                            gravity = Gravity.CENTER_VERTICAL
                        })
                    }
                    row.addView(Ui.iconView(this, Icons.CHEVRON_RIGHT, 13f, Colors.GRAY))
                    partContainer.addView(row)
                }
            }

            val remarks = p.remarks.filter { isUsefulRemark(it) }.distinct()
            for (r in remarks) {
                partContainer.addView(Ui.tv(this, r, 13f, Colors.GRAY, Ui.regular(this)).apply {
                    setPadding(0, Ui.dp(this@ConnectionDetailActivity, 6f), 0, 0)
                })
            }
            content.addView(partContainer)
            partViews.add(partContainer)
        }

        if (conn != null) {
            val topRemarks = conn.remarks.filter { isUsefulRemark(it) }.distinct()
            for (r in topRemarks) {
                content.addView(Ui.tv(this, r, 13f, Colors.GRAY, Ui.regular(this)).apply {
                    setPadding(0, Ui.dp(this@ConnectionDetailActivity, 6f), 0, 0)
                })
            }
        }

        val mapBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(Colors.BLUE, Ui.dp(this@ConnectionDetailActivity, 10f).toFloat())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@ConnectionDetailActivity, 48f)).apply {
                topMargin = Ui.dp(this@ConnectionDetailActivity, 18f)
            }
            isClickable = true
            setOnClickListener {
                val mapJson = buildCurrentConnectionJson()
                val id = conn?.id ?: 0L
                ConnectionMapLauncher.open(this@ConnectionDetailActivity, "", id, mapJson)
            }
        }
        mapBtn.addView(Ui.iconView(this, 0, 20f, Colors.WHITE, String(Character.toChars(0xf151))))
        mapBtn.addView(Ui.tv(this, t("Zobrazit na mapě", "Show on map"), 17f, Colors.WHITE, Ui.bold(this)).apply {
            setPadding(Ui.dp(this@ConnectionDetailActivity, 8f), 0, 0, 0)
        })
        content.addView(mapBtn)

        if (preserveScroll) {
            scroll.post { scroll.scrollTo(0, savedY) }
        }
    }

    private fun buildCurrentConnectionJson(): String {
        val base = try {
            JSONObject((connectionObj ?: JSONObject(rawConnection)).toString())
        } catch (_: Exception) {
            JSONObject(rawConnection)
        }
        val arr = JSONArray()
        for (r in partsRaw) arr.put(r)
        base.put("parts", arr)
        return base.toString()
    }

    private fun requestMove(partIdx: Int, dir: Int) {
        val cache = altCache[partIdx]
        if (cache == null) {
            if (altLoading.contains(partIdx)) {
                pendingDir[partIdx] = dir
                return
            }
            pendingDir[partIdx] = dir
            loadAlternatives(partIdx)
            render(preserveScroll = true)
            return
        }
        moveAlt(partIdx, dir)
    }

    private fun moveAlt(partIdx: Int, dir: Int) {
        val cache = altCache[partIdx] ?: return
        val cur = altIndex[partIdx] ?: return
        val next = cur + dir
        if (next !in cache.indices) {
            pendingDir[partIdx] = dir
            if (!altLoading.contains(partIdx)) {
                loadMoreAlternatives(partIdx, dir)
                render(preserveScroll = true)
            }
            return
        }
        altIndex[partIdx] = next
        parts[partIdx] = cache[next]
        partsRaw[partIdx] = JSONObject(cache[next].raw.toString())
        render(preserveScroll = true)
    }

    private fun partKey(p: Part): String = ConnectionAlternatives.partKey(p)

    private fun loadAlternatives(partIdx: Int) {
        val current = parts.getOrNull(partIdx) ?: return
        if (altLoading.contains(partIdx)) return
        altLoading.add(partIdx)
        val p = current.part
        val dep = parseIso(p.departureIso)
        val start = dep?.minusMinutes(90) ?: OffsetDateTime.now()
        val prevArr = if (partIdx > 0) parseIso(parts[partIdx - 1].part.arrivalIso) else null
        val nextDep = if (partIdx < parts.size - 1) parseIso(parts[partIdx + 1].part.departureIso) else null
        Api.bg({ ConnectionAlternatives.searchWithNextDayFallback(p.fromStopName, p.toStopName, start, 25) }, { res ->
            if (isFinishing || isDestroyed) return@bg
            altLoading.remove(partIdx)
            val options = res.getOrNull() ?: mutableListOf()
            val finalList = ConnectionAlternatives.buildFinalList(options, current, prevArr, nextDep)
            altCache[partIdx] = finalList
            val ck = partKey(p)
            val idx = finalList.indexOfFirst { partKey(it.part) == ck }.coerceAtLeast(0)
            altIndex[partIdx] = idx
            val dir = pendingDir.remove(partIdx)
            if (dir != null && dir != 0) {
                val target = idx + dir
                if (target in finalList.indices) {
                    altIndex[partIdx] = target
                    parts[partIdx] = finalList[target]
                    partsRaw[partIdx] = JSONObject(finalList[target].raw.toString())
                } else {
                    Ui.toast(this, if (dir > 0) t("Žádný další spoj", "No later departure") else t("Žádný předchozí spoj", "No earlier departure"))
                }
            }
            render(preserveScroll = true)
        })
    }

    private fun loadMoreAlternatives(partIdx: Int, dir: Int) {
        val current = parts.getOrNull(partIdx) ?: return
        if (altLoading.contains(partIdx)) return
        val cache = altCache[partIdx] ?: return
        val p = current.part
        val anchorIso = if (dir > 0) cache.lastOrNull()?.part?.departureIso else cache.firstOrNull()?.part?.departureIso
        val anchorDep = parseIso(anchorIso) ?: parseIso(p.departureIso) ?: OffsetDateTime.now()
        val prevArr = if (partIdx > 0) parseIso(parts[partIdx - 1].part.arrivalIso) else null
        val nextDep = if (partIdx < parts.size - 1) parseIso(parts[partIdx + 1].part.departureIso) else null
        altLoading.add(partIdx)
        Api.bg({ ConnectionAlternatives.searchBeyond(p.fromStopName, p.toStopName, anchorDep, dir, 25) }, { res ->
            if (isFinishing || isDestroyed) return@bg
            altLoading.remove(partIdx)
            val incoming = res.getOrNull() ?: mutableListOf()
            val old = altCache[partIdx] ?: return@bg
            val ck = partKey(parts.getOrNull(partIdx)?.part ?: p)
            val merged = old.toMutableList()
            for (opt in incoming) {
                if (merged.none { partKey(it.part) == partKey(opt.part) }) merged.add(opt)
            }
            val finalList = ConnectionAlternatives.buildFinalList(merged, parts.getOrNull(partIdx) ?: current, prevArr, nextDep)
            val grew = finalList.size > old.size ||
                finalList.any { opt -> old.none { partKey(it.part) == partKey(opt.part) } }
            altCache[partIdx] = finalList
            val idx = finalList.indexOfFirst { partKey(it.part) == ck }.coerceAtLeast(0)
            altIndex[partIdx] = idx
            val pd = pendingDir.remove(partIdx) ?: dir
            if (pd != 0) {
                val target = idx + pd
                if (target in finalList.indices) {
                    altIndex[partIdx] = target
                    parts[partIdx] = finalList[target]
                    partsRaw[partIdx] = JSONObject(finalList[target].raw.toString())
                } else if (!grew) {
                    Ui.toast(this, if (pd > 0) t("Žádný další spoj", "No later departure") else t("Žádný předchozí spoj", "No earlier departure"))
                }
            }
            render(preserveScroll = true)
        })
    }

    private fun findPartAtScreenY(y: Float): Int {
        for (i in partViews.indices) {
            val v = partViews[i]
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            if (y >= loc[1] && y <= loc[1] + v.height) return i
        }
        return -1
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
                    val partIdx = findPartAtScreenY(downRawY)
                    if (partIdx >= 0) {
                        suppressNextSwipe = true
                        requestMove(partIdx, if (dx < 0f) +1 else -1)
                        return true
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    companion object {
        const val EXTRA_CONNECTION_JSON = "connection_json"
        const val EXTRA_ITEMS_JSON = "items_json"
        const val EXTRA_INDEX = "index"
        const val EXTRA_QUERY_JSON = "query_json"
        const val EXTRA_HANDLE = "handle"
        const val EXTRA_ALLOW_NEXT = "allow_next"
        const val EXTRA_ALLOW_PREV = "allow_prev"
    }
}
