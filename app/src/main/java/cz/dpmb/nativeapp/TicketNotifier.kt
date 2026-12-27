package cz.dpmb.nativeapp

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** Daily reminder for tickets that expire today or tomorrow. */
object TicketNotifier {
    const val CHANNEL_ID = "ticket_expiry"
    private const val ALARM_REQUEST_CODE = 4101
    private const val NOTIFY_REQUEST_CODE = 4102

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = android.app.NotificationChannel(
                CHANNEL_ID,
                ctx.t("Platnost šalinkarty", "Travel card validity"),
                android.app.NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = ctx.t(
                    "Upozornění na blížící se vypršení šalinkarty",
                    "Reminder before a travel card expires"
                )
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun maybeRequestPermission(activity: android.app.Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (App.accounts.isEmpty()) return
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        if (App.prefs.getBoolean("notifAsked", false)) return
        App.prefs.edit().putBoolean("notifAsked", true).apply()
        try {
            activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), NOTIFY_REQUEST_CODE)
        } catch (_: Exception) {
        }
    }

    fun schedule(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val now = ZonedDateTime.now()
            var next = now.withHour(9).withMinute(0).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val pi = PendingIntent.getBroadcast(
                ctx,
                ALARM_REQUEST_CODE,
                Intent(ctx, TicketExpiryReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), pi)
        } catch (_: Exception) {
        }
    }

    fun checkAndNotify(ctx: Context) {
        ensureChannel(ctx)
        val lang = if (App.lang == "en") "en" else "cs"
        val today = LocalDate.now()
        val nm = NotificationManagerCompat.from(ctx)
        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        for ((_, json) in App.cachedTicketAccounts()) {
            val auth = try {
                BrnoAuthResult.parse(JSONObject(json))
            } catch (_: Exception) {
                continue
            }
            if (auth.result != "OK") continue
            for (ticket in auth.tickets) {
                val to = parseTicketDate(ticket.dateTo) ?: continue
                val days = ChronoUnit.DAYS.between(today, to)
                if (days !in 0L..1L) continue
                val stableId = (ticket.carrierToken + "|" + ticket.productName).hashCode()
                val key = "ticket_notified_" + stableId + "_" + today
                if (App.prefs.getBoolean(key, false)) continue
                if (!canNotify) continue
                val name = if (lang == "en" && ticket.productNameEn.isNotBlank()) ticket.productNameEn else ticket.productName
                val title = if (days == 0L) {
                    if (lang == "cs") "Šalinkarta vyprší dnes" else "Travel card expires today"
                } else {
                    if (lang == "cs") "Šalinkarta vyprší zítra" else "Travel card expires tomorrow"
                }
                val text = if (lang == "cs") {
                    (if (name.isBlank()) "Vaše šalinkarta" else name) + " – platnost do " + fmtTicketDate(ticket.dateTo)
                } else {
                    (if (name.isBlank()) "Your travel card" else name) + " – valid until " + fmtTicketDate(ticket.dateTo)
                }
                val openIntent = Intent(ctx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra("open_tab", "card")
                }
                val pi = PendingIntent.getActivity(
                    ctx,
                    NOTIFY_REQUEST_CODE,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build()
                try {
                    nm.notify(stableId, n)
                    App.prefs.edit().putBoolean(key, true).apply()
                } catch (_: SecurityException) {
                }
            }
        }
    }
}

class TicketExpiryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        try {
            TicketNotifier.schedule(context)
        } catch (_: Exception) {
        }
        if (action == Intent.ACTION_BOOT_COMPLETED || action == null) {
            try {
                TicketNotifier.checkAndNotify(context)
            } catch (_: Exception) {
            }
        }
    }
}
