package cz.dpmb.nativeapp

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.graphics.BitmapFactory
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.json.JSONObject

object VehicleDetailDialog {
    private const val EVIDENCE_TTL_MS = 24L * 60L * 60L * 1000L

    @Volatile
    private var evidenceCache: Map<Long, VehicleEvidence>? = null

    @Volatile
    private var evidenceAt: Long = 0L

    fun show(activity: Activity, vehicle: Vehicle, onShowOnMap: (() -> Unit)? = null) {
        if (activity.isFinishing || activity.isDestroyed) return
        val ctx: Context = activity
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 20f), Ui.dp(ctx, 20f), Ui.dp(ctx, 20f), Ui.dp(ctx, 8f))
        }

        // Header: colored line badge + "Linka X · kurz Y"
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(Ui.lineBadge(ctx, vehicle.lineName, 16f))
        val lineTitle = if (vehicle.serviceName.isNotBlank()) {
            ctx.t("Linka ${vehicle.lineName} · kurz ${vehicle.serviceName}", "Line ${vehicle.lineName} · run ${vehicle.serviceName}")
        } else {
            ctx.t("Linka ${vehicle.lineName}", "Line ${vehicle.lineName}")
        }
        header.addView(Ui.tv(ctx, lineTitle, 19f, Colors.BLACK, Ui.bold(ctx)), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = Ui.dp(ctx, 10f) })
        root.addView(header)

        // Photo container (refreshed if evidence arrives after initial fallback)
        val photoBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(photoBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        var photoHasEvidence = false
        fun setPhoto(ev: VehicleEvidence?) {
            photoBox.removeAllViews()
            val name = findVehicleAsset(ctx, ev) ?: return
            try {
                val bmp = ctx.assets.open("vehicles/$name").use { BitmapFactory.decodeStream(it) }
                if (bmp != null) {
                    photoBox.addView(ImageView(ctx).apply {
                        setImageBitmap(bmp)
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        setPadding(0, Ui.dp(ctx, 10f), 0, Ui.dp(ctx, 4f))
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 140f)))
                }
            } catch (_: Exception) {
            }
        }

        val info = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(ctx, 4f), 0, 0)
        }
        root.addView(info, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        fun addRow(container: LinearLayout, label: String, value: String, valueColor: Int = Colors.BLACK) {
            if (value.isBlank()) return
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(ctx, 9f), 0, Ui.dp(ctx, 9f))
            }
            row.addView(Ui.tv(ctx, label, 14f, Colors.GRAY, Ui.regular(ctx)))
            row.addView(Ui.tv(ctx, value, 15f, valueColor, Ui.semibold(ctx)).apply {
                gravity = Gravity.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = Ui.dp(ctx, 12f)
            })
            container.addView(row)
            container.addView(Ui.divider(ctx))
        }

        addRow(
            info,
            ctx.t("Konečná zastávka", "Final stop"),
            vehicle.finalStopName.ifBlank { ctx.t("Neznámá konečná zastávka", "Unknown terminal stop") }
        )
        if (vehicle.delayMinutes > 0) {
            addRow(
                info,
                ctx.t("Zpoždění", "Delay"),
                ctx.t("zpoždění ${vehicle.delayMinutes} min", "delay ${vehicle.delayMinutes} min"),
                Colors.RED
            )
        } else {
            addRow(info, ctx.t("Zpoždění", "Delay"), ctx.t("Včas", "On time"), Colors.GREEN)
        }
        addRow(
            info,
            ctx.t("Nízkopodlažní", "Low-floor"),
            if (vehicle.isLowFloor) ctx.t("Ano", "Yes") else ctx.t("Ne", "No")
        )
        addRow(
            info,
            ctx.t("Obsazenost vozu", "Vehicle occupancy"),
            vehicle.occupancyPercent?.let { "$it %" } ?: ctx.t("neznámá", "unknown")
        )
        addRow(info, ctx.t("Číslo vozu", "Vehicle number"), vehicle.id.toString())

        val tech = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        root.addView(tech, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val history = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        root.addView(history, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        fun sectionTitle(container: LinearLayout, text: String) {
            container.addView(Ui.tv(ctx, text, 15f, Colors.BLACK, Ui.bold(ctx)).apply {
                setPadding(0, Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 4f))
            })
            container.addView(Ui.divider(ctx))
        }

        fun applyEvidence(ev: VehicleEvidence?) {
            if (ev == null) return
            if (activity.isFinishing || activity.isDestroyed) return
            if (!photoHasEvidence) {
                setPhoto(ev)
                photoHasEvidence = true
            }
            tech.removeAllViews()
            sectionTitle(tech, ctx.t("Technické údaje", "Technical details"))
            val type = if (ev.typeLong.isNotBlank()) ev.typeLong else ev.typeShort
            if (type.isNotBlank()) addRow(tech, ctx.t("Typ", "Type"), type)
            if (ev.manufacturer.isNotBlank()) addRow(tech, ctx.t("Výrobce", "Manufacturer"), ev.manufacturer)
            if (ev.year > 0) addRow(tech, ctx.t("Rok výroby", "Year"), ev.year.toString())
            if (ev.licensePlate.isNotBlank()) addRow(tech, ctx.t("SPZ", "License plate"), ev.licensePlate)
            if (ev.operator.isNotBlank()) addRow(tech, ctx.t("Dopravce", "Operator"), ev.operator)
            if (ev.depot.isNotBlank()) addRow(tech, ctx.t("Vozovna", "Depot"), ev.depot)
            addRow(tech, ctx.t("Klimatizace", "Air conditioning"), if (ev.hasAC) ctx.t("Ano", "Yes") else ctx.t("Ne", "No"))
            addRow(tech, "Wi-Fi", if (ev.hasWifi) ctx.t("Ano", "Yes") else ctx.t("Ne", "No"))
            addRow(tech, ctx.t("Platba kartou", "Card payment"), if (ev.hasCardPay) ctx.t("Ano", "Yes") else ctx.t("Ne", "No"))
            tech.visibility = View.VISIBLE
        }

        // Use the in-memory cache synchronously for an instant photo when fresh.
        val cachedMap = evidenceCache
        val cachedEv = if (cachedMap != null && System.currentTimeMillis() - evidenceAt < EVIDENCE_TTL_MS) cachedMap[vehicle.id] else null
        if (cachedEv != null) {
            setPhoto(cachedEv)
            photoHasEvidence = true
        } else {
            setPhoto(null)
        }

        fun applyHistory(o: JSONObject, stopInfo: StopInfo?) {
            if (activity.isFinishing || activity.isDestroyed) return
            if (!o.optBoolean("wasFound", false)) return
            history.removeAllViews()
            sectionTitle(history, ctx.t("Historie vozu", "Vehicle history"))
            val lastSeen = Ui.fmtDateTime(o.optString("lastSeen"))
            if (lastSeen.isNotBlank()) addRow(history, ctx.t("Naposledy spatřen", "Last seen"), lastSeen)
            val lineName = o.optString("lineName")
            if (lineName.isNotBlank()) addRow(history, ctx.t("Linka", "Line"), lineName)
            val service = o.optString("serviceName")
            if (service.isNotBlank()) addRow(history, ctx.t("Kurz", "Run"), service)
            val stopId = o.optLong("stopId", 0L)
            if (stopId > 0L) {
                val stopName = stopInfo?.name?.takeIf { it.isNotBlank() } ?: "ID $stopId"
                addRow(history, ctx.t("Zastávka", "Stop"), stopName)
            }
            val hLat = if (o.isNull("latitude")) Double.NaN else o.optDouble("latitude", Double.NaN)
            val hLon = if (o.isNull("longitude")) Double.NaN else o.optDouble("longitude", Double.NaN)
            if (hLat.isFinite() && hLon.isFinite() && (hLat != 0.0 || hLon != 0.0)) {
                addRow(history, ctx.t("Poslední známá poloha", "Last known location"), String.format("%.5f, %.5f", hLat, hLon))
            } else if (stopInfo != null && (stopInfo.lat != 0.0 || stopInfo.lon != 0.0)) {
                addRow(history, ctx.t("Poslední známá poloha", "Last known location"), String.format("%.5f, %.5f", stopInfo.lat, stopInfo.lon))
            }
            history.visibility = View.VISIBLE
        }

        val appCtx = activity.applicationContext
        Api.bg({
            val now = System.currentTimeMillis()
            val c = evidenceCache
            if (c != null && now - evidenceAt < EVIDENCE_TTL_MS) {
                c
            } else {
                val map = VehicleEvidence.parseAll(Api.getEvidence(appCtx))
                evidenceCache = map
                evidenceAt = now
                map
            }
        }, onMain@{ res ->
            res.getOrNull()?.let { map -> applyEvidence(map[vehicle.id]) }
        })

        if (vehicle.id > 0L) {
            Api.bg({
                val o = Api.getVehicleHistory(vehicle.id)
                val sid = o.optLong("stopId", 0L)
                val si = if (sid > 0L) Api.getStopInfo(appCtx, sid) else null
                Pair(o, si)
            }, onMain@{ res ->
                res.getOrNull()?.let { (o, si) -> applyHistory(o, si) }
            })
        }

        val scroll = ScrollView(ctx).apply {
            addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val builder = AlertDialog.Builder(activity)
        builder.setView(scroll)
        builder.setNegativeButton(ctx.t("Zavřít", "Close"), null)
        val cb = onShowOnMap
        if (cb != null) {
            builder.setPositiveButton(ctx.t("Zobrazit na mapě", "Show on map")) { _, _ -> cb() }
        }
        val dialog = builder.create()
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawable(Ui.roundRect(Colors.WHITE, Ui.dp(ctx, 16f).toFloat()))
            val width = (ctx.resources.displayMetrics.widthPixels * 0.92f).toInt()
            dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.setTextColor(Colors.BLUE)
            dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.setTextColor(Colors.GRAY)
        }
        dialog.show()
    }

    private fun normalizeKey(s: String?): String {
        if (s.isNullOrBlank()) return ""
        val sb = StringBuilder()
        for (ch in s.lowercase()) {
            if ((ch in 'a'..'z') || (ch in '0'..'9')) sb.append(ch)
        }
        return sb.toString()
    }

    private fun findVehicleAsset(ctx: Context, ev: VehicleEvidence?): String? {
        val files: List<String> = try {
            ctx.assets.list("vehicles")?.toList() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        val pngs = files.filter { it.endsWith(".png", ignoreCase = true) }.sorted()
        val keys = listOfNotNull(ev?.typeShort, ev?.typeLong)
            .map { normalizeKey(it) }
            .filter { it.isNotEmpty() }
        for (k in keys) {
            val exact = pngs.firstOrNull { f ->
                val base = normalizeKey(f.substringBeforeLast('.'))
                base == "v$k" || base == k
            }
            if (exact != null) return exact
            val contains = pngs.firstOrNull { f -> normalizeKey(f).contains(k) }
            if (contains != null) return contains
        }
        return pngs.firstOrNull { it == "v_unknown.png" }
            ?: pngs.firstOrNull { it == "vehicle_unknown.png" }
    }
}
