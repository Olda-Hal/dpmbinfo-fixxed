package cz.dpmb.nativeapp

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class BrnoSignInActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        root.addView(topBar(this, t("Brno iD", "Brno iD")) { finish() })
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@BrnoSignInActivity, 16f), Ui.dp(this@BrnoSignInActivity, 8f), Ui.dp(this@BrnoSignInActivity, 16f), Ui.dp(this@BrnoSignInActivity, 16f))
        }
        val logo = ImageView(this).apply {
            setImageBitmap(BitmapFactory.decodeStream(assets.open("logos/brno_id_logo.png")))
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@BrnoSignInActivity, 90f)).apply {
                bottomMargin = Ui.dp(this@BrnoSignInActivity, 16f)
            }
        }
        content.addView(logo)

        val emailLabel = Ui.tv(this, t("E-mailová adresa:", "E-mail address:"), 14f, Colors.GRAY).apply {
            setPadding(0, Ui.dp(this@BrnoSignInActivity, 8f), 0, Ui.dp(this@BrnoSignInActivity, 4f))
        }
        content.addView(emailLabel)
        val email = EditText(this).apply {
            hint = t("Zadejte e-mail", "Enter e-mail")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setTextSize(17f)
            setTextColor(Colors.BLACK)
            setHintTextColor(Colors.LIGHT_GRAY)
            typeface = Ui.regular(this@BrnoSignInActivity)
            background = Ui.roundRect(Colors.FIELD_BG, Ui.dp(this@BrnoSignInActivity, 10f).toFloat())
            setPadding(Ui.dp(this@BrnoSignInActivity, 14f), Ui.dp(this@BrnoSignInActivity, 12f), Ui.dp(this@BrnoSignInActivity, 14f), Ui.dp(this@BrnoSignInActivity, 12f))
        }
        content.addView(email, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val passLabel = Ui.tv(this, t("Heslo:", "Password:"), 14f, Colors.GRAY).apply {
            setPadding(0, Ui.dp(this@BrnoSignInActivity, 14f), 0, Ui.dp(this@BrnoSignInActivity, 4f))
        }
        content.addView(passLabel)
        val passRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.roundRect(Colors.FIELD_BG, Ui.dp(this@BrnoSignInActivity, 10f).toFloat())
            setPadding(Ui.dp(this@BrnoSignInActivity, 14f), 0, Ui.dp(this@BrnoSignInActivity, 8f), 0)
        }
        val password = EditText(this).apply {
            hint = t("Zadejte heslo", "Enter password")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextSize(17f)
            setTextColor(Colors.BLACK)
            setHintTextColor(Colors.LIGHT_GRAY)
            typeface = Ui.regular(this@BrnoSignInActivity)
            background = null
            setPadding(0, Ui.dp(this@BrnoSignInActivity, 12f), 0, Ui.dp(this@BrnoSignInActivity, 12f))
        }
        var passVisible = false
        val eye = Ui.iconView(this, 0xf137, 20f, Colors.GRAY).apply {
            setPadding(Ui.dp(this@BrnoSignInActivity, 8f), Ui.dp(this@BrnoSignInActivity, 8f), Ui.dp(this@BrnoSignInActivity, 8f), Ui.dp(this@BrnoSignInActivity, 8f))
            isClickable = true
            setOnClickListener {
                passVisible = !passVisible
                val pos = password.selectionEnd
                password.inputType = if (passVisible) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                password.typeface = Ui.regular(this@BrnoSignInActivity)
                password.setSelection(pos.coerceIn(0, password.text.length))
                text = String(Character.toChars(if (passVisible) 0xf136 else 0xf137))
            }
        }
        passRow.addView(password, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        passRow.addView(eye)
        content.addView(passRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val error = Ui.tv(this, "", 14f, Colors.RED).apply {
            setPadding(0, Ui.dp(this@BrnoSignInActivity, 10f), 0, 0)
            visibility = View.GONE
        }
        content.addView(error)

        val progress = ProgressBar(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@BrnoSignInActivity, 12f)
            }
        }
        val btn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.roundRect(Colors.RED, Ui.dp(this@BrnoSignInActivity, 10f).toFloat())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@BrnoSignInActivity, 48f)).apply {
                topMargin = Ui.dp(this@BrnoSignInActivity, 18f)
            }
            isClickable = true
            setOnClickListener {
                val e = email.text.toString().trim()
                val p = password.text.toString()
                if (e.isEmpty() || p.isEmpty()) {
                    error.text = t("Vyplňte e-mail a heslo", "Enter email and password")
                    error.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                error.visibility = View.GONE
                isEnabled = false
                background = Ui.roundRect(Colors.BUTTON_DISABLED, Ui.dp(this@BrnoSignInActivity, 10f).toFloat())
                progress.visibility = View.VISIBLE
                Api.bg({ Api.brnoIdAuth(e, p) }, { res ->
                    if (isFinishing || isDestroyed) return@bg
                    progress.visibility = View.GONE
                    isEnabled = true
                    background = Ui.roundRect(Colors.RED, Ui.dp(this@BrnoSignInActivity, 10f).toFloat())
                    val json = res.getOrNull()
                    if (json == null) {
                        error.text = t("Přihlášení se nezdařilo. Zkontrolujte připojení.", "Sign in failed. Check your connection.")
                        error.visibility = View.VISIBLE
                        return@bg
                    }
                    val auth = BrnoAuthResult.parse(json)
                    when (auth.result) {
                        "OK" -> {
                            val existing = App.accounts.indexOfFirst { it.email.equals(e, ignoreCase = true) }
                            if (existing >= 0) {
                                App.accounts[existing] = Account(e, p)
                            } else {
                                App.accounts.add(Account(e, p))
                            }
                            App.saveAccounts()
                            Ui.toast(this@BrnoSignInActivity, t("Účet přidán", "Account added"))
                            setResult(RESULT_OK)
                            finish()
                        }
                        "BAD_PASSWORD" -> {
                            error.text = t("Nesprávné heslo", "Incorrect password")
                            error.visibility = View.VISIBLE
                        }
                        "NOT_FOUND" -> {
                            error.text = t("Účet nenalezen", "Account not found")
                            error.visibility = View.VISIBLE
                        }
                        "MISSING_VALUES" -> {
                            error.text = t("Vyplňte e-mail a heslo", "Enter email and password")
                            error.visibility = View.VISIBLE
                        }
                        else -> {
                            error.text = t("Přihlášení selhalo (%s)", "Sign in failed (%s)").format(auth.result)
                            error.visibility = View.VISIBLE
                        }
                    }
                })
            }
        }
        btn.addView(Ui.tv(this@BrnoSignInActivity, t("Přihlásit se", "Sign in"), 18f, Colors.WHITE, Ui.bold(this@BrnoSignInActivity)))
        content.addView(progress)
        content.addView(btn)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        Ui.applyInsets(root)
    }
}

class BrnoAccountActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.setupWindow(this)
        val email = intent.getStringExtra(EXTRA_EMAIL) ?: ""
        val password = intent.getStringExtra(EXTRA_PASSWORD) ?: ""
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.WHITE)
        }
        root.addView(topBar(this, t("Šalinkarta", "Travel card")) { finish() })
        val progress = ProgressBar(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = Ui.dp(this@BrnoAccountActivity, 32f)
            }
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@BrnoAccountActivity, 16f), Ui.dp(this@BrnoAccountActivity, 12f), Ui.dp(this@BrnoAccountActivity, 16f), Ui.dp(this@BrnoAccountActivity, 16f))
        }
        scroll.addView(content)
        root.addView(progress)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        Ui.applyInsets(root)

        val cacheKey = "brno_cache_" + email.lowercase()
        fun addDeleteButton(container: LinearLayout) {
            val delete = Ui.tv(this, t("Smazat účet", "Delete account"), 15f, Colors.RED, Ui.semibold(this)).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@BrnoAccountActivity, 18f), 0, Ui.dp(this@BrnoAccountActivity, 8f))
                setOnClickListener {
                    AlertDialog.Builder(this@BrnoAccountActivity)
                        .setTitle(t("Smazat účet", "Delete account"))
                        .setMessage(t("Opravdu chcete smazat účet %s?", "Really delete account %s?").format(email))
                        .setPositiveButton(t("Smazat", "Delete")) { _, _ ->
                            App.accounts.removeAll { it.email.equals(email, ignoreCase = true) }
                            App.saveAccounts()
                            App.prefs.edit().remove(cacheKey).apply()
                            finish()
                        }
                        .setNegativeButton(t("Zrušit", "Cancel"), null)
                        .show()
                }
            }
            container.addView(delete, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        fun renderTickets(auth: BrnoAuthResult, fromCache: Boolean) {
            content.removeAllViews()
            if (fromCache) {
                content.addView(Ui.tv(this, t("Zobrazeny uložené jízdenky (offline).", "Showing saved tickets (offline)."), 13f, Colors.ALERT_TEXT).apply {
                    setPadding(0, 0, 0, Ui.dp(this@BrnoAccountActivity, 8f))
                })
            }
            if (auth.tickets.isEmpty()) {
                content.addView(emptyText(t("Nemáte zakoupenou žádnou jízdenku", "You have no purchased ticket")))
            } else {
                content.addView(Ui.tv(this, t("Vyberte šalinkartu pro zobrazení QR kódu", "Select a travel card to display the QR code"), 14f, Colors.GRAY).apply {
                    setPadding(0, 0, 0, Ui.dp(this@BrnoAccountActivity, 12f))
                })
                val sorted = auth.tickets.sortedWith(compareBy({ ticketState(this, it).kind }, { it.dateFrom }))
                for (ticket in sorted) {
                    val name = if (App.lang == "en" && ticket.productNameEn.isNotBlank()) ticket.productNameEn else ticket.productName
                    val st = ticketState(this, ticket)
                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = Ui.roundRect(Colors.WHITE, Ui.dp(this@BrnoAccountActivity, 12f).toFloat())
                        elevation = Ui.dp(this@BrnoAccountActivity, 2f).toFloat()
                        setPadding(Ui.dp(this@BrnoAccountActivity, 16f), Ui.dp(this@BrnoAccountActivity, 14f), Ui.dp(this@BrnoAccountActivity, 16f), Ui.dp(this@BrnoAccountActivity, 14f))
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = Ui.dp(this@BrnoAccountActivity, 10f)
                        }
                        isClickable = true
                        setOnClickListener { TicketQrDialog.show(this@BrnoAccountActivity, ticket) }
                    }
                    val titleRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    titleRow.addView(Ui.tv(this, name.ifBlank { t("Šalinkarta", "Travel card") }, 17f, Colors.BLACK, Ui.bold(this)).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    titleRow.addView(Ui.tv(this, st.label, 11f, Colors.WHITE, Ui.bold(this)).apply {
                        setPadding(Ui.dp(this@BrnoAccountActivity, 7f), Ui.dp(this@BrnoAccountActivity, 3f), Ui.dp(this@BrnoAccountActivity, 7f), Ui.dp(this@BrnoAccountActivity, 3f))
                        background = Ui.roundRect(st.color, Ui.dp(this@BrnoAccountActivity, 6f).toFloat())
                    })
                    card.addView(titleRow)
                    if (ticket.dateFrom.isNotBlank()) {
                        card.addView(Ui.tv(this, t("Platná od: %s", "Valid from: %s").format(fmtTicketDate(ticket.dateFrom)), 14f, Colors.GRAY).apply {
                            setPadding(0, Ui.dp(this@BrnoAccountActivity, 6f), 0, 0)
                        })
                    }
                    if (ticket.dateTo.isNotBlank()) {
                        card.addView(Ui.tv(this, t("Platná do: %s", "Valid until: %s").format(fmtTicketDate(ticket.dateTo)), 14f, Colors.GRAY).apply {
                            setPadding(0, Ui.dp(this@BrnoAccountActivity, 2f), 0, 0)
                        })
                    }
                    if (st.subtitle.isNotBlank()) {
                        card.addView(Ui.tv(this, st.subtitle, 13f, st.color, Ui.semibold(this)).apply {
                            setPadding(0, Ui.dp(this@BrnoAccountActivity, 4f), 0, 0)
                        })
                    }
                    if (ticket.additionalZones.isNotBlank() && ticket.additionalZones != "[]") {
                        val zones = ticket.additionalZones.replace("[", "").replace("]", "").replace("\"", "")
                        card.addView(Ui.tv(this, t("Doplňkové zóny: %s", "Additional zones: %s").format(zones), 13f, Colors.GRAY).apply {
                            setPadding(0, Ui.dp(this@BrnoAccountActivity, 4f), 0, 0)
                        })
                    }
                    content.addView(card)
                }
            }
            addDeleteButton(content)
        }

        Api.bg({ Api.brnoIdAuth(email, password) }, { res ->
            if (isFinishing || isDestroyed) return@bg
            progress.visibility = View.GONE
            val json = res.getOrNull()
            val cachedJson = App.prefs.getString(cacheKey, null)
            var done = false
            if (json != null) {
                val auth = BrnoAuthResult.parse(json)
                when (auth.result) {
                    "OK" -> {
                        App.prefs.edit().putString(cacheKey, json.toString()).apply()
                        renderTickets(auth, fromCache = false)
                        done = true
                    }
                    "BAD_PASSWORD" -> {
                        content.removeAllViews()
                        content.addView(emptyText(t("Nesprávné heslo k účtu %s.", "Incorrect password for account %s.").format(email)))
                        addDeleteButton(content)
                        done = true
                    }
                    "NOT_FOUND" -> {
                        content.removeAllViews()
                        content.addView(emptyText(t("Účet %s nebyl nalezen.", "Account %s was not found.").format(email)))
                        addDeleteButton(content)
                        done = true
                    }
                    "MISSING_VALUES" -> {
                        content.removeAllViews()
                        content.addView(emptyText(t("Vyplňte e-mail a heslo.", "Enter email and password.")))
                        addDeleteButton(content)
                        done = true
                    }
                }
            }
            if (!done) {
                if (cachedJson != null) {
                    try {
                        val cachedAuth = BrnoAuthResult.parse(org.json.JSONObject(cachedJson))
                        if (cachedAuth.result == "OK") {
                            renderTickets(cachedAuth, fromCache = true)
                            done = true
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            if (!done) {
                content.removeAllViews()
                content.addView(emptyText(t("Nepodařilo se načíst šalinkarty. Zkontrolujte připojení.", "Failed to load travel cards. Check your connection.")))
                addDeleteButton(content)
            }
        })
    }

    private fun emptyText(msg: String): TextView =
        Ui.tv(this, msg, 16f, Colors.GRAY, Ui.regular(this)).apply {
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@BrnoAccountActivity, 16f), Ui.dp(this@BrnoAccountActivity, 32f), Ui.dp(this@BrnoAccountActivity, 16f), Ui.dp(this@BrnoAccountActivity, 16f))
        }

    companion object {
        const val EXTRA_EMAIL = "email"
        const val EXTRA_PASSWORD = "password"
    }
}

