package cz.dpmb.nativeapp

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import java.util.Locale

class StopPickerActivity : AppCompatActivity() {

    data class Item(
        val geo: Boolean = false,
        val id: Long = 0,
        val name: String,
        val lat: Double = 0.0,
        val lon: Double = 0.0,
        val distM: Double? = null,
        val lines: List<String> = emptyList(),
        val accuracy: Float = 0f,
        val isFavorite: Boolean = false
    )

    private val items = mutableListOf<Item>()
    private lateinit var adapter: StopAdapter
    private lateinit var edit: EditText
    private lateinit var recycler: RecyclerView
    private lateinit var emptyView: android.widget.TextView
    private var location: Location? = null
    private var requestGen = 0
    private val handler = Handler(Looper.getMainLooper())
    private var pendingSearch: Runnable? = null
    private var mode: String = "from"

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) {
            getLocation()
            load(edit.text.toString())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)
        mode = intent.getStringExtra(EXTRA_MODE) ?: "from"
        val title = t("Vyhledat spoj", "Search connection")
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        root.addView(topBar(this, title) { finish() })

        // search box
        val searchWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRectStroke(Colors.FIELD_BG, Ui.dp(this@StopPickerActivity, 12f).toFloat(), Colors.BLUE, Ui.dp(this@StopPickerActivity, 1.5f))
            setPadding(Ui.dp(this@StopPickerActivity, 12f), 0, Ui.dp(this@StopPickerActivity, 8f), 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@StopPickerActivity, 48f)).apply {
                setMargins(Ui.dp(this@StopPickerActivity, 16f), Ui.dp(this@StopPickerActivity, 8f), Ui.dp(this@StopPickerActivity, 16f), Ui.dp(this@StopPickerActivity, 8f))
            }
        }
        searchWrap.addView(Ui.iconView(this, Icons.SEARCH, 22f, Colors.BLUE))
        edit = EditText(this).apply {
            background = null
            hint = t("Zadejte zastávku", "Enter stop")
            setHintTextColor(Colors.LIGHT_GRAY)
            setTextColor(Colors.BLACK)
            setTextSize(18f)
            typeface = Ui.regular(this@StopPickerActivity)
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(Ui.dp(this@StopPickerActivity, 10f), 0, 0, 0)
        }
        val clearBtn = Ui.iconView(this, Icons.CLOSE, 18f, Colors.GRAY).apply {
            setPadding(Ui.dp(this@StopPickerActivity, 8f), Ui.dp(this@StopPickerActivity, 8f), Ui.dp(this@StopPickerActivity, 4f), Ui.dp(this@StopPickerActivity, 8f))
            visibility = View.GONE
            isClickable = true
            setOnClickListener {
                edit.setText("")
                edit.requestFocus()
            }
        }
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val text = s?.toString() ?: ""
                clearBtn.visibility = if (text.isNotEmpty()) View.VISIBLE else View.GONE
                pendingSearch?.let { handler.removeCallbacks(it) }
                val r = Runnable { load(text) }
                pendingSearch = r
                handler.postDelayed(r, 140)
            }
        })
        searchWrap.addView(edit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        searchWrap.addView(clearBtn)
        root.addView(searchWrap)

        val content = android.widget.FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        adapter = StopAdapter()
        recycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@StopPickerActivity)
            setAdapter(this@StopPickerActivity.adapter)
        }
        content.addView(recycler, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        emptyView = Ui.tv(this, "", 15f, Colors.GRAY).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@StopPickerActivity, 24f), Ui.dp(this@StopPickerActivity, 32f), Ui.dp(this@StopPickerActivity, 24f), Ui.dp(this@StopPickerActivity, 24f))
            visibility = View.GONE
        }
        content.addView(emptyView, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        root.addView(content)
        setContentView(root)
        Ui.applyInsets(root)
        edit.requestFocus()
        edit.post {
            try {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                imm.showSoftInput(edit, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            } catch (_: Exception) {
            }
        }

        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fine || coarse) {
            getLocation()
            load("")
        } else {
            load("")
            permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    override fun onDestroy() {
        pendingSearch?.let { handler.removeCallbacks(it) }
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    private fun getLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) return
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            var best: Location? = null
            for (p in lm.getProviders(true)) {
                val l = lm.getLastKnownLocation(p) ?: continue
                if (best == null || l.time > best.time) best = l
            }
            location = best
        } catch (_: Exception) {
        }
    }

    private fun load(query: String) {
        val gen = ++requestGen
        val q = query.trim()
        val loc = location
        val ctx = applicationContext
        val favs = if (q.isEmpty()) App.favoriteStops.toList() else emptyList()
        Api.bg({
            try {
                val arr = Api.searchStops(ctx, q, loc?.latitude, loc?.longitude)
                arr
            } catch (e: Throwable) {
                Api.ensureStops(ctx)
                Api.searchStops(ctx, q, loc?.latitude, loc?.longitude)
            }
        }, { res ->
            if (gen != requestGen || isFinishing || isDestroyed) return@bg
            val arr = res.getOrNull()
            if (arr == null) {
                items.clear()
                adapter.notifyDataSetChanged()
                showEmpty(t(
                    "Nepodařilo se načíst zastávky. Zkontrolujte připojení.",
                    "Failed to load stops. Check your connection."
                ))
                return@bg
            }
            val newItems = mutableListOf<Item>()
            if (loc != null && mode != "departure") {
                newItems.add(Item(geo = true, name = t("Moje poloha", "My location"), lat = loc.latitude, lon = loc.longitude, accuracy = loc.accuracy))
            }
            if (q.isEmpty()) {
                for (f in favs) {
                    newItems.add(Item(id = f.id, name = f.name, lat = f.lat, lon = f.lon, isFavorite = true))
                }
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("id")
                if (q.isEmpty() && favs.any { f -> f.id == id }) continue
                val dist = if (q.isEmpty() && o.has("dist") && !o.isNull("dist")) o.optDouble("dist") else null
                newItems.add(
                    Item(
                        id = id,
                        name = o.optString("name"),
                        lat = o.optDouble("lat"),
                        lon = o.optDouble("lon"),
                        distM = dist,
                        lines = emptyList(),
                        isFavorite = App.isFavoriteStop(id)
                    )
                )
            }
            items.clear()
            items.addAll(newItems)
            adapter.notifyDataSetChanged()
            if (items.isEmpty()) {
                showEmpty(
                    if (q.isEmpty()) t("Zadejte název zastávky", "Enter stop name")
                    else t("Žádná zastávka nenalezena", "No stop found")
                )
            } else {
                emptyView.visibility = View.GONE
            }
        })
    }

    private fun showEmpty(msg: String) {
        emptyView.text = msg
        emptyView.visibility = View.VISIBLE
    }

    private fun select(item: Item) {
        val name = if (item.geo) geoString(item.lat, item.lon) else item.name
        val data = Intent().apply {
            putExtra(RESULT_NAME, name)
            putExtra(RESULT_ID, item.id)
            putExtra(RESULT_LAT, item.lat)
            putExtra(RESULT_LON, item.lon)
            putExtra(RESULT_IS_GEO, item.geo)
        }
        setResult(RESULT_OK, data)
        finish()
    }

    private fun geoString(lat: Double, lon: Double): String {
        return sexagesimal(lat, "N", "S") + " " + sexagesimal(lon, "E", "W")
    }

    private fun sexagesimal(v: Double, pos: String, neg: String): String {
        val a = kotlin.math.abs(v)
        val deg = a.toInt()
        val remMin = (a - deg) * 60.0
        val min = remMin.toInt()
        val sec = (remMin - min) * 60.0
        var secStr = String.format(Locale.US, "%.4f", sec)
        secStr = secStr.trimEnd('0').trimEnd('.')
        if (secStr.isEmpty()) secStr = "0"
        return String.format(Locale.US, "%d°%d'%s\"%s", deg, min, secStr, if (v >= 0) pos else neg)
    }

    private fun fmtDist(m: Double): String {
        return if (m >= 1000.0) String.format(Locale.US, "%.1f km", m / 1000.0) else String.format(Locale.US, "%.0f m", m)
    }

    private inner class StopAdapter : RecyclerView.Adapter<StopAdapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val pin: android.widget.TextView = v.findViewWithTag("pin")
            val name: android.widget.TextView = v.findViewWithTag("name")
            val dist: android.widget.TextView = v.findViewWithTag("dist")
            val heart: android.widget.TextView = v.findViewWithTag("heart")
            val row: LinearLayout = v as LinearLayout
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 56f))
                setPadding(Ui.dp(ctx, 16f), 0, Ui.dp(ctx, 8f), 0)
                isClickable = true
            }
            val pin = Ui.iconView(ctx, Icons.PIN, 20f, Colors.BLUE).apply {
                tag = "pin"
                layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 22f), Ui.dp(ctx, 22f)).apply { marginEnd = Ui.dp(ctx, 14f) }
            }
            val name = Ui.tv(ctx, "", 17f, Colors.BLACK, Ui.semibold(ctx)).apply {
                tag = "name"
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val dist = Ui.tv(ctx, "", 14f, Colors.GRAY, Ui.regular(ctx)).apply {
                tag = "dist"
                setPadding(Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 4f), 0)
            }
            val heart = Ui.iconView(ctx, Icons.HEART, 19f, Colors.LIGHT_GRAY).apply {
                tag = "heart"
                setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 10f), Ui.dp(ctx, 6f), Ui.dp(ctx, 10f))
                isClickable = true
            }
            row.addView(pin)
            row.addView(name)
            row.addView(dist)
            row.addView(heart)
            return VH(row)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val ctx = holder.row.context
            val item = items[position]
            holder.pin.text = if (item.geo) String(Character.toChars(0xf14c)) else String(Character.toChars(Icons.PIN))
            holder.name.text = if (item.geo) {
                ctx.t("Moje poloha (± %.0fm)", "My location (± %.0fm)").format(item.accuracy)
            } else item.name
            if (item.distM != null && item.distM >= 0) {
                holder.dist.text = fmtDist(item.distM)
                holder.dist.visibility = View.VISIBLE
            } else {
                holder.dist.visibility = View.GONE
            }
            val fav = !item.geo && App.isFavoriteStop(item.id)
            holder.heart.visibility = if (item.geo) View.GONE else View.VISIBLE
            holder.heart.text = String(Character.toChars(if (fav) Icons.HEART_FILLED else Icons.HEART))
            holder.heart.setTextColor(if (fav) Colors.BLUE else Colors.LIGHT_GRAY)
            holder.heart.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setOnClickListener
                val it = items.getOrNull(pos) ?: return@setOnClickListener
                if (it.geo) return@setOnClickListener
                App.toggleFavoriteStop(StopSel(it.name, it.id, it.lat, it.lon))
                items[pos] = it.copy(isFavorite = App.isFavoriteStop(it.id))
                if (edit.text.isNullOrEmpty()) {
                    load("")
                } else {
                    notifyItemChanged(pos)
                }
            }
            holder.row.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) select(items[pos])
            }
        }

        override fun getItemCount(): Int = items.size
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_TITLE = "title"
        const val RESULT_NAME = "name"
        const val RESULT_ID = "id"
        const val RESULT_LAT = "lat"
        const val RESULT_LON = "lon"
        const val RESULT_IS_GEO = "is_geo"
    }
}
