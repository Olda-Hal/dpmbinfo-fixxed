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

        fun applyLang(l: String) {
            lang = l
            prefs.edit().putString("lang", l).apply()
        }

        fun loadAccounts() {
            accounts = mutableListOf()
            try {
                val arr = JSONArray(prefs.getString("accounts", "[]"))
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    accounts.add(Account(o.optString("email"), o.optString("password")))
                }
            } catch (_: Exception) {
            }
        }

        fun saveAccounts() {
            val arr = JSONArray()
            for (a in accounts) {
                arr.put(JSONObject().put("email", a.email).put("password", a.password))
            }
            prefs.edit().putString("accounts", arr.toString()).apply()
        }

        fun loadFavorites() {
            favoriteStops = mutableListOf()
            try {
                val arr = JSONArray(prefs.getString("favoriteStops", "[]"))
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    favoriteStops.add(FavoriteStop(o.optLong("id"), o.optString("name"), o.optDouble("lat", 0.0), o.optDouble("lon", 0.0)))
                }
            } catch (_: Exception) {
            }
        }

        fun saveFavorites() {
            val arr = JSONArray()
            for (f in favoriteStops) {
                arr.put(JSONObject().put("id", f.id).put("name", f.name).put("lat", f.lat).put("lon", f.lon))
            }
            prefs.edit().putString("favoriteStops", arr.toString()).apply()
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
