package cz.dpmb.nativeapp

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment

class MainActivity : AppCompatActivity() {

    private lateinit var container: FrameLayout
    private val tabs = listOf(
        Triple("home", Icons.HOME, 0),
        Triple("search", Icons.SEARCH, 1),
        Triple("card", Icons.CARD, 2),
        Triple("more", Icons.MORE, 3)
    )
    private val tabItems = mutableListOf<Triple<TextView, TextView, Int>>()
    private var currentTab = 0
    private var shownLang: String = ""
    private val fragments = arrayOfNulls<Fragment>(4)
    private val tags = arrayOf("home", "search", "card", "more")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)
        shownLang = App.lang
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        container = FrameLayout(this).apply {
            id = R.id.container_id
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(container)
        root.addView(buildBottomBar())
        setContentView(root)
        Ui.applyInsets(root)

        if (savedInstanceState != null) {
            currentTab = savedInstanceState.getInt("tab", 0)
            for (i in tags.indices) {
                fragments[i] = supportFragmentManager.findFragmentByTag(tags[i])
            }
        }
        if (intent?.getStringExtra("open_tab") == "card") {
            currentTab = 2
        }
        selectTab(currentTab, false)
    }

    override fun onResume() {
        super.onResume()
        if (shownLang != App.lang) {
            recreate()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getStringExtra("open_tab") == "card") {
            selectTab(2, false)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", currentTab)
    }

    private fun buildBottomBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Colors.WHITE)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@MainActivity, 62f))
        }
        val topDivider = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@MainActivity, 1f))
            setBackgroundColor(Colors.DIVIDER)
        }
        // wrap in vertical container
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        wrap.addView(topDivider)
        wrap.addView(bar)
        val labels = arrayOf(
            t("Domů", "Home"),
            t("Vyhledat", "Search"),
            t("Šalinkarta", "Travel card"),
            t("Více", "More")
        )
        for (i in tabs.indices) {
            val (_, iconCode, _) = tabs[i]
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                isClickable = true
                setOnClickListener { selectTab(i, true) }
            }
            val icon = Ui.iconView(this, iconCode, 24f, Colors.GRAY).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 8f)
                }
            }
            val label = Ui.tv(this, labels[i], 12f, Colors.GRAY, Ui.regular(this)).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 2f)
                }
            }
            item.addView(icon)
            item.addView(label)
            bar.addView(item)
            tabItems.add(Triple(icon, label, i))
        }
        return wrap
    }

    private fun selectTab(index: Int, animate: Boolean) {
        currentTab = index
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        for (i in tags.indices) {
            val existing = fm.findFragmentByTag(tags[i])
            if (i == index) {
                if (existing == null) {
                    val f = when (i) {
                        0 -> HomeFragment()
                        1 -> SearchFragment()
                        2 -> TravelCardFragment()
                        else -> MoreFragment()
                    }
                    fragments[i] = f
                    tx.add(R.id.container_id, f, tags[i])
                } else {
                    tx.show(existing)
                }
            } else if (existing != null) {
                tx.hide(existing)
            }
        }
        tx.commitAllowingStateLoss()
        for (i in tabItems.indices) {
            val (icon, label, _) = tabItems[i]
            val active = i == index
            icon.setTextColor(if (active) Colors.RED else Colors.GRAY)
            label.setTextColor(if (active) Colors.RED else Colors.GRAY)
            label.typeface = if (active) Ui.bold(this) else Ui.regular(this)
        }
        // refresh active form view
        if (index == 0) (fragments[0] as? HomeFragment)?.refreshForm()
        if (index == 1) (fragments[1] as? SearchFragment)?.refreshForm()
        if (index == 2) (fragments[2] as? TravelCardFragment)?.refreshAccounts()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK || data == null) return
        val sel = StopSel(
            name = data.getStringExtra(StopPickerActivity.RESULT_NAME) ?: return,
            id = data.getLongExtra(StopPickerActivity.RESULT_ID, 0),
            lat = data.getDoubleExtra(StopPickerActivity.RESULT_LAT, 0.0),
            lon = data.getDoubleExtra(StopPickerActivity.RESULT_LON, 0.0),
            isGeo = data.getBooleanExtra(StopPickerActivity.RESULT_IS_GEO, false)
        )
        if (requestCode == 1001) {
            SearchState.from = sel
        } else if (requestCode == 1002) {
            SearchState.to = sel
        } else if (requestCode == 1003) {
            SearchState.via = sel
        }
        (fragments[0] as? HomeFragment)?.refreshForm()
        (fragments[1] as? SearchFragment)?.refreshForm()
    }
}