data class TicketUiState(val kind: Int, val label: String, val color: Int, val subtitle: String)

fun parseTicketDate(raw: String?): LocalDate? {
    if (raw.isNullOrBlank()) return null
    val s = raw.trim()
    try {
        val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})").find(s)
        if (m != null) return LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
    } catch (_: Exception) {
    }
    val patterns = listOf("dd.MM.yyyy", "d.M.yyyy", "yyyyMMdd", "dd/MM/yyyy")
    for (p in patterns) {
        try {
            return LocalDate.parse(s.take(if (p == "yyyyMMdd") 8 else s.length), DateTimeFormatter.ofPattern(p))
        } catch (_: Exception) {
        }
    }
    return try {
        OffsetDateTime.parse(s).toLocalDate()
    } catch (_: Exception) {
        null
    }
}

fun fmtTicketDate(raw: String): String {
    val d = parseTicketDate(raw)
    return d?.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) ?: raw
}

fun ticketState(ctx: Context, ticket: BrnoTicket): TicketUiState {
    val today = LocalDate.now()
    val from = parseTicketDate(ticket.dateFrom)
    val to = parseTicketDate(ticket.dateTo)
    if (to != null && to.isBefore(today)) {
        return TicketUiState(2, ctx.t("Neplatná", "Invalid"), Colors.RED, ctx.t("Platnost skončila", "Expired"))
    }
    if (from != null && from.isAfter(today)) {
        val days = ChronoUnit.DAYS.between(today, from)
        val sub = when (days) {
            1L -> ctx.t("Začne zítra", "Starts tomorrow")
            else -> ctx.t("Začne za %d dní", "Starts in %d days").format(days)
        }
        return TicketUiState(1, ctx.t("Před platností", "Before validity"), Colors.BLUE, sub)
    }
    if (to != null) {
        val days = ChronoUnit.DAYS.between(today, to)
        val sub = when (days) {
            0L -> ctx.t("Vyprší dnes", "Expires today")
            1L -> ctx.t("Vyprší zítra", "Expires tomorrow")
            else -> ctx.t("Vyprší za %d dní", "Expires in %d days").format(days)
        }
        return TicketUiState(0, ctx.t("Platná", "Active"), Colors.GREEN, sub)
    }
    return TicketUiState(0, ctx.t("Platná", "Active"), Colors.GREEN, "")
}

