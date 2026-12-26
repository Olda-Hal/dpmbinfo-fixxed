package cz.dpmb.nativeapp

import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PolylineOptions
import org.json.JSONObject

private const val CONNECTION_MAP_CONTAINER_ID = 0x0D0B0002
private const val CONNECTION_BRNO_LAT = 49.1951
private const val CONNECTION_BRNO_LON = 16.6068
private const val CONNECTION_BRNO_ZOOM = 12.5f

class ConnectionMapActivity : AppCompatActivity(), OnMapReadyCallback {

    private var googleMap: GoogleMap? = null
    private var connection: Connection? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)

        connection = intent.getStringExtra("connectionJson")?.let { raw ->
            try {
                Connection.parse(JSONObject(raw))
            } catch (_: Exception) {
                null
            }
        }

        val ctx = this
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        setContentView(root)
        Ui.applyInsets(root)

        root.addView(buildTopBar())

        val mapContainer = FrameLayout(ctx).apply {
            id = CONNECTION_MAP_CONTAINER_ID
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(mapContainer)

        val existing = if (savedInstanceState != null) {
            supportFragmentManager.findFragmentById(CONNECTION_MAP_CONTAINER_ID) as? SupportMapFragment
        } else null

        val fragment = existing ?: SupportMapFragment.newInstance().also {
            supportFragmentManager.beginTransaction()
                .add(CONNECTION_MAP_CONTAINER_ID, it)
                .commit()
        }
        fragment.getMapAsync(this)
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
            t("Trasa spoje", "Connection route"),
            20f,
            Colors.BLACK,
            Ui.bold(ctx)
        ).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                marginStart = Ui.dp(ctx, 4f)
                marginEnd = Ui.dp(ctx, 8f)
            }
        }
        bar.addView(title)

        return bar
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        map.mapType = if (App.prefs.getString("mapType", null) == "satellite") {
            GoogleMap.MAP_TYPE_SATELLITE
        } else {
            GoogleMap.MAP_TYPE_NORMAL
        }
        map.uiSettings.isMyLocationButtonEnabled = false

        val allPoints = ArrayList<LatLng>()
        val boundsBuilder = LatLngBounds.Builder()
        var hasBounds = false
        var startPoint: LatLng? = null
        var endPoint: LatLng? = null
        var startTitle = ""
        var endTitle = ""

        val conn = connection
        if (conn != null) {
            for ((partIdx, part) in conn.parts.withIndex()) {
                val route = part.route
                if (route.isEmpty()) continue

                val from = part.routeFromIndex.coerceIn(0, route.size - 1)
                val to = part.routeToIndex.coerceIn(0, route.size - 1)
                val lo = if (from <= to) from else to
                val hi = if (from <= to) to else from

                val partPoints = ArrayList<LatLng>()
                for (i in lo..hi) {
                    for (p in route[i].path) {
                        val lat = p.first
                        val lon = p.second
                        if (lat.isNaN() || lon.isNaN() || !lat.isFinite() || !lon.isFinite()) continue
                        if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) continue
                        partPoints.add(LatLng(lat, lon))
                    }
                }
                if (partPoints.isEmpty()) continue

                val color = Ui.lineColor(this, part.lineName).first
                map.addPolyline(
                    PolylineOptions()
                        .addAll(partPoints)
                        .color(color)
                        .width(10f)
                        .jointType(JointType.ROUND)
                        .geodesic(false)
                )

                for (pt in partPoints) {
                    boundsBuilder.include(pt)
                    hasBounds = true
                    allPoints.add(pt)
                }

                if (startPoint == null) {
                    startPoint = partPoints.first()
                    startTitle = part.fromStopName.ifBlank { conn.fromStopName }
                }
                if (partIdx > 0 && part.fromStopName.isNotBlank()) {
                    map.addMarker(
                        MarkerOptions()
                            .position(partPoints.first())
                            .title(part.fromStopName)
                    )
                }
                endPoint = partPoints.last()
                endTitle = part.toStopName.ifBlank { conn.toStopName }
            }
        }

        startPoint?.let { start ->
            map.addMarker(
                MarkerOptions()
                    .position(start)
                    .title(startTitle)
                    .icon(
                        BitmapDescriptorFactory.defaultMarker(
                            BitmapDescriptorFactory.HUE_GREEN
                        )
                    )
            )
        }
        endPoint?.let { end ->
            map.addMarker(
                MarkerOptions()
                    .position(end)
                    .title(endTitle)
                    .icon(
                        BitmapDescriptorFactory.defaultMarker(
                            BitmapDescriptorFactory.HUE_RED
                        )
                    )
            )
        }

        val points = allPoints
        map.setOnMapLoadedCallback {
            if (points.isEmpty() || !hasBounds) {
                map.moveCamera(
                    CameraUpdateFactory.newLatLngZoom(
                        LatLng(CONNECTION_BRNO_LAT, CONNECTION_BRNO_LON),
                        CONNECTION_BRNO_ZOOM
                    )
                )
            } else if (points.size == 1) {
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(points[0], 15f))
            } else {
                try {
                    val bounds = boundsBuilder.build()
                    map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 100))
                } catch (_: Exception) {
                    map.moveCamera(CameraUpdateFactory.newLatLngZoom(points[0], 14f))
                }
            }
        }
    }
}
