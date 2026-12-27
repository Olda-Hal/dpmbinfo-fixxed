package cz.dpmb.nativeapp

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences("dpmb", Context.MODE_PRIVATE)
        val savedLang = prefs.getString("lang", null)
        lang = if (savedLang == null) {
            if (Locale.getDefault().language == "cs") "cs" else "en"
        } else {
            savedLang
        }
        loadAccounts()
        loadFavorites()
        TicketNotifier.ensureChannel(this)
        TicketNotifier.schedule(this)
        // background preparation of stop/line cache + line colours
        Api.bg({
            Api.ensureStops(this)
        }, { res ->
            if (res.isSuccess) {
                loadLineColorsAsync()
            }
        })
        loadLineColorsAsync()
    }

    private fun loadLineColorsAsync() {
        Api.bg({
            val obj = Api.getLineColors(this)
            val map = HashMap<String, Pair<Int, Int>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val arr = obj.optJSONArray(k)
                if (arr != null && arr.length() >= 2) {
                    val bg = try {
                        Color.parseColor(arr.getString(0))
                    } catch (_: Exception) {
                        Colors.BLUE
                    }
                    val fg = try {
                        Color.parseColor(arr.getString(1))
                    } catch (_: Exception) {
                        Colors.WHITE
                    }
                    map[k] = Pair(bg, fg)
                }
            }
            map
        }, { res ->
            res.getOrNull()?.let { lineColors = it }
        })
    }

    companion object {
        lateinit var prefs: SharedPreferences
        var lang: String = "cs"
        @Volatile
        var lineColors: Map<String, Pair<Int, Int>> = emptyMap()

        var accounts: MutableList<Account> = mutableListOf()
        var favoriteStops: MutableList<FavoriteStop> = mutableListOf()
        var favoriteGroups: MutableList<FavoriteGroup> = mutableListOf()

        fun applyLang(l: String) {
            lang = l
            prefs.edit().putString("lang", l).apply()
        }

        fun loadAccounts() {
            accounts = mutableListOf()
            try {
                var raw = prefs.getString("accounts_enc", null)
                val migrated = raw == null
                if (raw == null) raw = prefs.getString("accounts", null)
                val plain = SecureStore.decrypt(raw)
                if (plain != null) {
                    val arr = JSONArray(plain)
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        accounts.add(Account(o.optString("email"), o.optString("password")))
                    }
                    if (migrated && raw != null) saveAccounts()
                }
            } catch (_: Exception) {
            }
        }

        fun saveAccounts() {
            val arr = JSONArray()
            for (a in accounts) {
                arr.put(JSONObject().put("email", a.email).put("password", a.password))
            }
            val json = arr.toString()
            val enc = SecureStore.encrypt(json)
            if (enc != null) {
                prefs.edit().putString("accounts_enc", enc).remove("accounts").apply()
            }
            // If the keystore is unavailable we keep the previous stored value
            // instead of falling back to plaintext credentials.
        }

        fun ticketCacheKey(email: String): String = "brno_cache_" + email.lowercase()

        fun getTicketCache(email: String): String? {
            val key = ticketCacheKey(email)
            val raw = prefs.getString(key, null) ?: return null
            if (SecureStore.isEncrypted(raw)) return SecureStore.decrypt(raw)
            // migrate legacy plaintext ticket cache
            val enc = SecureStore.encrypt(raw)
            if (enc != null) prefs.edit().putString(key, enc).apply()
            return raw
        }

        fun putTicketCache(email: String, json: String) {
            val key = ticketCacheKey(email)
            val enc = SecureStore.encrypt(json) ?: return
            prefs.edit().putString(key, enc).apply()
        }

        fun removeTicketCache(email: String) {
            prefs.edit().remove(ticketCacheKey(email)).apply()
        }

        fun cachedTicketAccounts(): List<Pair<String, String>> {
            val out = mutableListOf<Pair<String, String>>()
            val keys = prefs.all.keys
            for (k in keys) {
                if (!k.startsWith("brno_cache_")) continue
                val raw = prefs.getString(k, null) ?: continue
                val json = SecureStore.decrypt(raw) ?: continue
                out.add(Pair(k.removePrefix("brno_cache_"), json))
            }
            return out
        }

        fun loadFavorites() {
            favoriteStops = mutableListOf()
            favoriteGroups = mutableListOf()
            try {
                val arr = JSONArray(prefs.getString("favoriteStops", "[]"))
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    favoriteStops.add(FavoriteStop(o.optLong("id"), o.optString("name"), o.optDouble("lat", 0.0), o.optDouble("lon", 0.0)))
                }
            } catch (_: Exception) {
            }
            try {
                val arr = JSONArray(prefs.getString("favoriteGroups", "[]"))
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val stopsArr = o.optJSONArray("stops") ?: JSONArray()
                    val stops = mutableListOf<FavoriteStop>()
                    for (j in 0 until stopsArr.length()) {
                        val so = stopsArr.optJSONObject(j) ?: continue
                        stops.add(FavoriteStop(so.optLong("id"), so.optString("name"), so.optDouble("lat", 0.0), so.optDouble("lon", 0.0)))
                    }
                    if (stops.isNotEmpty()) {
                        favoriteGroups.add(FavoriteGroup(o.optLong("id"), o.optString("name"), stops))
                    }
                }
            } catch (_: Exception) {
            }
        }

        fun saveFavorites() {
            val arr = JSONArray()
            for (f in favoriteStops) {
                arr.put(JSONObject().put("id", f.id).put("name", f.name).put("lat", f.lat).put("lon", f.lon))
            }
            val groups = JSONArray()
            for (g in favoriteGroups) {
                val stopsArr = JSONArray()
                for (f in g.stops) {
                    stopsArr.put(JSONObject().put("id", f.id).put("name", f.name).put("lat", f.lat).put("lon", f.lon))
                }
                groups.put(JSONObject().put("id", g.id).put("name", g.name).put("stops", stopsArr))
            }
            prefs.edit()
                .putString("favoriteStops", arr.toString())
                .putString("favoriteGroups", groups.toString())
                .apply()
        }

        fun addFavoriteGroup(name: String, stops: List<FavoriteStop>): FavoriteGroup {
            val g = FavoriteGroup(System.currentTimeMillis(), name.ifBlank { stops.joinToString(" · ") { it.name } }, stops.take(3))
            favoriteGroups.add(g)
            saveFavorites()
            return g
        }

        fun deleteFavoriteGroup(id: Long) {
            favoriteGroups.removeAll { it.id == id }
            saveFavorites()
        }

        fun isFavoriteStop(id: Long): Boolean = favoriteStops.any { it.id == id }

        fun toggleFavoriteStop(s: StopSel) {
            if (isFavoriteStop(s.id)) favoriteStops.removeAll { it.id == s.id } else favoriteStops.add(FavoriteStop(s.id, s.name, s.lat, s.lon))
            saveFavorites()
        }
    }
}

data class Account(val email: String, val password: String)
data class FavoriteStop(val id: Long, val name: String, val lat: Double, val lon: Double)
data class FavoriteGroup(val id: Long, val name: String, val stops: List<FavoriteStop>)

data class StopSel(
    val name: String,
    val id: Long = 0,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val isGeo: Boolean = false
)

object SearchState {
    var from: StopSel? = null
    var to: StopSel? = null
    var timeMode: Int = 0 // 0 now, 1 depart at, 2 arrive at
    var timeMillis: Long = 0L
    var lowFloor: Boolean = false
    var wheelchair: Boolean = false
    var directOnly: Boolean = false
    var via: StopSel? = null
}
