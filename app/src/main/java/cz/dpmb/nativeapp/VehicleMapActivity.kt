package cz.dpmb.nativeapp

import android.Manifest
import android.app.AlertDialog
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions

private const val VEHICLE_MAP_CONTAINER_ID = 0x0D0B0001
private const val BRNO_LAT = 49.1951
private const val BRNO_LON = 16.6068
private const val BRNO_ZOOM = 12.5f
private const val VEHICLE_REFRESH_MS = 10_000L
private const val ICON_LOCATE = 0xf14d

class VehicleMapActivity : AppCompatActivity(), OnMapReadyCallback {

    private var googleMap: GoogleMap? = null
    private var loadingView: TextView? = null
    private lateinit var overlayLayer: FrameLayout
    private var panelView: View? = null
    private var panelVehicleId: Long? = null

    private val vehicles = LinkedHashMap<Long, Vehicle>()
    private val markers = HashMap<Long, Marker>()
    private val markerIcons = HashMap<Long, String>()
    private val iconCache = HashMap<String, BitmapDescriptor>()
    private val stopMarkers = HashMap<Long, Marker>()
    private val overlayMarkers = mutableListOf<Marker>()
    private val allStops = mutableListOf<StopPoint>()
    private var stopsLoaded = false
    private var stopsLoading = false
    private var eventsLoaded = false
    private var eventsLoading = false
    private var diversionsLoaded = false
    private var diversionsLoading = false
    private var layerStops = false
    private var layerEvents = false
    private var layerDiversions = false

    private data class StopPoint(val id: Long, val name: String, val lat: Double, val lon: Double)

