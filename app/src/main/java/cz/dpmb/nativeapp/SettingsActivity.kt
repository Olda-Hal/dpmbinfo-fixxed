package cz.dpmb.nativeapp

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private lateinit var langValueView: TextView
    private lateinit var mapValueView: TextView
    private var langChanged = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        langChanged = savedInstanceState?.getBoolean("langChanged", false) ?: false
        Ui.setupWindow(this)
        buildUi()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("langChanged", langChanged)
    }

    override fun finish() {
        if (langChanged) setResult(RESULT_OK)
        super.finish()
    }

    private fun buildUi() {
        val ctx: Context = this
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
        topBar.addView(Ui.iconView(ctx, Icons.CHEVRON_LEFT, 26f, Colors.BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 44f), Ui.dp(ctx, 44f))
            setOnClickListener { finish() }
        })
        topBar.addView(
            Ui.tv(ctx, t("Nastavení", "Settings"), 24f, Colors.BLACK, Ui.bold(ctx)).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(Ui.dp(ctx, 4f), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(topBar)

        val scroll = ScrollView(ctx).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(scroll)

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(
            container,
            android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        langValueView = addSettingRow(
            container,
            t("Jazyk", "Language"),
            if (App.lang == "cs") "Čeština" else "English"
        ) { showLanguageDialog() }

        mapValueView = addSettingRow(
            container,
            t("Mapa", "Map"),
            mapTypeLabel(currentMapType())
        ) { showMapDialog() }

        addSettingRow(
            container,
            t("Vymazat cache", "Clear cache"),
            ""
        ) { clearCache() }

        container.addView(
            Ui.tv(ctx, t("DPMBinfo 5.0.27 (nativní)", "DPMBinfo 5.0.27 (native)"), 13f, Colors.LIGHT_GRAY, Ui.regular(ctx)).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(ctx, 28f)
                bottomMargin = Ui.dp(ctx, 24f)
            }
        )
    }

    private fun addSettingRow(
        container: LinearLayout,
        label: String,
        initialValue: String,
        onClick: () -> Unit
    ): TextView {
        val ctx: Context = this
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(ctx, 20f), 0, Ui.dp(ctx, 12f), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(ctx, 56f)
            )
            background = RippleDrawable(ColorStateList.valueOf(0x22000000), null, null)
            setOnClickListener { onClick() }
        }
        row.addView(Ui.tv(ctx, label, 16f, Colors.BLACK, Ui.regular(ctx)))
        val valueView = Ui.tv(ctx, initialValue, 15f, Colors.GRAY, Ui.regular(ctx)).apply {
            gravity = Gravity.END
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        row.addView(
            valueView,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = Ui.dp(ctx, 12f)
            }
        )
        row.addView(
            Ui.iconView(ctx, Icons.CHEVRON_RIGHT, 18f, Colors.BLUE),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = Ui.dp(ctx, 4f)
            }
        )
        container.addView(row)
        val divider = Ui.divider(ctx)
        (divider.layoutParams as? LinearLayout.LayoutParams)?.leftMargin = Ui.dp(ctx, 20f)
        container.addView(divider)
        return valueView
    }

    private fun currentMapType(): String = App.prefs.getString("mapType", "normal") ?: "normal"

    private fun mapTypeLabel(v: String): String =
        if (v == "satellite") t("Satelitní", "Satellite") else t("Normální", "Normal")

    private fun showLanguageDialog() {
        if (isFinishing || isDestroyed) return
        val items = arrayOf("Čeština", "English")
        val checked = if (App.lang == "cs") 0 else 1
        AlertDialog.Builder(this)
            .setTitle(t("Jazyk", "Language"))
            .setSingleChoiceItems(items, checked) { dialog, which ->
                dialog.dismiss()
                val code = if (which == 0) "cs" else "en"
                if (App.lang != code) {
                    App.applyLang(code)
                    langChanged = true
                    setResult(RESULT_OK)
                    recreate()
                }
            }
            .setNegativeButton(t("Zrušit", "Cancel"), null)
            .show()
    }

    private fun showMapDialog() {
        if (isFinishing || isDestroyed) return
        val items = arrayOf(t("Normální", "Normal"), t("Satelitní", "Satellite"))
        val checked = if (currentMapType() == "satellite") 1 else 0
        AlertDialog.Builder(this)
            .setTitle(t("Mapa", "Map"))
            .setSingleChoiceItems(items, checked) { dialog, which ->
                val value = if (which == 0) "normal" else "satellite"
                App.prefs.edit().putString("mapType", value).apply()
                mapValueView.text = mapTypeLabel(value)
                dialog.dismiss()
            }
            .setNegativeButton(t("Zrušit", "Cancel"), null)
            .show()
    }

    private fun clearCache() {
        val appCtx = applicationContext
        Api.bg({
            try {
                appCtx.cacheDir?.listFiles()?.forEach { it.deleteRecursively() }
            } catch (_: Exception) {
            }
            try {
                appCtx.filesDir?.listFiles()?.forEach { f ->
                    if (f.isFile) {
                        val n = f.name.lowercase()
                        if (n.endsWith(".json") || n.endsWith(".tsv") || n.endsWith(".meta")) {
                            f.delete()
                        }
                    }
                }
            } catch (_: Exception) {
            }
            try {
                Api.ensureStops(appCtx)
            } catch (_: Exception) {
            }
        }, onMain@{ _ ->
            if (!isFinishing && !isDestroyed) {
                Ui.toast(this, t("Cache vymazána", "Cache cleared"))
            }
        })
    }
}
