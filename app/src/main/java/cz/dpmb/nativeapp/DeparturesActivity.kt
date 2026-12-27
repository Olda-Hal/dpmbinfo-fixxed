package cz.dpmb.nativeapp

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import android.location.Location
import android.location.LocationManager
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
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.Normalizer
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class DeparturesActivity : AppCompatActivity() {

    private data class StopRow(
        val id: Long,
        val name: String,
        val lat: Double,
        val lon: Double,
        val dist: Double?
    )

    private lateinit var titleView: TextView
    private lateinit var filterBtn: TextView
    private lateinit var addGroupBtn: TextView
    private lateinit var phase1Wrap: LinearLayout
    private lateinit var groupsContainer: LinearLayout
    private lateinit var heartBtn: TextView
    private lateinit var refreshBtn: TextView
    private lateinit var searchBox: LinearLayout
    private lateinit var searchEdit: EditText
    private lateinit var stopsRecycler: RecyclerView
    private lateinit var stopsAdapter: StopsAdapter
    private lateinit var pickerHint: TextView
    private lateinit var departuresScroll: ScrollView
    private lateinit var departuresContainer: LinearLayout
    private lateinit var progress: ProgressBar

    private val stopRows = mutableListOf<StopRow>()
    private var lat: Double? = null
    private var lon: Double? = null
    private var favoritesOnly = false
    private var currentQuery = ""
    private var selectedStop: StopSel? = null
    private var phase = 1
    private var searchGen = 0
    private var departuresGen = 0

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var debounceRunnable: Runnable

    private val autoRefreshRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            val stop = selectedStop
            if (phase == 2 && stop != null) {
                fetchDepartures(stop, showLoading = false)
                handler.postDelayed(this, 30_000L)
            }
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        locate()
        if (phase == 1) loadStops(currentQuery)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)
        debounceRunnable = Runnable { if (phase == 1) loadStops(currentQuery) }
        stopsAdapter = StopsAdapter()
        buildUi()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (phase == 2) {
                    backToPicker()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        updateTopIcons()

        if (!hasLocationPermission()) {
            // Show favorites/hint immediately while the permission dialog is up.
            loadStops("")
            try {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            } catch (_: Exception) {
            }
        } else {
            locate()
            loadStops("")
        }
    }

    override fun onResume() {
        super.onResume()
        updateTopIcons()
        val stop = selectedStop
        if (phase == 2 && stop != null) {
            fetchDepartures(stop, showLoading = false)
            startAutoRefresh()
        }
    }

    override fun onPause() {
        super.onPause()
        stopAutoRefresh()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------------------------------------------------------------- UI

    private fun makeTopIcon(ctx: Context, code: Int): TextView =
        Ui.iconView(ctx, code, 22f, Colors.BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 44f), Ui.dp(ctx, 44f))
            gravity = Gravity.CENTER
        }

    private fun buildUi() {
        val ctx = this
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        setContentView(root)
        Ui.applyInsets(root)

        val topBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 4f), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(ctx, 60f)
            )
        }
        val back = makeTopIcon(ctx, Icons.CHEVRON_LEFT).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            setOnClickListener { onBackAction() }
        }
        topBar.addView(back)

        titleView = Ui.tv(ctx, ctx.t("Aktuální odjezdy", "Current departures"), 24f, Colors.BLACK, Ui.bold(ctx)).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(Ui.dp(ctx, 4f), 0, 0, 0)
        }
        topBar.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        filterBtn = makeTopIcon(ctx, Icons.LIST_FILTER).apply {
            setOnClickListener { toggleFilter() }
        }
        addGroupBtn = makeTopIcon(ctx, Icons.PLUS).apply {
            setOnClickListener { showCreateGroupDialog() }
        }
        heartBtn = makeTopIcon(ctx, Icons.HEART).apply {
            setOnClickListener { toggleSelectedFavorite() }
        }
        refreshBtn = makeTopIcon(ctx, 0xf169).apply {
            visibility = View.GONE
            setOnClickListener {
                selectedStop?.let { fetchDepartures(it, showLoading = false) }
            }
        }
        topBar.addView(filterBtn)
        topBar.addView(addGroupBtn)
        topBar.addView(heartBtn)
        topBar.addView(refreshBtn)
        root.addView(topBar)

        // Search box
        searchBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(Colors.FIELD_BG, Ui.dp(ctx, 12f).toFloat())
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 4f), Ui.dp(ctx, 12f), Ui.dp(ctx, 4f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(Ui.dp(ctx, 12f), Ui.dp(ctx, 4f), Ui.dp(ctx, 12f), Ui.dp(ctx, 8f))
            }
        }
        searchBox.addView(Ui.iconView(ctx, Icons.SEARCH, 20f, Colors.BLUE))
        searchEdit = EditText(ctx).apply {
            background = null
            hint = ctx.t("Zadejte zastávku", "Enter stop")
            setHintTextColor(Colors.LIGHT_GRAY)
            setTextColor(Colors.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Ui.regular(ctx)
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            isSingleLine = true
            includeFontPadding = false
            setPadding(Ui.dp(ctx, 8f), Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 8f))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    handler.removeCallbacks(debounceRunnable)
                    loadStops(currentQuery)
                    true
                } else {
                    false
                }
            }
        }
        searchEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                currentQuery = s?.toString() ?: ""
                handler.removeCallbacks(debounceRunnable)
                if (phase == 1) handler.postDelayed(debounceRunnable, 150L)
            }
        })
        searchBox.addView(searchEdit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(searchBox)

        val content = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(content)

        phase1Wrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        groupsContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        phase1Wrap.addView(
            groupsContainer,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        stopsRecycler = RecyclerView(ctx).apply {
            layoutManager = LinearLayoutManager(ctx)
            adapter = stopsAdapter
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        phase1Wrap.addView(stopsRecycler)
        content.addView(phase1Wrap)

        pickerHint = Ui.tv(ctx, "", 15f, Colors.GRAY, Ui.regular(ctx)).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 24f), Ui.dp(ctx, 24f), Ui.dp(ctx, 24f), Ui.dp(ctx, 24f))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        content.addView(pickerHint)

        progress = ProgressBar(ctx).apply {
            indeterminateTintList = ColorStateList.valueOf(Colors.BLUE)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        content.addView(progress)

        departuresScroll = ScrollView(ctx).apply {
            visibility = View.GONE
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        departuresContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, Ui.dp(ctx, 16f))
        }
        departuresScroll.addView(
            departuresContainer,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        content.addView(departuresScroll)
    }

    private fun onBackAction() {
        if (phase == 2) backToPicker() else finish()
    }

    private fun updateTopIcons() {
        filterBtn.visibility = if (phase == 1) View.VISIBLE else View.GONE
        addGroupBtn.visibility = if (phase == 1) View.VISIBLE else View.GONE
        addGroupBtn.alpha = if (App.favoriteStops.size >= 1) 1f else 0.45f
        refreshBtn.visibility = if (phase == 2) View.VISIBLE else View.GONE
        filterBtn.alpha = if (favoritesOnly) 1f else 0.45f
        val stop = selectedStop
        val fav = stop != null && App.isFavoriteStop(stop.id)
        heartBtn.text = String(Character.toChars(if (fav) Icons.HEART_FILLED else Icons.HEART))
        heartBtn.alpha = if (stop != null) 1f else 0.45f
    }

    private fun toggleFilter() {
        favoritesOnly = !favoritesOnly
        updateTopIcons()
        if (phase == 2) backToPicker() else loadStops(currentQuery)
    }

    private fun toggleSelectedFavorite() {
        val stop = selectedStop ?: return
        App.toggleFavoriteStop(stop)
        updateTopIcons()
        if (phase == 2) {
            Ui.toast(
                this,
                if (App.isFavoriteStop(stop.id)) t("Přidáno mezi oblíbené", "Added to favorites")
                else t("Odebráno z oblíbených", "Removed from favorites")
            )
        } else if (favoritesOnly) {
            loadStops(currentQuery)
        } else {
            stopsAdapter.notifyDataSetChanged()
        }
    }

    private fun showCreateGroupDialog() {
        if (App.favoriteStops.isEmpty()) {
            Ui.toast(
                this,
                t("Nejdřív si přidejte oblíbené zastávky", "Add some favorite stops first")
            )
            return
        }
        val ctx = this
        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 20f), Ui.dp(ctx, 8f), Ui.dp(ctx, 20f), Ui.dp(ctx, 8f))
        }
        val nameEdit = EditText(ctx).apply {
            hint = ctx.t("Název skupiny (nepovinné)", "Group name (optional)")
            setHintTextColor(Colors.LIGHT_GRAY)
            setTextColor(Colors.BLACK)
            setTextSize(15f)
            typeface = Ui.regular(ctx)
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            background = Ui.roundRect(Colors.FIELD_BG, Ui.dp(ctx, 10f).toFloat())
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
        }
        content.addView(nameEdit, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        content.addView(
            Ui.tv(ctx, ctx.t("Vyberte až 3 zastávky", "Choose up to 3 stops"), 13f, Colors.GRAY, Ui.regular(ctx)).apply {
                setPadding(0, Ui.dp(ctx, 10f), 0, Ui.dp(ctx, 2f))
            }
        )
        val checks = mutableListOf<CheckBox>()
        val favs = App.favoriteStops.toList()
        var onChecksChanged: (() -> Unit)? = null
        for (f in favs) {
            val cb = CheckBox(ctx).apply {
                text = f.name
                textSize = 15f
                setTextColor(Colors.BLACK)
                typeface = Ui.regular(ctx)
                buttonTintList = ColorStateList.valueOf(Colors.RED)
                setOnCheckedChangeListener { _, checked ->
                    if (checked && checks.count { it.isChecked } > 3) {
                        setChecked(false)
                        Ui.toast(ctx, ctx.t("Skupina může mít nejvýše 3 zastávky", "A group can have at most 3 stops"))
                    }
                    onChecksChanged?.invoke()
                }
            }
            checks.add(cb)
            content.addView(cb)
        }
        val scroll = ScrollView(ctx).apply { addView(content) }
        val dialog = AlertDialog.Builder(ctx)
            .setTitle(ctx.t("Nová skupina zastávek", "New stop group"))
            .setView(scroll)
            .setPositiveButton(ctx.t("Vytvořit", "Create"), null)
            .setNegativeButton(ctx.t("Zrušit", "Cancel"), null)
            .create()
        dialog.setOnShowListener {
            val createBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            fun sync() {
                createBtn.isEnabled = checks.any { it.isChecked }
            }
            onChecksChanged = { sync() }
            sync()
            createBtn.setOnClickListener {
                val selected = favs.filterIndexed { i, _ -> checks[i].isChecked }
                if (selected.isEmpty()) {
                    Ui.toast(ctx, ctx.t("Vyberte alespoň jednu zastávku", "Choose at least one stop"))
                    return@setOnClickListener
                }
                App.addFavoriteGroup(nameEdit.text.toString().trim(), selected)
                updateTopIcons()
                renderGroups()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun renderGroups() {
        if (!::groupsContainer.isInitialized) return
        groupsContainer.removeAllViews()
        val q = currentQuery.trim()
        if (phase != 1 || q.isNotEmpty() || App.favoriteGroups.isEmpty()) {
            groupsContainer.visibility = View.GONE
            return
        }
        val ctx = this
        groupsContainer.visibility = View.VISIBLE
        groupsContainer.addView(
            Ui.tv(ctx, ctx.t("Skupiny zastávek", "Stop groups"), 14f, Colors.GRAY, Ui.semibold(ctx)).apply {
                setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 8f), Ui.dp(ctx, 16f), Ui.dp(ctx, 4f))
            }
        )
        for (g in App.favoriteGroups.toList()) {
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 10f), Ui.dp(ctx, 10f), Ui.dp(ctx, 10f))
                background = RippleDrawable(ColorStateList.valueOf(0x22000000), null, null)
                isClickable = true
            }
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(Ui.tv(ctx, g.name, 16f, Colors.BLACK, Ui.bold(ctx)))
            texts.addView(Ui.tv(ctx, g.stops.joinToString(" · ") { it.name }, 13f, Colors.GRAY, Ui.regular(ctx)).apply {
                setPadding(0, Ui.dp(ctx, 2f), 0, 0)
            })
            card.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val del = Ui.iconView(ctx, Icons.CLOSE, 16f, Colors.GRAY).apply {
                setPadding(Ui.dp(ctx, 10f), Ui.dp(ctx, 10f), Ui.dp(ctx, 8f), Ui.dp(ctx, 10f))
                isClickable = true
                setOnClickListener {
                    AlertDialog.Builder(ctx)
                        .setTitle(ctx.t("Smazat skupinu", "Delete group"))
                        .setMessage(ctx.t("Opravdu smazat skupinu %s?", "Really delete group %s?").format(g.name))
                        .setPositiveButton(ctx.t("Smazat", "Delete")) { _, _ ->
                            App.deleteFavoriteGroup(g.id)
                            renderGroups()
                        }
                        .setNegativeButton(ctx.t("Zrušit", "Cancel"), null)
                        .show()
                }
            }
            card.addView(del)
            card.setOnClickListener {
                val i = Intent(ctx, GroupDeparturesActivity::class.java)
                i.putExtra(GroupDeparturesActivity.EXTRA_TITLE, g.name)
                i.putExtra(GroupDeparturesActivity.EXTRA_STOPS_JSON, GroupDeparturesActivity.stopsJson(g.stops))
                ctx.startActivity(i)
            }
            groupsContainer.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            groupsContainer.addView(Ui.divider(ctx))
        }
        groupsContainer.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, Ui.dp(ctx, 6f)) })
    }

    // ---------------------------------------------------------- location

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun locate() {
        if (!hasLocationPermission()) return
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
            var best: Location? = null
            val providers = try {
                lm.getProviders(true)
            } catch (_: Exception) {
                listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            }
            for (p in providers) {
                val loc = try {
                    lm.getLastKnownLocation(p)
                } catch (_: SecurityException) {
                    null
                } catch (_: Exception) {
                    null
                }
                if (loc != null && (best == null || loc.time > best.time)) best = loc
            }
            if (best != null) {
                lat = best.latitude
                lon = best.longitude
            }
        } catch (_: Exception) {
        }
    }

    // -------------------------------------------------------- stop loader

    private fun loadStops(query: String) {
        if (phase != 1) return
        val gen = ++searchGen
        val q = query.trim()
        val qn = norm(q)
        val la = lat
        val lo = lon
        renderGroups()

        if (favoritesOnly) {
            val favs = App.favoriteStops.map { f ->
                StopRow(f.id, f.name, f.lat, f.lon, distBetween(la, lo, f.lat, f.lon))
            }.filter { qn.isEmpty() || norm(it.name).contains(qn) }
            renderStops(
                favs,
                if (favs.isEmpty()) t("Žádné oblíbené zastávky", "No favorite stops") else ""
            )
            return
        }

        progress.visibility = View.VISIBLE
        pickerHint.visibility = View.GONE
        val appCtx = applicationContext
        Api.bg({
            try {
                Api.searchStops(appCtx, q, la, lo)
            } catch (_: ApiError) {
                Api.ensureStops(appCtx)
                Api.searchStops(appCtx, q, la, lo)
            }
        }, onMain@{ res ->
            if (isFinishing || isDestroyed) return@onMain
            if (gen != searchGen || phase != 1) return@onMain
            progress.visibility = View.GONE
            res.onSuccess { arr ->
                val rows = mutableListOf<StopRow>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val d = if (o.has("dist") && !o.isNull("dist")) o.optDouble("dist", 0.0) else null
                    rows.add(
                        StopRow(
                            id = o.optLong("id"),
                            name = o.optString("name"),
                            lat = o.optDouble("lat", 0.0),
                            lon = o.optDouble("lon", 0.0),
                            dist = d
                        )
                    )
                }
                renderStops(rows, if (rows.isEmpty()) t("Žádné zastávky nenalezeny", "No stops found") else "")
            }.onFailure { err ->
                stopRows.clear()
                stopsAdapter.notifyDataSetChanged()
                pickerHint.text = t("Nepodařilo se načíst zastávky", "Failed to load stops") +
                    (err.message?.let { "\n$it" } ?: "")
                pickerHint.visibility = View.VISIBLE
            }
        })
    }

    private fun renderStops(rows: List<StopRow>, hint: String) {
        progress.visibility = View.GONE
        stopRows.clear()
        stopRows.addAll(rows)
        stopsAdapter.notifyDataSetChanged()
        renderGroups()
        if (hint.isNotEmpty()) {
            pickerHint.text = hint
            pickerHint.visibility = View.VISIBLE
        } else {
            pickerHint.visibility = View.GONE
        }
    }

    private fun formatDist(d: Double): String =
        if (d >= 1000.0) String.format(Locale.US, "%.1f km", d / 1000.0)
        else String.format(Locale.US, "%.0f m", d)

    private fun norm(s: String): String {
        val nfd = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return nfd.replace(Regex("\\p{M}+"), "")
    }

    private fun distBetween(la1: Double?, lo1: Double?, la2: Double, lo2: Double): Double? {
        if (la1 == null || lo1 == null) return null
        val r = 6371000.0
        val p1 = Math.toRadians(la1)
        val p2 = Math.toRadians(la2)
        val dp = Math.toRadians(la2 - la1)
        val dl = Math.toRadians(lo2 - lo1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    private fun toggleFavorite(item: StopRow, position: Int) {
        App.toggleFavoriteStop(StopSel(item.name, item.id, item.lat, item.lon))
        if (phase != 1) {
            updateTopIcons()
        } else if (favoritesOnly) {
            loadStops(currentQuery)
        } else if (position in stopRows.indices) {
            stopsAdapter.notifyItemChanged(position)
        }
    }

    private fun openStop(item: StopRow) {
        selectedStop = StopSel(item.name, item.id, item.lat, item.lon)
        enterPhase2()
    }

    // ------------------------------------------------------------ phase 2

    private fun enterPhase2() {
        val stop = selectedStop ?: return
        phase = 2
        currentQuery = searchEdit.text?.toString() ?: ""
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(searchEdit.windowToken, 0)
            searchEdit.clearFocus()
        } catch (_: Exception) {
        }
        titleView.text = stop.name
        searchBox.visibility = View.GONE
        phase1Wrap.visibility = View.GONE
        pickerHint.visibility = View.GONE
        departuresScroll.visibility = View.VISIBLE
        departuresContainer.removeAllViews()
        updateTopIcons()
        fetchDepartures(stop, showLoading = true)
        startAutoRefresh()
    }

    private fun backToPicker() {
        phase = 1
        selectedStop = null
        departuresGen++
        stopAutoRefresh()
        progress.visibility = View.GONE
        titleView.text = t("Aktuální odjezdy", "Current departures")
        searchBox.visibility = View.VISIBLE
        departuresScroll.visibility = View.GONE
        phase1Wrap.visibility = View.VISIBLE
        departuresContainer.removeAllViews()
        updateTopIcons()
        loadStops(currentQuery)
    }

    private fun startAutoRefresh() {
        handler.removeCallbacks(autoRefreshRunnable)
        handler.postDelayed(autoRefreshRunnable, 30_000L)
    }

    private fun stopAutoRefresh() {
        handler.removeCallbacks(autoRefreshRunnable)
    }

    private fun fetchDepartures(stop: StopSel, showLoading: Boolean) {
        val gen = ++departuresGen
        if (showLoading) {
            progress.visibility = View.VISIBLE
            departuresContainer.removeAllViews()
        }
        Api.bg({ Api.getDepartures(stop.id, 0) }, onMain@{ res ->
            if (isFinishing || isDestroyed) return@onMain
            if (gen != departuresGen || phase != 2 || selectedStop?.id != stop.id) return@onMain
            progress.visibility = View.GONE
            res.onSuccess { json ->
                val savedY = departuresScroll.scrollY
                val parsed = try {
                    DeparturesResponse.parse(json)
                } catch (_: Exception) {
                    null
                }
                if (parsed != null) {
                    renderDepartures(parsed)
                    if (!showLoading) {
                        departuresScroll.post { departuresScroll.scrollTo(0, savedY) }
                    }
                } else {
                    renderDeparturesError(t("Nepodařilo se načíst odjezdy", "Failed to load departures"), stop)
                }
            }.onFailure { err ->
                renderDeparturesError(
                    t("Nepodařilo se načíst odjezdy", "Failed to load departures") +
                        (err.message?.let { ": $it" } ?: ""),
                    stop
                )
            }
        })
    }

    private fun renderDepartures(resp: DeparturesResponse) {
        val ctx = this
        departuresContainer.removeAllViews()
        if (resp.message.isNotBlank()) {
            departuresContainer.addView(
                Ui.tv(ctx, resp.message, 14f, Colors.ALERT_TEXT, Ui.medium(ctx)).apply {
                    setPadding(Ui.dp(ctx, 14f), Ui.dp(ctx, 10f), Ui.dp(ctx, 14f), Ui.dp(ctx, 10f))
                    background = Ui.roundRect(Colors.ALERT_BG, Ui.dp(ctx, 8f).toFloat())
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(Ui.dp(ctx, 14f), Ui.dp(ctx, 10f), Ui.dp(ctx, 14f), Ui.dp(ctx, 6f))
                }
            )
        }
        var total = 0
        for (group in resp.postList) {
            if (group.departures.isEmpty()) continue
            total += group.departures.size
            if (group.name.isNotBlank()) {
                departuresContainer.addView(
                    Ui.tv(ctx, group.name, 15f, Colors.BLACK, Ui.bold(ctx)).apply {
                        setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 14f), Ui.dp(ctx, 16f), Ui.dp(ctx, 6f))
                    }
                )
                departuresContainer.addView(Ui.divider(ctx))
            }
            for (dep in group.departures) {
                departuresContainer.addView(buildDepartureRow(dep))
            }
        }
        if (total == 0 && resp.message.isBlank()) {
            departuresContainer.addView(
                Ui.tv(ctx, t("Žádné odjezdy", "No departures"), 16f, Colors.GRAY, Ui.regular(ctx)).apply {
                    gravity = Gravity.CENTER
                    setPadding(Ui.dp(ctx, 24f), Ui.dp(ctx, 40f), Ui.dp(ctx, 24f), Ui.dp(ctx, 40f))
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
    }

    private fun buildDepartureRow(dep: Departure): View {
        val ctx = this
        val wrapper = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 10f), Ui.dp(ctx, 16f), Ui.dp(ctx, 10f))
            background = RippleDrawable(ColorStateList.valueOf(0x22000000), null, null)
            isClickable = true
        }
        row.addView(Ui.lineBadge(ctx, dep.lineName, 14f))

        val mid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        mid.addView(Ui.tv(ctx, dep.finalStopName, 16f, Colors.BLACK, Ui.regular(ctx)).apply {
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        })

        val tm = dep.timeMark.trim()
        val timeStr: String
        val timeColor: Int
        if (tm == "**") {
            timeStr = ctx.t("právě odjíždí", "departing now")
            timeColor = Colors.RED
        } else if (tm.contains(":")) {
            timeStr = tm
            timeColor = Colors.BLACK
        } else {
            val digits = tm.filter { it.isDigit() }
            timeStr = if (digits.isNotEmpty() && tm.lowercase().contains("min")) ctx.t("za $digits min", "$digits min")
            else if (digits.isNotEmpty() && tm.length <= 3) ctx.t("za $digits min", "$digits min")
            else tm
            timeColor = Colors.BLACK
        }
        mid.addView(Ui.tv(ctx, timeStr, 14f, timeColor, Ui.semibold(ctx)).apply {
            setPadding(0, Ui.dp(ctx, 3f), 0, 0)
        })

        row.addView(mid, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = Ui.dp(ctx, 10f)
            rightMargin = Ui.dp(ctx, 8f)
        })

        val right = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (dep.hasAC) {
            right.addView(Ui.iconView(ctx, 0xf175, 13f, Colors.BLUE).apply {
                setPadding(0, 0, Ui.dp(ctx, 2f), 0)
            })
        }
        if (dep.isLowFloor) {
            right.addView(Ui.iconView(ctx, 0xf18c, 16f, Colors.BLUE))
        }
        if (dep.occupancyPercent != null) {
            right.addView(Ui.tv(ctx, "${dep.occupancyPercent} %", 12f, Colors.GRAY, Ui.regular(ctx)).apply {
                setPadding(Ui.dp(ctx, 4f), 0, 0, 0)
            })
        }
        row.addView(
            right,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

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
            VehicleDetailDialog.show(ctx, vehicle, null)
        }

        wrapper.addView(
            row,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        wrapper.addView(Ui.divider(ctx))
        return wrapper
    }

    private fun renderDeparturesError(msg: String, stop: StopSel) {
        val ctx = this
        departuresContainer.removeAllViews()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(ctx, 24f), Ui.dp(ctx, 40f), Ui.dp(ctx, 24f), Ui.dp(ctx, 24f))
        }
        box.addView(Ui.tv(ctx, msg, 15f, Colors.GRAY, Ui.regular(ctx)).apply {
            gravity = Gravity.CENTER
        })
        val retry = Ui.tv(ctx, t("Zkusit znovu", "Retry"), 15f, Colors.WHITE, Ui.bold(ctx)).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(ctx, 22f), Ui.dp(ctx, 10f), Ui.dp(ctx, 22f), Ui.dp(ctx, 10f))
            background = Ui.roundRect(Colors.BLUE, Ui.dp(ctx, 8f).toFloat())
            setOnClickListener { fetchDepartures(stop, showLoading = true) }
        }
        box.addView(retry, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dp(ctx, 16f) })
        departuresContainer.addView(
            box,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        departuresScroll.scrollTo(0, 0)
    }

    // ------------------------------------------------------------ adapter

    private inner class StopsAdapter : RecyclerView.Adapter<StopsAdapter.VH>() {
        inner class VH(
            itemView: View,
            val row: LinearLayout,
            val name: TextView,
            val heart: TextView,
            val dist: TextView
        ) : RecyclerView.ViewHolder(itemView)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val rootView = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 14f), Ui.dp(ctx, 16f), Ui.dp(ctx, 14f))
                background = RippleDrawable(ColorStateList.valueOf(0x22000000), null, null)
            }
            row.addView(
                Ui.iconView(ctx, Icons.PIN, 20f, Colors.BLUE),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            val name = Ui.tv(ctx, "", 18f, Colors.BLACK, Ui.bold(ctx)).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            row.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = Ui.dp(ctx, 10f)
                rightMargin = Ui.dp(ctx, 8f)
            })
            val heart = Ui.iconView(ctx, Icons.HEART_FILLED, 18f, Colors.BLUE).apply {
                setPadding(Ui.dp(ctx, 4f), Ui.dp(ctx, 4f), Ui.dp(ctx, 4f), Ui.dp(ctx, 4f))
                isClickable = true
            }
            row.addView(heart, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = Ui.dp(ctx, 8f) })
            val dist = Ui.tv(ctx, "", 13f, Colors.LIGHT_GRAY, Ui.regular(ctx))
            row.addView(
                dist,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            rootView.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            rootView.addView(Ui.divider(ctx))
            return VH(rootView, row, name, heart, dist)
        }

        override fun getItemCount(): Int = stopRows.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = stopRows[position]
            holder.name.text = item.name
            holder.dist.text = item.dist?.let { formatDist(it) } ?: ""
            val fav = App.isFavoriteStop(item.id)
            holder.heart.visibility = if (fav) View.VISIBLE else View.GONE
            holder.heart.text = String(Character.toChars(Icons.HEART_FILLED))
            holder.row.setOnClickListener { openStop(item) }
            holder.row.setOnLongClickListener {
                toggleFavorite(item, position)
                true
            }
            holder.heart.setOnClickListener { toggleFavorite(item, position) }
        }
    }
}