    private var followingId: Long? = null
    private var filter = VehicleFilter()
    private var filterIcon: TextView? = null
    private var fetching = false
    private var firstLoadDone = false
    private var permissionRequested = false
    private var pendingLocate = false

    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshVehicles()
            handler.postDelayed(this, VEHICLE_REFRESH_MS)
        }
    }

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
            if (hasLocationPermission()) {
                enableMyLocation()
                if (pendingLocate) {
                    pendingLocate = false
                    locateUser()
                }
            } else {
                pendingLocate = false
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)
        filter.showDelayStop = App.prefs.getBoolean("mapShowDelayStop", true)
        filter.showCourse = App.prefs.getBoolean("mapShowCourse", true)
        filter.showVehicleNo = App.prefs.getBoolean("mapShowVehicleNo", true)
        filter.mapColorMode = App.prefs.getInt("mapColorMode", 0)
        layerStops = App.prefs.getBoolean("mapLayerStops", false)
        layerEvents = App.prefs.getBoolean("mapLayerEvents", false)
        layerDiversions = App.prefs.getBoolean("mapLayerDiversions", false)

        val ctx = this
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        setContentView(root)
        Ui.applyInsets(root)

        root.addView(buildTopBar())

        val mapArea = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(mapArea)

        val mapContainer = FrameLayout(ctx).apply {
            id = VEHICLE_MAP_CONTAINER_ID
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        mapArea.addView(mapContainer)

        overlayLayer = FrameLayout(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isClickable = false
            isFocusable = false
        }
        mapArea.addView(overlayLayer)

        // Loading / status label (visible only during first load)
        val loading = Ui.tv(ctx, t("Načítám vozidla...", "Loading vehicles..."), 15f, Colors.GRAY).apply {
            val pad = Ui.dp(ctx, 12f)
            setPadding(pad, pad, pad, pad)
            background = Ui.roundRect(Colors.WHITE, Ui.dp(ctx, 10f).toFloat())
            elevation = Ui.dp(ctx, 2f).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        loadingView = loading
        overlayLayer.addView(loading)

        // Floating locate / follow button (bottom-right)
        val locateButton = TextView(ctx).apply {
            background = Ui.roundRect(Colors.BLUE, Ui.dp(ctx, 26f).toFloat())
            elevation = Ui.dp(ctx, 4f).toFloat()
            typeface = Ui.font(ctx, R.font.dpmb_icons)
            text = String(Character.toChars(ICON_LOCATE))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(Colors.WHITE)
            gravity = Gravity.CENTER
            includeFontPadding = false
            isClickable = true
            layoutParams = FrameLayout.LayoutParams(
                Ui.dp(ctx, 52f),
                Ui.dp(ctx, 52f),
                Gravity.BOTTOM or Gravity.END
            ).apply {
                setMargins(0, 0, Ui.dp(ctx, 12f), Ui.dp(ctx, 12f))
            }
            setOnClickListener { locateUser() }
        }
        overlayLayer.addView(locateButton)

        val existing = if (savedInstanceState != null) {
            supportFragmentManager.findFragmentById(VEHICLE_MAP_CONTAINER_ID) as? SupportMapFragment
        } else null

        val fragment = existing ?: SupportMapFragment.newInstance().also {
            supportFragmentManager.beginTransaction()
                .add(VEHICLE_MAP_CONTAINER_ID, it)
                .commit()
        }
        fragment.getMapAsync(this)

        // Request location permission once on start if not granted
        if (!hasLocationPermission() && !permissionRequested) {
            permissionRequested = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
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
            t("Poloha vozidel", "Vehicle locations"),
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
            setOnClickListener { openFilterDialog() }
        }
        filterIcon = filterBtn
        bar.addView(filterBtn)

        val layerBtn = Ui.iconView(ctx, Icons.PIN, 22f, Colors.BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 44f), Ui.dp(ctx, 44f))
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener { openLayersDialog() }
        }
        bar.addView(layerBtn)

        val search = Ui.iconView(ctx, Icons.SEARCH, 22f, Colors.BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 44f), Ui.dp(ctx, 44f))
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener {
                startActivity(Intent(this@VehicleMapActivity, VehicleListActivity::class.java))
            }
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
        iconCache.clear()
        super.onDestroy()
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(BRNO_LAT, BRNO_LON), BRNO_ZOOM))
        map.mapType = if (App.prefs.getString("mapType", null) == "satellite") {
            GoogleMap.MAP_TYPE_SATELLITE
        } else {
            GoogleMap.MAP_TYPE_NORMAL
        }
        map.uiSettings.isMyLocationButtonEnabled = false
        map.setOnCameraMoveStartedListener { reason ->
            if (reason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE) {
                followingId = null
            }
        }
        map.setOnMarkerClickListener { marker ->
            val vehicle = marker.tag as? Vehicle
            if (vehicle != null) {
                showPanel(vehicle)
                true
            } else {
                false
            }
        }
        map.setOnMapClickListener {
            hidePanel()
        }
        map.setOnCameraIdleListener {
            updateStopLayerMarkers()
        }

        if (hasLocationPermission()) {
            enableMyLocation()
        } else if (!permissionRequested) {
            permissionRequested = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }

        syncMarkers()
        refreshLayers()
    }

    private fun openLayersDialog() {
        val ctx = this
        val opts = arrayOf(
            ctx.t("Zastávky", "Stops"),
            ctx.t("Mimořádné události", "Extraordinary events"),
            ctx.t("Změny v dopravě", "Diversions")
        )
        val checked = booleanArrayOf(layerStops, layerEvents, layerDiversions)
        AlertDialog.Builder(ctx)
            .setTitle(ctx.t("Vrstvy mapy", "Map layers"))
            .setMultiChoiceItems(opts, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton(ctx.t("Použít", "Apply")) { _, _ ->
                layerStops = checked[0]
                layerEvents = checked[1]
                layerDiversions = checked[2]
                App.prefs.edit()
                    .putBoolean("mapLayerStops", layerStops)
                    .putBoolean("mapLayerEvents", layerEvents)
                    .putBoolean("mapLayerDiversions", layerDiversions)
                    .apply()
                refreshLayers()
            }
            .setNegativeButton(ctx.t("Zrušit", "Cancel"), null)
            .show()
    }

    private fun refreshLayers() {
        if (layerStops) loadStopPoints()
        if (layerEvents) loadEventMarkers()
        if (layerDiversions) loadDiversionMarkers()
        updateStopLayerMarkers()
        if (!layerEvents) {
            clearOverlayMarkers("event")
            eventsLoaded = false
        }
        if (!layerDiversions) {
            clearOverlayMarkers("diversion")
            diversionsLoaded = false
        }
    }

    private fun clearOverlayMarkers(kind: String) {
        val it = overlayMarkers.iterator()
        while (it.hasNext()) {
            val m = it.next()
            if (m.tag == kind) {
                m.remove()
                it.remove()
            }
        }
    }

    private fun loadStopPoints() {
        if (stopsLoaded || stopsLoading) return
        stopsLoading = true
        val appCtx = applicationContext
        Api.bg({
            try {
                Api.searchStops(appCtx, "", null, null)
            } catch (_: Throwable) {
                Api.ensureStops(appCtx)
                Api.searchStops(appCtx, "", null, null)
            }
        }, { res ->
            stopsLoading = false
            if (isFinishing || isDestroyed) return@bg
            val arr = res.getOrNull() ?: return@bg
            val list = ArrayList<StopPoint>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("id")
                val name = o.optString("name")
                val la = o.optDouble("lat", 0.0)
                val lo = o.optDouble("lon", 0.0)
                if (name.isNotBlank() && (la != 0.0 || lo != 0.0)) {
                    list.add(StopPoint(id, name, la, lo))
                }
            }
            allStops.clear()
            allStops.addAll(list)
            stopsLoaded = true
            updateStopLayerMarkers()
        })
    }

    private fun loadEventMarkers() {
        if (eventsLoaded || eventsLoading) return
        eventsLoading = true
        Api.bg({ EventItem.parse(Api.getEvents()) }, { res ->
            eventsLoading = false
            if (isFinishing || isDestroyed) return@bg
            val items = res.getOrNull() ?: return@bg
            if (!layerEvents) {
                eventsLoaded = false
                return@bg
            }
            val map = googleMap ?: run {
                eventsLoaded = false
                return@bg
            }
            eventsLoaded = true
            clearOverlayMarkers("event")
            for (e in items) {
                if (e.lat == 0.0 && e.lon == 0.0) continue
                val m = map.addMarker(
                    MarkerOptions()
                        .position(LatLng(e.lat, e.lon))
                        .icon(layerDescriptor("event", 0xFFED7D1E.toInt()))
                        .title(e.title)
                        .snippet(listOf(e.place, e.cause).filter { it.isNotBlank() }.joinToString(" · "))
                        .anchor(0.5f, 0.5f)
                        .zIndex(0.7f)
                )
                if (m != null) {
                    m.tag = "event"
                    overlayMarkers.add(m)
                }
            }
        })
    }

    private fun loadDiversionMarkers() {
        if (diversionsLoaded || diversionsLoading) return
        diversionsLoading = true
        Api.bg({ DiversionItem.parse(Api.getDiversions()) }, { res ->
            diversionsLoading = false
            if (isFinishing || isDestroyed) return@bg
            val items = res.getOrNull() ?: return@bg
            if (!layerDiversions) {
                diversionsLoaded = false
                return@bg
            }
            val map = googleMap ?: run {
                diversionsLoaded = false
                return@bg
            }
            diversionsLoaded = true
            clearOverlayMarkers("diversion")
            for (d in items) {
                if (d.lat == 0.0 && d.lon == 0.0) continue
                val m = map.addMarker(
                    MarkerOptions()
                        .position(LatLng(d.lat, d.lon))
                        .icon(layerDescriptor("diversion", 0xFFDA2127.toInt()))
                        .title(d.title)
                        .snippet(d.number)
                        .anchor(0.5f, 0.5f)
                        .zIndex(0.7f)
                )
                if (m != null) {
                    m.tag = "diversion"
                    overlayMarkers.add(m)
                }
            }
        })
    }

    private fun updateStopLayerMarkers() {
        val map = googleMap ?: return
        if (!layerStops) {
            for (m in stopMarkers.values) m.remove()
            stopMarkers.clear()
            return
        }
        if (allStops.isEmpty()) {
            if (!stopsLoaded && !stopsLoading) loadStopPoints()
            return
        }
        val bounds: LatLngBounds = try {
            map.projection.visibleRegion.latLngBounds
        } catch (_: Exception) {
            return
        }
        val center = map.cameraPosition.target
        val visible = allStops.filter { bounds.contains(LatLng(it.lat, it.lon)) }
            .sortedBy { sp ->
                val dlat = sp.lat - center.latitude
                val dlon = (sp.lon - center.longitude) * kotlin.math.cos(Math.toRadians(center.latitude))
                dlat * dlat + dlon * dlon
            }
            .take(350)
        val wantedIds = HashSet<Long>(visible.size)
        for (sp in visible) {
            wantedIds.add(sp.id)
            if (stopMarkers.containsKey(sp.id)) continue
            val m = map.addMarker(
                MarkerOptions()
                    .position(LatLng(sp.lat, sp.lon))
                    .icon(layerDescriptor("stop", Colors.BLUE))
                    .title(sp.name)
                    .anchor(0.5f, 0.5f)
                    .zIndex(0.5f)
            )
            if (m != null) {
                m.tag = "stop"
                stopMarkers[sp.id] = m
            }
        }
        val obsolete = stopMarkers.keys.filter { !wantedIds.contains(it) }
        for (id in obsolete) stopMarkers.remove(id)?.remove()
    }

    private fun layerDescriptor(kind: String, color: Int): BitmapDescriptor {
        val key = "layer|$kind|$color"
        iconCache[key]?.let { return it }
        val ctx = this
        val size = Ui.dp(ctx, if (kind == "stop") 14f else 22f)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.FILL
        p.color = color
        val r = size / 2f
        if (kind == "stop") {
            canvas.drawCircle(r, r, r - Ui.dp(ctx, 0.5f), p)
            p.color = Colors.WHITE
            canvas.drawCircle(r, r, r * 0.36f, p)
        } else {
            p.color = Colors.WHITE
            canvas.drawCircle(r, r, r - Ui.dp(ctx, 1f), p)
            p.color = color
            canvas.drawCircle(r, r, r - Ui.dp(ctx, 2.5f), p)
            p.color = Colors.WHITE
            val w = Ui.dp(ctx, 2f)
            canvas.drawRect(r - w / 2f, r * 0.5f, r + w / 2f, r * 1.5f, p)
        }
        val d = BitmapDescriptorFactory.fromBitmap(bmp)
        iconCache[key] = d
        return d
    }

    private fun openFilterDialog() {
        VehicleFilterDialog.show(this, filter, showSort = false) { newFilter ->
            filter = newFilter
            App.prefs.edit()
                .putBoolean("mapShowDelayStop", filter.showDelayStop)
                .putBoolean("mapShowCourse", filter.showCourse)
                .putBoolean("mapShowVehicleNo", filter.showVehicleNo)
                .putInt("mapColorMode", filter.mapColorMode)
                .apply()
            filterIcon?.setTextColor(if (filter.hasActiveFilters()) Colors.RED else Colors.BLUE)
            val pv = panelVehicleId
            if (pv != null) {
                val v = vehicles[pv]
                if (v == null || !filter.matches(v)) hidePanel()
            }
            val fid = followingId
            if (fid != null) {
                val v = vehicles[fid]
                if (v == null || !filter.matches(v)) followingId = null
            }
            syncMarkers()
        }
    }

    private fun refreshVehicles() {
        if (fetching || isFinishing || isDestroyed) return
        fetching = true
        Api.bg({ Vehicle.parse(Api.getVehicles()) }, { res ->
            fetching = false
            if (isFinishing || isDestroyed) return@bg
            res.onSuccess { list ->
                firstLoadDone = true
                loadingView?.visibility = View.GONE
                applyVehicles(list)
            }.onFailure {
                if (!firstLoadDone) {
                    loadingView?.text = t("Nepodařilo se načíst vozidla", "Failed to load vehicles")
                    loadingView?.visibility = View.VISIBLE
                }
            }
        })
    }

    private fun applyVehicles(list: List<Vehicle>) {
        val seen = HashSet<Long>(list.size)
        for (v in list) {
            seen.add(v.id)
            vehicles[v.id] = v
        }
        vehicles.keys.retainAll(seen)

        syncMarkers()

        // Refresh open info panel if needed
        val pv = panelVehicleId
        if (pv != null) {
            val updated = vehicles[pv]
            if (updated == null || !filter.matches(updated)) {
                hidePanel()
            } else {
                renderPanel(updated)
            }
        }

        // Keep following selected vehicle
        val fid = followingId
        if (fid != null) {
            val v = vehicles[fid]
            if (v == null || !filter.matches(v)) {
                followingId = null
            } else {
                googleMap?.animateCamera(CameraUpdateFactory.newLatLng(LatLng(v.lat, v.lon)))
            }
        }
    }

    private fun syncMarkers() {
        val map = googleMap ?: return
        val seen = HashSet<Long>(vehicles.size)
        for ((id, v) in vehicles) {
            if (!filter.matches(v)) continue
            seen.add(id)
            var (bg, fg) = Ui.lineColor(this, v.lineName)
            when (filter.mapColorMode) {
                1 -> {
                    bg = when {
                        v.delayMinutes <= 0 -> 0xFF148E01.toInt()
                        v.delayMinutes <= 5 -> 0xFFED7D1E.toInt()
                        else -> 0xFFDA2127.toInt()
                    }
                    fg = Colors.WHITE
                }
                2 -> {
                    val occ = v.occupancyPercent
                    bg = when {
                        occ == null -> Colors.LIGHT_GRAY
                        occ <= 35 -> ConnectionUi.COLOR_OCC_LOW
                        occ <= 65 -> ConnectionUi.COLOR_OCC_MED
                        occ <= 85 -> ConnectionUi.COLOR_OCC_HIGH
                        else -> ConnectionUi.COLOR_OCC_CRIT
                    }
                    fg = Colors.WHITE
                }
            }
            val iconKey = v.lineName + "|" + bg + "|" + fg
            val pos = LatLng(v.lat, v.lon)
            val existing = markers[id]
            if (existing != null) {
                existing.position = pos
                existing.tag = v
                existing.rotation = v.bearing
                if (markerIcons[id] != iconKey) {
                    existing.setIcon(iconDescriptor(v.lineName, bg, fg))
                    markerIcons[id] = iconKey
                }
            } else {
                val marker = map.addMarker(
                    MarkerOptions()
                        .position(pos)
                        .icon(iconDescriptor(v.lineName, bg, fg))
                        .anchor(0.5f, 0.5f)
                        .flat(true)
                        .rotation(v.bearing)
                        .zIndex(1f)
                )
                if (marker != null) {
                    marker.tag = v
                    markers[id] = marker
                    markerIcons[id] = iconKey
                }
            }
        }

        val obsolete = markers.keys.filter { !seen.contains(it) }
        for (id in obsolete) {
            markers.remove(id)?.remove()
            markerIcons.remove(id)
        }
    }

    private fun iconDescriptor(lineName: String, bg: Int, fg: Int): BitmapDescriptor {
        val key = lineName + "|" + bg + "|" + fg
        iconCache[key]?.let { return it }

        val ctx = this
        val w = Ui.dp(ctx, 44f)
        val h = Ui.dp(ctx, 48f)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val sx = w / 52f
        val sy = h / 56f
        val path = Path().apply {
            moveTo(26f * sx, 4f * sy)
            lineTo(47f * sx, 46f * sy)
            quadTo(48.5f * sx, 50f * sy, 44f * sx, 48.8f * sy)
            lineTo(28.5f * sx, 45f * sy)
            quadTo(26f * sx, 44.3f * sy, 23.5f * sx, 45f * sy)
            lineTo(8f * sx, 48.8f * sy)
            quadTo(3.5f * sx, 50f * sy, 5f * sx, 46f * sy)
            close()
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bg
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Colors.WHITE
            style = Paint.Style.STROKE
            strokeWidth = Ui.dp(ctx, 1.5f).toFloat()
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg
            typeface = Ui.bold(ctx)
            textAlign = Paint.Align.CENTER
            textSize = Ui.sp(ctx, 11f)
        }
        val maxTextWidth = w * 0.58f
        val measured = textPaint.measureText(lineName)
        if (measured > maxTextWidth && measured > 0f) {
            textPaint.textSize = textPaint.textSize * (maxTextWidth / measured)
        }
        val fm = textPaint.fontMetrics
        val baseline = h * 0.57f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(lineName, w / 2f, baseline, textPaint)

        val descriptor = BitmapDescriptorFactory.fromBitmap(bitmap)
        iconCache[key] = descriptor
        return descriptor
    }

    private fun showPanel(vehicle: Vehicle) {
        panelVehicleId = vehicle.id
        renderPanel(vehicle)
        markers[vehicle.id]?.zIndex = 2f
    }

    private fun hidePanel() {
        panelView?.let { v ->
            overlayLayer.removeView(v)
            val pv = panelVehicleId
            if (pv != null) markers[pv]?.zIndex = 1f
        }
        panelView = null
        panelVehicleId = null
    }

    private fun renderPanel(vehicle: Vehicle) {
        val ctx = this
        panelView?.let { overlayLayer.removeView(it) }
        panelVehicleId = vehicle.id

        val card = Ui.card(ctx, 14f, 6f).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            val pad = Ui.dp(ctx, 12f)
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                setMargins(Ui.dp(ctx, 10f), 0, Ui.dp(ctx, 72f), Ui.dp(ctx, 12f))
            }
        }

        // Header row: badge + destination + close
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(Ui.lineBadge(ctx, vehicle.lineName, 14f))
        val nameText = if (filter.showDelayStop) {
            vehicle.finalStopName.ifBlank { t("Neznámá konečná zastávka", "Unknown terminal stop") }
        } else {
            t("Vůz ${vehicle.id}", "Vehicle ${vehicle.id}")
        }
        val name = Ui.tv(
            ctx,
            nameText,
            16f,
            Colors.BLACK,
            Ui.semibold(ctx)
        ).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(ctx, 10f)
                marginEnd = Ui.dp(ctx, 6f)
            }
        }
        header.addView(name)
        val close = Ui.iconView(ctx, Icons.CLOSE, 16f, Colors.GRAY).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 30f), Ui.dp(ctx, 30f))
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener { hidePanel() }
        }
        header.addView(close)
        card.addView(header)

        // Status row: delay + low-floor + occupancy
        val statusRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(ctx, 8f)
            }
        }
        val onTime = vehicle.delayMinutes <= 0
        val delayText = Ui.tv(
            ctx,
            if (onTime) t("Včas", "On time") else t("zpoždění ${vehicle.delayMinutes} min", "delay ${vehicle.delayMinutes} min"),
            13f,
            if (onTime) Colors.GREEN else Colors.RED,
            Ui.semibold(ctx)
        )
        if (filter.showDelayStop) statusRow.addView(delayText)

        val details = ArrayList<String>()
        if (vehicle.isLowFloor) details.add(t("Nízkopodlažní", "Low-floor"))
        vehicle.occupancyPercent?.let { details.add(t("Obsazenost $it %", "Occupancy $it %")) }
        if (filter.showCourse && vehicle.serviceName.isNotBlank()) details.add(t("kurz ${vehicle.serviceName}", "run ${vehicle.serviceName}"))
        if (filter.showVehicleNo) details.add(t("vůz ${vehicle.id}", "vehicle ${vehicle.id}"))
        if (details.isNotEmpty()) {
            val detailsView = Ui.tv(
                ctx,
                "· " + details.joinToString(" · "),
                13f,
                Colors.GRAY
            ).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = Ui.dp(ctx, 8f)
                }
            }
            statusRow.addView(detailsView)
        } else {
            statusRow.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        }
        card.addView(statusRow)

        // Detail button
        val detailButton = TextView(ctx).apply {
            text = t("Detail", "Detail")
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Colors.WHITE)
            typeface = Ui.bold(ctx)
            includeFontPadding = false
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 18f), Ui.dp(ctx, 9f), Ui.dp(ctx, 18f), Ui.dp(ctx, 9f))
            background = Ui.roundRect(Colors.BLUE, Ui.dp(ctx, 8f).toFloat())
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
                topMargin = Ui.dp(ctx, 10f)
            }
            setOnClickListener {
                val vid = vehicle.id
                VehicleDetailDialog.show(this@VehicleMapActivity, vehicle, onShowOnMap = {
                    startFollowing(vid)
                    hidePanel()
                })
            }
        }
        card.addView(detailButton)

        overlayLayer.addView(card)
        panelView = card
    }

    private fun startFollowing(vehicleId: Long) {
        val vehicle = vehicles[vehicleId] ?: return
        followingId = vehicleId
        googleMap?.animateCamera(
            CameraUpdateFactory.newLatLngZoom(LatLng(vehicle.lat, vehicle.lon), 15f)
        )
    }

    private fun enableMyLocation() {
        val map = googleMap ?: return
        if (!hasLocationPermission()) return
        try {
            map.isMyLocationEnabled = true
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun locateUser() {
        val map = googleMap ?: return
        if (!hasLocationPermission()) {
            pendingLocate = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            return
        }
        followingId = null
        val loc = lastKnownLocation()
        if (loc != null) {
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 15f)
            )
        } else {
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(BRNO_LAT, BRNO_LON), BRNO_ZOOM)
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun lastKnownLocation(): Location? {
        if (!hasLocationPermission()) return null
        return try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            var best: Location? = null
            val providers = try {
                lm.getProviders(true)
            } catch (_: Exception) {
                null
            }
            if (providers != null) {
                for (provider in providers) {
                    val l = try {
                        lm.getLastKnownLocation(provider)
                    } catch (_: SecurityException) {
                        null
                    } catch (_: Exception) {
                        null
                    }
                    if (l != null && (best == null || l.time > best.time)) best = l
                }
            }
            best
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
