package cz.dpmb.nativeapp

import android.os.Bundle
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions

private const val POINT_MAP_CONTAINER_ID = 0x0D0B0003

class MapPointActivity : AppCompatActivity(), OnMapReadyCallback {

    private var lat = 0.0
    private var lon = 0.0
    private var titleText = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)
        lat = intent.getDoubleExtra(EXTRA_LAT, 0.0)
        lon = intent.getDoubleExtra(EXTRA_LON, 0.0)
        titleText = intent.getStringExtra(EXTRA_TITLE) ?: ""
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        root.addView(topBar(this, titleText.ifBlank { t("Mapa", "Map") }) { finish() })
        root.addView(Ui.divider(this))
        val mapContainer = FrameLayout(this).apply {
            id = POINT_MAP_CONTAINER_ID
            layoutParams = LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(mapContainer)
        setContentView(root)
        Ui.applyInsets(root)

        val existing = if (savedInstanceState != null) {
            supportFragmentManager.findFragmentById(POINT_MAP_CONTAINER_ID) as? SupportMapFragment
        } else null
        val fragment = existing ?: SupportMapFragment.newInstance().also {
            supportFragmentManager.beginTransaction().add(POINT_MAP_CONTAINER_ID, it).commit()
        }
        fragment.getMapAsync(this)
    }

    override fun onMapReady(map: GoogleMap) {
        map.mapType = if (App.prefs.getString("mapType", null) == "satellite") {
            GoogleMap.MAP_TYPE_SATELLITE
        } else {
            GoogleMap.MAP_TYPE_NORMAL
        }
        val pos = LatLng(lat, lon)
        map.addMarker(MarkerOptions().position(pos).title(titleText))
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(pos, 15f))
    }

    companion object {
        const val EXTRA_LAT = "lat"
        const val EXTRA_LON = "lon"
        const val EXTRA_TITLE = "title"
    }
}
