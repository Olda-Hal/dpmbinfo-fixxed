package cz.dpmb.nativeapp

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

/** Shows current departures for all stops in a favorite group (up to 3 stops). */
class GroupDeparturesActivity : AppCompatActivity() {

    private lateinit var container: LinearLayout
    private lateinit var progress: ProgressBar
    private val sections = HashMap<Long, LinearLayout>()
    private val handler = Handler(Looper.getMainLooper())
    private var stops: List<StopSel> = emptyList()
    private var generation = 0

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            loadAll(showLoading = false)
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: t("Skupina zastávek", "Stop group")
        stops = parseStops(intent.getStringExtra(EXTRA_STOPS_JSON))
        if (stops.isEmpty()) {
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        val bar = topBar(this, title) { finish() }
        (bar as? LinearLayout)?.addView(Ui.iconView(this, 0xf169, 22f, Colors.BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@GroupDeparturesActivity, 44f), Ui.dp(this@GroupDeparturesActivity, 44f))
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener {
                Ui.toast(this@GroupDeparturesActivity, t("Obnovuji…", "Refreshing…"))
                loadAll(showLoading = false)
            }
        })
        root.addView(bar)

        val frame = android.widget.FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(frame)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@GroupDeparturesActivity, 16f))
        }
        scroll.addView(container)
        frame.addView(scroll)

        progress = ProgressBar(this).apply {
            indeterminateTintList = ColorStateList.valueOf(Colors.BLUE)
            layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        frame.addView(progress)

        buildSections()
        setContentView(root)
        Ui.applyInsets(root)
        loadAll(showLoading = true)
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, 30_000L)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun parseStops(json: String?): List<StopSel> {
        if (json.isNullOrBlank()) return emptyList()
        val out = mutableListOf<StopSel>()
        val seen = HashSet<Long>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("id")
                if (!seen.add(id)) continue
                out.add(
                    StopSel(
                        name = o.optString("name"),
                        id = id,
                        lat = o.optDouble("lat", 0.0),
                        lon = o.optDouble("lon", 0.0)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun buildSections() {
        container.removeAllViews()
        sections.clear()
        for (stop in stops) {
            val header = Ui.tv(this, stop.name, 17f, Colors.BLACK, Ui.bold(this)).apply {
                setPadding(Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 14f), Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 8f))
                background = Ui.roundRect(Colors.FIELD_BG, 0f)
            }
            container.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val section = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            container.addView(section)
            sections[stop.id] = section
            section.addView(
                Ui.tv(this, t("Načítám…", "Loading…"), 14f, Colors.GRAY, Ui.regular(this)).apply {
                    setPadding(Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 12f), Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 12f))
                }
            )
        }
    }

    private fun loadAll(showLoading: Boolean) {
        val gen = ++generation
        if (showLoading) progress.visibility = View.VISIBLE
        for (stop in stops) {
            Api.bg({ Api.getDepartures(stop.id, 0) }, { res ->
                if (isFinishing || isDestroyed || gen != generation) return@bg
                if (showLoading) progress.visibility = View.GONE
                val section = sections[stop.id] ?: return@bg
                section.removeAllViews()
                res.onSuccess { json ->
                    val resp = try {
                        DeparturesResponse.parse(json)
                    } catch (_: Exception) {
                        null
                    }
                    if (resp == null) {
                        section.addView(errorText(t("Nepodařilo se načíst odjezdy", "Failed to load departures")))
                    } else {
                        renderStopDepartures(section, resp)
                    }
                }.onFailure { err ->
                    section.addView(
                        errorText(
                            t("Nepodařilo se načíst odjezdy", "Failed to load departures") +
                                (err.message?.let { ": $it" } ?: "")
                        )
                    )
                }
            })
        }
    }

    private fun errorText(msg: String): TextView =
        Ui.tv(this, msg, 14f, Colors.RED, Ui.regular(this)).apply {
            setPadding(Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 12f), Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 12f))
        }

    private fun renderStopDepartures(section: LinearLayout, resp: DeparturesResponse) {
        var total = 0
        if (resp.message.isNotBlank()) {
            section.addView(
                Ui.tv(this, resp.message, 13f, Colors.ALERT_TEXT, Ui.medium(this)).apply {
                    setPadding(Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 8f), Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 8f))
                }
            )
        }
        for (post in resp.postList) {
            if (post.departures.isEmpty()) continue
            total += post.departures.size
            if (post.name.isNotBlank()) {
                section.addView(
                    Ui.tv(this, post.name, 14f, Colors.GRAY, Ui.semibold(this)).apply {
                        setPadding(Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 8f), Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 4f))
                    }
                )
            }
            for (dep in post.departures) {
                section.addView(buildRow(dep))
            }
        }
        if (total == 0 && resp.message.isBlank()) {
            section.addView(
                Ui.tv(this, t("Žádné odjezdy", "No departures"), 14f, Colors.GRAY, Ui.regular(this)).apply {
                    setPadding(Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 12f), Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 12f))
                }
            )
        }
        section.addView(Ui.divider(this))
    }

    private fun buildRow(dep: Departure): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 10f), Ui.dp(this@GroupDeparturesActivity, 16f), Ui.dp(this@GroupDeparturesActivity, 10f))
            background = RippleDrawable(ColorStateList.valueOf(0x22000000), null, null)
            isClickable = true
        }
        row.addView(Ui.lineBadge(this, dep.lineName, 14f))
        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        mid.addView(Ui.tv(this, dep.finalStopName, 15f, Colors.BLACK, Ui.regular(this)).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
        val tm = dep.timeMark.trim()
        val timeStr = when {
            tm == "**" -> t("právě odjíždí", "departing now")
            tm.contains(":") -> tm
            else -> {
                val digits = tm.filter { it.isDigit() }
                if (digits.isNotEmpty() && (tm.lowercase().contains("min") || tm.length <= 3)) {
                    t("za $digits min", "$digits min")
                } else tm
            }
        }
        mid.addView(Ui.tv(this, timeStr, 13f, if (tm == "**") Colors.RED else Colors.BLACK, Ui.semibold(this)).apply {
            setPadding(0, Ui.dp(this@GroupDeparturesActivity, 2f), 0, 0)
        })
        row.addView(mid, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(this@GroupDeparturesActivity, 10f)
            rightMargin = Ui.dp(this@GroupDeparturesActivity, 8f)
        })
        if (dep.isLowFloor) {
            row.addView(Ui.iconView(this, 0xf18c, 15f, Colors.BLUE))
        }
        if (dep.occupancyPercent != null) {
            row.addView(Ui.tv(this, "${dep.occupancyPercent} %", 12f, Colors.GRAY, Ui.regular(this)).apply {
                setPadding(Ui.dp(this@GroupDeparturesActivity, 4f), 0, 0, 0)
            })
        }
        row.setOnClickListener {
            val vehicle = Vehicle(
                id = dep.vehicleId,
                lineName = dep.lineName,
                lineId = 0L,
                lineType = 0,
                lat = 0.0,
                lon = 0.0,
                bearing = 0f,
                serviceName = "",
                finalStopId = 0L,
                finalStopName = dep.finalStopName,
                isLowFloor = dep.isLowFloor,
                delayMinutes = 0,
                occupancyPercent = dep.occupancyPercent,
                isInactive = false,
                vehicleType = 0
            )
            VehicleDetailDialog.show(this, vehicle, null)
        }
        return row
    }

    companion object {
        const val EXTRA_TITLE = "group_title"
        const val EXTRA_STOPS_JSON = "group_stops_json"

        fun stopSelFrom(f: FavoriteStop): StopSel = StopSel(f.name, f.id, f.lat, f.lon)

        fun stopsJson(stops: List<FavoriteStop>): String {
            val arr = JSONArray()
            for (f in stops) {
                arr.put(JSONObject().put("id", f.id).put("name", f.name).put("lat", f.lat).put("lon", f.lon))
            }
            return arr.toString()
        }
    }
}
