package cz.dpmb.nativeapp

import android.app.Activity
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject

object ConnectionMapLauncher {

    fun open(activity: Activity, queryJson: String, connectionId: Long, originalConnJson: String = "", onBusy: (Boolean) -> Unit = {}) {
        if (queryJson.isBlank() && originalConnJson.isBlank()) {
            Ui.toast(activity, activity.t("Trasu na mapě se nepodařilo načíst", "Failed to load route map"))
            return
        }
        onBusy(true)
        val appCtx = activity.applicationContext
        Api.bg({
            var found: JSONObject? = null
            if (queryJson.isNotBlank()) {
                try {
                    val body = JSONObject(queryJson).put("returnPath", true)
                    val json = Api.searchConnections(body)
                    val arr = json.optJSONArray("connections")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            if (o.optLong("id") == connectionId) {
                                found = o
                                break
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
            var fo = found
            var c: Connection? = null
            if (fo != null) {
                try {
                    c = Connection.parse(fo)
                } catch (_: Exception) {
                    c = null
                }
            }
            var hasPts = c?.parts?.any { p ->
                val r = p.route
                if (r.isEmpty()) false else {
                    val lo = minOf(p.routeFromIndex, p.routeToIndex).coerceIn(0, r.size - 1)
                    val hi = maxOf(p.routeFromIndex, p.routeToIndex).coerceIn(0, r.size - 1)
                    (lo..hi).any { r[it].path.isNotEmpty() }
                }
            } ?: false
            if (!hasPts && originalConnJson.isNotBlank()) {
                try {
                    val orig = JSONObject(originalConnJson)
                    fo = orig
                    c = Connection.parse(orig)
                } catch (_: Exception) {
                }
            }
            fo ?: return@bg null
            val cc = c ?: return@bg null
            if (!hasPts) {
                val ids = ArrayList<Long>()
                for (p in cc.parts) {
                    val r = p.route
                    if (r.isEmpty()) continue
                    val lo = minOf(p.routeFromIndex, p.routeToIndex).coerceIn(0, r.size - 1)
                    val hi = maxOf(p.routeFromIndex, p.routeToIndex).coerceIn(0, r.size - 1)
                    for (i in lo..hi) ids.add(r[i].stopId)
                }
                val coords = try {
                    Api.getStopCoords(appCtx, ids)
                } catch (_: Throwable) {
                    emptyMap<Long, Pair<Double, Double>>()
                }
                val partsArr = fo?.optJSONArray("parts")
                if (partsArr != null && coords.isNotEmpty()) {
                    for (pi in 0 until partsArr.length()) {
                        val po = partsArr.optJSONObject(pi) ?: continue
                        val routeArr = po.optJSONArray("route") ?: continue
                        val rfo = po.optInt("routeFromIndex", 0)
                        val rto = po.optInt("routeToIndex", 0)
                        val lo = minOf(rfo, rto).coerceIn(0, routeArr.length() - 1)
                        val hi = maxOf(rfo, rto).coerceIn(0, routeArr.length() - 1)
                        for (i in lo..hi) {
                            val ro = routeArr.optJSONObject(i) ?: continue
                            val pathArr = JSONArray()
                            val cur = coords[ro.optLong("stopId")]
                            val nxt = if (i < hi) coords[routeArr.optJSONObject(i + 1)?.optLong("stopId") ?: -1] else null
                            if (cur != null) {
                                pathArr.put(JSONArray().put(cur.first).put(cur.second))
                            }
                            if (nxt != null) {
                                pathArr.put(JSONArray().put(nxt.first).put(nxt.second))
                            }
                            ro.put("pathToNextStop", pathArr)
                        }
                    }
                }
            }
            fo.toString()
        }, { res ->
            onBusy(false)
            if (activity.isFinishing || activity.isDestroyed) return@bg
            val found = res.getOrNull()
            if (found == null) {
                Ui.toast(activity, activity.t("Trasu na mapě se nepodařilo načíst", "Failed to load route map"))
            } else {
                val i = Intent(activity, ConnectionMapActivity::class.java)
                i.putExtra("connectionJson", found)
                activity.startActivity(i)
            }
        })
    }
}