object TicketQrDialog {
    fun show(activity: Activity, ticket: BrnoTicket) {
        val ctx = activity
        val name = if (App.lang == "en" && ticket.productNameEn.isNotBlank()) ticket.productNameEn else ticket.productName
        val state = ticketState(ctx, ticket)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(ctx, 20f), Ui.dp(ctx, 20f), Ui.dp(ctx, 20f), Ui.dp(ctx, 8f))
        }
        root.addView(Ui.tv(ctx, name.ifBlank { ctx.t("Šalinkarta", "Travel card") }, 18f, Colors.BLACK, Ui.bold(ctx)).apply {
            gravity = Gravity.CENTER
        })
        root.addView(Ui.tv(ctx, state.label + (if (state.subtitle.isNotBlank()) " · " + state.subtitle else ""), 13f, state.color, Ui.semibold(ctx)).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(ctx, 6f), 0, 0)
        })
        root.addView(Ui.tv(ctx, ctx.t("Platná od: %s", "Valid from: %s").format(fmtTicketDate(ticket.dateFrom)) + "\n" +
            ctx.t("Platná do: %s", "Valid until: %s").format(fmtTicketDate(ticket.dateTo)), 14f, Colors.GRAY).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(ctx, 8f), 0, Ui.dp(ctx, 10f))
        })
        root.addView(Ui.tv(
            ctx,
            ctx.t(
                "Pro nepřenosné jízdenky platí níže uvedený QR kód pro kontrolu platnosti jízdního dokladu.",
                "The QR code below is used to check the validity of a non-transferable ticket."
            ),
            13f, Colors.GRAY
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, Ui.dp(ctx, 14f))
        })
        val payload = "eocjmk://" + ticket.carrierToken
        val bmp = try {
            makeQr(payload)
        } catch (e: Exception) {
            null
        }
        if (bmp != null) {
            val qrView = ImageView(ctx).apply {
                setImageBitmap(bmp)
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            var big = false
            root.addView(qrView, LinearLayout.LayoutParams(Ui.dp(ctx, 280f), Ui.dp(ctx, 280f)))
            val zoomToggle = Ui.tv(ctx, ctx.t("Zvětšit kontrolní QR kód", "Enlarge verification QR code"), 13f, Colors.BLUE, Ui.semibold(ctx)).apply {
                gravity = Gravity.CENTER
                setPadding(Ui.dp(ctx, 8f), Ui.dp(ctx, 8f), Ui.dp(ctx, 8f), Ui.dp(ctx, 4f))
                setOnClickListener {
                    big = !big
                    val size = Ui.dp(ctx, if (big) 400f else 280f)
                    val lp = qrView.layoutParams
                    lp.width = size
                    lp.height = size
                    qrView.layoutParams = lp
                    text = if (big) ctx.t("Zmenšit kontrolní QR kód", "Shrink verification QR code") else ctx.t("Zvětšit kontrolní QR kód", "Enlarge verification QR code")
                }
            }
            root.addView(zoomToggle)
        } else {
            root.addView(Ui.tv(ctx, ctx.t("QR kód není k dispozici", "QR code not available"), 15f, Colors.GRAY).apply {
                setPadding(0, Ui.dp(ctx, 30f), 0, Ui.dp(ctx, 30f))
            })
        }
        root.addView(Ui.tv(
            ctx,
            ctx.t(
                "Tímto QR kódem se nelze prokazovat ve vlacích a v regionálních linkách.",
                "This QR code cannot be used during ticket inspections on trains and regional lines."
            ),
            12f, Colors.GRAY
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(ctx, 12f), 0, Ui.dp(ctx, 8f))
        })
        val close = Ui.tv(ctx, ctx.t("Zavřít", "Close"), 17f, Colors.WHITE, Ui.bold(ctx)).apply {
            gravity = Gravity.CENTER
            background = Ui.roundRect(Colors.RED, Ui.dp(ctx, 10f).toFloat())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 46f)).apply {
                topMargin = Ui.dp(ctx, 6f)
            }
        }
        root.addView(close)

        val scroll = ScrollView(ctx).apply { addView(root) }
        val dialog = AlertDialog.Builder(ctx).setView(scroll).create()
        close.setOnClickListener { dialog.dismiss() }
        dialog.show()
        dialog.window?.setLayout((ctx.resources.displayMetrics.widthPixels * 0.9f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun makeQr(payload: String): Bitmap {
        val hints = HashMap<EncodeHintType, Any>()
        hints[EncodeHintType.MARGIN] = 1
        hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        val size = 560
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size, hints)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val offset = y * w
            for (x in 0 until w) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }
}

fun topBar(ctx: Context, title: String, onBack: () -> Unit): View {
    val bar = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 56f))
        setPadding(Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 8f), 0)
    }
    val back = Ui.iconView(ctx, Icons.CHEVRON_LEFT, 24f, Colors.BLUE).apply {
        setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
        isClickable = true
        setOnClickListener { onBack() }
    }
    bar.addView(back)
    bar.addView(Ui.tv(ctx, title, 22f, Colors.BLACK, Ui.bold(ctx)).apply {
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    })
    return bar
}
