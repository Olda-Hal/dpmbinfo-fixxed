package cz.dpmb.nativeapp

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

object Core {
    init {
        System.loadLibrary("dpmb_core")
    }

    external fun ping(): String
    external fun getAlerts(): String
    external fun getEvents(): String
    external fun getDiversions(): String
    external fun getVehicles(): String
    external fun getEvidence(cacheDir: String): String
    external fun getVehicleHistory(id: String): String
    external fun getDepartures(stopId: String, postId: String): String
    external fun searchConnections(body: String): String
    external fun handleConnections(body: String): String
    external fun prepareStops(cacheDir: String): String
    external fun searchStops(cacheDir: String, query: String, lat: String, lon: String): String
    external fun getLineColors(cacheDir: String): String
    external fun getStopCoords(cacheDir: String, idsCsv: String): String
    external fun getStopInfo(cacheDir: String, stopId: String): String
    external fun brnoIdAuth(email: String, password: String): String
}

class ApiError(message: String) : Exception(message)

object Api {
    private val executor: ExecutorService = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())

    fun <T> bg(work: () -> T, onMain: (Result<T>) -> Unit) {
        executor.execute {
            val res = try {
                Result.success(work())
            } catch (e: Throwable) {
                Result.failure(e)
            }
            main.post { onMain(res) }
        }
    }

    fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    fun cacheDir(ctx: Context): String {
        val d = ctx.filesDir
        if (!d.exists()) d.mkdirs()
        return d.absolutePath
    }

    fun checkError(json: String): String {
        val trimmed = json.trimStart()
        if (trimmed.startsWith("{")) {
            try {
                val obj = JSONObject(trimmed)
                if (obj.has("__error__")) {
                    throw ApiError(obj.optString("__error__"))
                }
            } catch (e: ApiError) {
                throw e
            } catch (_: Exception) {
            }
        }
        if (trimmed.isEmpty()) throw ApiError("Prázdná odpověď serveru")
        return json
    }

    fun getAlerts(): JSONObject = JSONObject(checkError(Core.getAlerts()))
    fun getEvents(): JSONObject = JSONObject(checkError(Core.getEvents()))
    fun getDiversions(): JSONObject = JSONObject(checkError(Core.getDiversions()))
    fun getVehicles(): JSONObject = JSONObject(checkError(Core.getVehicles()))
    fun getDepartures(stopId: Long, postId: Long = 0): JSONObject =
        JSONObject(checkError(Core.getDepartures(stopId.toString(), postId.toString())))
    fun getVehicleHistory(id: Long): JSONObject =
        JSONObject(checkError(Core.getVehicleHistory(id.toString())))
    fun brnoIdAuth(email: String, password: String): JSONObject =
        JSONObject(checkError(Core.brnoIdAuth(email, password)))

    fun ensureStops(ctx: Context): String {
        val res = Core.prepareStops(cacheDir(ctx))
        checkError(res)
        return res
    }

    fun searchStops(ctx: Context, query: String, lat: Double?, lon: Double?): JSONArray {
        val res = Core.searchStops(
            cacheDir(ctx),
            query,
            if (lat != null) lat.toString() else "",
            if (lon != null) lon.toString() else ""
        )
        checkError(res)
        return JSONArray(res)
    }

    fun getStopCoords(ctx: Context, ids: List<Long>): Map<Long, Pair<Double, Double>> {
        if (ids.isEmpty()) return emptyMap()
        val res = Core.getStopCoords(cacheDir(ctx), ids.joinToString(","))
        checkError(res)
        val obj = JSONObject(res)
        val out = HashMap<Long, Pair<Double, Double>>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val arr = obj.optJSONArray(k) ?: continue
            if (arr.length() >= 2) {
                val id = k.toLongOrNull() ?: continue
                out[id] = Pair(arr.optDouble(0), arr.optDouble(1))
            }
        }
        return out
    }

    fun getStopInfo(ctx: Context, stopId: Long): StopInfo? {
        if (stopId <= 0L) return null
        return try {
            val res = Core.getStopInfo(cacheDir(ctx), stopId.toString())
            checkError(res)
            val o = JSONObject(res)
            StopInfo(o.optString("name"), o.optDouble("lat", 0.0), o.optDouble("lon", 0.0))
        } catch (e: Exception) {
            null
        }
    }

    fun getLineColors(ctx: Context): JSONObject {
        val res = Core.getLineColors(cacheDir(ctx))
        checkError(res)
        return JSONObject(res)
    }

    fun getEvidence(ctx: Context): JSONObject {
        val res = Core.getEvidence(cacheDir(ctx))
        checkError(res)
        return JSONObject(res)
    }

    fun searchConnections(body: JSONObject): JSONObject =
        JSONObject(checkError(Core.searchConnections(body.toString())))

    fun handleConnections(body: JSONObject): JSONObject =
        JSONObject(checkError(Core.handleConnections(body.toString())))
}
