package cz.dpmb.nativeapp

import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment

object CachedData {
    var alerts: List<AlertItem> = emptyList()
    var events: List<EventItem> = emptyList()
}

class HomeFragment : Fragment() {

    private var form: SearchFormView? = null
    private var alertsContainer: LinearLayout? = null
    private var eventsContainer: LinearLayout? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx).apply { isFillViewport = true }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 12f), Ui.dp(ctx, 16f), Ui.dp(ctx, 16f))
        }
        alertsContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(alertsContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(ctx, 16f)
        })
        eventsContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(eventsContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(ctx, 16f)
        })
        val f = SearchFormView(ctx, advanced = false).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        form = f
        root.addView(f)
        scroll.addView(root)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        refreshForm()
        loadAlerts()
        loadEvents()
    }

    private fun loadEvents() {
        renderEvents(CachedData.events)
        Api.bg({ EventItem.parse(Api.getEvents()) }, { res ->
            val items = res.getOrNull()
            if (items != null && view != null) {
                CachedData.events = items
                renderEvents(items)
            }
        })
    }

    private fun renderEvents(items: List<EventItem>) {
        val ctx = context ?: return
        val c = eventsContainer ?: return
        c.removeAllViews()
        if (items.isEmpty()) {
            c.visibility = View.GONE
            return
        }
        c.visibility = View.VISIBLE
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(ctx, 6f))
        }
        header.addView(Ui.tv(ctx, ctx.t("Mimořádné události", "Extraordinary events"), 18f, Colors.BLACK, Ui.bold(ctx)).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(Ui.tv(ctx, ctx.t("Zobrazit vše", "Show all"), 14f, Colors.BLUE, Ui.semibold(ctx)).apply {
            setOnClickListener { startActivity(Intent(ctx, EventsActivity::class.java)) }
        })
        c.addView(header)
        for (e in items.take(2)) {
            val card = Ui.card(ctx, 12f, 2f).apply {
                setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = Ui.dp(ctx, 8f)
                }
                isClickable = true
                setOnClickListener { startActivity(Intent(ctx, EventsActivity::class.java)) }
            }
            card.addView(Ui.tv(ctx, e.title, 16f, Colors.BLACK, Ui.semibold(ctx)))
            val sub = listOf(e.place.trim(), e.cause.trim()).filter { it.isNotEmpty() }.joinToString(" · ")
            if (sub.isNotEmpty()) {
                card.addView(Ui.tv(ctx, sub, 13f, Colors.GRAY).apply {
                    setPadding(0, Ui.dp(ctx, 3f), 0, 0)
                })
            }
            val body = Ui.stripHtml(e.text)
            if (body.isNotEmpty()) {
                card.addView(Ui.tv(ctx, body, 13f, Colors.BLACK).apply {
                    setPadding(0, Ui.dp(ctx, 4f), 0, 0)
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
            }
            c.addView(card)
        }
    }

    private fun loadAlerts() {
        renderAlerts(CachedData.alerts)
        Api.bg({ AlertItem.parse(Api.getAlerts()) }, { res ->
            val items = res.getOrNull()
            if (items != null && view != null) {
                CachedData.alerts = items
                renderAlerts(items)
            }
        })
    }

    private fun renderAlerts(items: List<AlertItem>) {
        val ctx = context ?: return
        val c = alertsContainer ?: return
        c.removeAllViews()
        for ((idx, a) in items.withIndex()) {
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                background = Ui.roundRect(Colors.ALERT_BG, Ui.dp(ctx, 16f).toFloat())
                setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 16f), Ui.dp(ctx, 16f), Ui.dp(ctx, 16f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (idx > 0) topMargin = Ui.dp(ctx, 12f)
                }
            }
            val icon = Ui.iconView(ctx, Icons.WARNING, 26f, Colors.ALERT_TEXT).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 28f), Ui.dp(ctx, 28f)).apply { marginEnd = Ui.dp(ctx, 14f) }
            }
            card.addView(icon)
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            if (a.title.isNotBlank()) {
                texts.addView(Ui.tv(ctx, a.title, 16f, Colors.ALERT_TEXT, Ui.bold(ctx)).apply {
                    setPadding(0, 0, 0, Ui.dp(ctx, 4f))
                })
            }
            val msg = Ui.tv(ctx, Ui.htmlSpanned(a.message), 16f, Colors.ALERT_TEXT, Ui.regular(ctx)).apply {
                setLineSpacing(Ui.dp(ctx, 3f).toFloat(), 1f)
                movementMethod = android.text.method.LinkMovementMethod.getInstance()
            }
            texts.addView(msg)
            card.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            c.addView(card)
        }
        c.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
    }

    fun refreshForm() {
        form?.refresh()
    }
}

class SearchFragment : Fragment() {
    private var form: SearchFormView? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 14f), Ui.dp(ctx, 16f), Ui.dp(ctx, 16f))
        }
        root.addView(Ui.tv(ctx, ctx.t("Vyhledat spojení", "Search connections"), 24f, Colors.BLACK, Ui.bold(ctx)).apply {
            setPadding(0, 0, 0, Ui.dp(ctx, 16f))
        })
        val f = SearchFormView(ctx, advanced = true)
        form = f
        root.addView(f, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        scroll.addView(root)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        refreshForm()
    }

    fun refreshForm() {
        form?.refresh()
    }
}

class TravelCardFragment : Fragment() {
    private var accountsContainer: LinearLayout? = null
    private var bottomContainer: LinearLayout? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 14f), Ui.dp(ctx, 16f), Ui.dp(ctx, 16f))
            setBackgroundColor(Colors.WHITE)
        }
        root.addView(Ui.tv(ctx, ctx.t("Přehled šalinkaret", "Travel card overview"), 24f, Colors.BLACK, Ui.bold(ctx)))
        val logo = ImageView(ctx).apply {
            setImageBitmap(BitmapFactory.decodeStream(ctx.assets.open("logos/brno_id_logo.png")))
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 150f)).apply {
                topMargin = Ui.dp(ctx, 48f)
                bottomMargin = Ui.dp(ctx, 24f)
            }
        }
        root.addView(logo)
        accountsContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(accountsContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        bottomContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(bottomContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        refreshAccounts()
        return root
    }

    override fun onResume() {
        super.onResume()
        activity?.let { TicketNotifier.maybeRequestPermission(it) }
        refreshAccounts()
    }

    fun refreshAccounts() {
        val ctx = context ?: return
        val accC = accountsContainer ?: return
        val bot = bottomContainer ?: return
        accC.removeAllViews()
        bot.removeAllViews()
        if (App.accounts.isEmpty()) {
            val info = Ui.tv(
                ctx,
                ctx.t("Přidejte účet pro zobrazení QR kódu", "Add an account to display the QR code"),
                14f, Colors.GRAY, Ui.regular(ctx)
            ).apply {
                gravity = Gravity.CENTER
                setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 14f), Ui.dp(ctx, 12f), Ui.dp(ctx, 14f))
                background = Ui.roundRect(Color.parseColor("#F5F5F5"), Ui.dp(ctx, 12f).toFloat())
            }
            bot.addView(info, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            for (acc in App.accounts.toList()) {
                val card = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.roundRect(Colors.WHITE, Ui.dp(ctx, 12f).toFloat())
                    elevation = Ui.dp(ctx, 2f).toFloat()
                    setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 14f), Ui.dp(ctx, 8f), Ui.dp(ctx, 14f))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = Ui.dp(ctx, 10f)
                    }
                    isClickable = true
                    setOnClickListener {
                        val i = Intent(ctx, BrnoAccountActivity::class.java)
                        i.putExtra(BrnoAccountActivity.EXTRA_EMAIL, acc.email)
                        i.putExtra(BrnoAccountActivity.EXTRA_PASSWORD, acc.password)
                        startActivity(i)
                    }
                }
                card.addView(Ui.tv(ctx, acc.email, 16f, Colors.BLACK, Ui.medium(ctx)).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                card.addView(Ui.tv(ctx, ctx.t("Smazat", "Delete"), 14f, Colors.RED, Ui.semibold(ctx)).apply {
                    setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 8f), Ui.dp(ctx, 8f), Ui.dp(ctx, 8f))
                    setOnClickListener {
                        AlertDialog.Builder(ctx)
                            .setTitle(ctx.t("Smazat účet", "Delete account"))
                            .setMessage(ctx.t("Opravdu chcete smazat účet %s?", "Really delete account %s?").format(acc.email))
                            .setPositiveButton(ctx.t("Smazat", "Delete")) { _, _ ->
                                App.accounts.removeAll { it.email == acc.email }
                                App.saveAccounts()
                                refreshAccounts()
                            }
                            .setNegativeButton(ctx.t("Zrušit", "Cancel"), null)
                            .show()
                    }
                })
                accC.addView(card)
            }
        }
        bot.addView(buildAddButton(ctx))
    }

    private fun buildAddButton(ctx: android.content.Context): View {
        val btn = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(Colors.RED, Ui.dp(ctx, 10f).toFloat())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 48f)).apply {
                topMargin = Ui.dp(ctx, 12f)
            }
            isClickable = true
            setOnClickListener { startActivity(Intent(ctx, BrnoSignInActivity::class.java)) }
        }
        btn.addView(Ui.iconView(ctx, Icons.PLUS, 20f, Colors.WHITE))
        btn.addView(Ui.tv(ctx, ctx.t("Přidat účet", "Add account"), 18f, Colors.WHITE, Ui.bold(ctx)).apply {
            setPadding(Ui.dp(ctx, 8f), 0, 0, 0)
        })
        return btn
    }
}

class MoreFragment : Fragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 16f))
            setBackgroundColor(Colors.WHITE)
        }
        root.addView(Ui.tv(ctx, ctx.t("Více", "More"), 24f, Colors.BLACK, Ui.bold(ctx)).apply {
            setPadding(Ui.dp(ctx, 16f), 0, Ui.dp(ctx, 16f), Ui.dp(ctx, 8f))
        })
        val items = listOf(
            Triple(Icons.BUS, ctx.t("Aktuální odjezdy", "Current departures"), DeparturesActivity::class.java),
            Triple(Icons.ARROW_POINTER, ctx.t("Poloha vozidel", "Vehicle locations"), VehicleMapActivity::class.java),
            Triple(Icons.LIST, ctx.t("Seznam vozidel", "Vehicle list"), VehicleListActivity::class.java),
            Triple(Icons.BOLT, ctx.t("Mimořádné události", "Extraordinary events"), EventsActivity::class.java),
            Triple(Icons.WARNING, ctx.t("Změny v dopravě", "Diversions"), DiversionsActivity::class.java),
            Triple(Icons.GEAR, ctx.t("Nastavení", "Settings"), SettingsActivity::class.java)
        )
        for ((iconCode, label, cls) in items) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 56f))
                setPadding(Ui.dp(ctx, 16f), 0, Ui.dp(ctx, 16f), 0)
                isClickable = true
                val out = android.util.TypedValue()
                if (ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)) setBackgroundResource(out.resourceId)
                setOnClickListener { startActivity(Intent(ctx, cls)) }
            }
            row.addView(Ui.iconView(ctx, iconCode, 22f, Colors.BLUE).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 24f), Ui.dp(ctx, 24f)).apply { marginEnd = Ui.dp(ctx, 18f) }
            })
            row.addView(Ui.tv(ctx, label, 18f, Colors.BLACK, Ui.regular(ctx)).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(Ui.iconView(ctx, Icons.CHEVRON_RIGHT, 20f, Colors.BLUE))
            root.addView(row)
            root.addView(View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 1f)).apply {
                    setMargins(Ui.dp(ctx, 58f), 0, Ui.dp(ctx, 16f), 0)
                }
                setBackgroundColor(Colors.DIVIDER)
            })
        }
        scroll.addView(root)
        return scroll
    }
}
