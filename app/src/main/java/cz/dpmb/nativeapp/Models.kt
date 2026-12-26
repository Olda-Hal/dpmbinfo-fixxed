package cz.dpmb.nativeapp

import org.json.JSONArray
import org.json.JSONObject

data class AlertItem(
    val alertId: Long,
    val type: Int,
    val title: String,
    val message: String,
    val publishFrom: String,
    val publishTo: String
) {
    companion object {
        fun parse(json: JSONObject): List<AlertItem> {
            val out = mutableListOf<AlertItem>()
            val arr = json.optJSONArray("alerts") ?: return out
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    AlertItem(
                        alertId = o.optLong("alertId"),
                        type = o.optInt("type"),
                        title = o.optString("title"),
                        message = o.optString("message"),
                        publishFrom = o.optString("publishFrom"),
                        publishTo = o.optString("publishTo")
                    )
                )
            }
            return out
        }
    }
}

data class EventItem(
    val number: String,
    val title: String,
    val place: String,
    val cause: String,
    val delay: Int,
    val text: String,
    val validFrom: String,
    val validTo: String,
    val affectedLines: List<String>,
    val lat: Double,
    val lon: Double
) {
    companion object {
        private fun arrStr(o: JSONObject, key: String): List<String> {
            val out = mutableListOf<String>()
            val a = o.optJSONArray(key)
            if (a != null) {
                for (i in 0 until a.length()) out.add(a.optString(i))
            } else {
                val s = o.optString(key)
                if (s.isNotBlank() && s != "null") out.add(s)
            }
            return out
        }

        fun parse(json: JSONObject): List<EventItem> {
            val out = mutableListOf<EventItem>()
            val arr = json.optJSONArray("events") ?: return out
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    EventItem(
                        number = o.optString("number"),
                        title = o.optString("title"),
                        place = o.optString("place"),
                        cause = o.optString("cause"),
                        delay = o.optInt("delay"),
                        text = o.optString("text"),
                        validFrom = o.optString("validFrom"),
                        validTo = o.optString("validTo"),
                        affectedLines = arrStr(o, "affectedLines"),
                        lat = o.optDouble("latitude", 0.0),
                        lon = o.optDouble("longitude", 0.0)
                    )
                )
            }
            return out
        }
    }
}

data class DiversionItem(
    val id: Long,
    val number: String,
    val title: String,
    val validFrom: String,
    val validTo: String,
    val isValid: Boolean,
    val textHtml: String,
    val affectedLines: List<String>,
    val lat: Double,
    val lon: Double
) {
    companion object {
        fun parse(json: JSONObject): List<DiversionItem> {
            val out = mutableListOf<DiversionItem>()
            val arr = json.optJSONArray("diversions") ?: return out
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val lines = mutableListOf<String>()
                val la = o.optJSONArray("affectedLines")
                if (la != null) {
                    for (j in 0 until la.length()) lines.add(la.optString(j))
                }
                out.add(
                    DiversionItem(
                        id = o.optLong("id"),
                        number = o.optString("number"),
                        title = o.optString("title"),
                        validFrom = o.optString("validFrom"),
                        validTo = o.optString("validTo"),
                        isValid = o.optBoolean("isValid", true),
                        textHtml = o.optString("publicTextHtml"),
                        affectedLines = lines,
                        lat = o.optDouble("latitude", 0.0),
                        lon = o.optDouble("longitude", 0.0)
                    )
                )
            }
            return out
        }
    }
}

data class Vehicle(
    val id: Long,
    val lineName: String,
    val lineId: Long,
    val lineType: Int,
    val lat: Double,
    val lon: Double,
    val bearing: Float,
    val serviceName: String,
    val finalStopId: Long,
    val finalStopName: String,
    val isLowFloor: Boolean,
    val delayMinutes: Int,
    val occupancyPercent: Int?,
    val isInactive: Boolean,
    val vehicleType: Int
) {
    companion object {
        fun parse(json: JSONObject): List<Vehicle> {
            val out = mutableListOf<Vehicle>()
            val arr = json.optJSONArray("vehicles") ?: return out
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val occ = if (o.isNull("occupancyPercent")) null else o.optInt("occupancyPercent")
                out.add(
                    Vehicle(
                        id = o.optLong("id"),
                        lineName = if (o.isNull("lineName")) "" else o.optString("lineName"),
                        lineId = o.optLong("lineId"),
                        lineType = o.optInt("lineType"),
                        lat = o.optDouble("latitude", 0.0),
                        lon = o.optDouble("longitude", 0.0),
                        bearing = o.optDouble("bearing", 0.0).toFloat(),
                        serviceName = if (o.isNull("serviceName")) "" else o.optString("serviceName"),
                        finalStopId = o.optLong("finalStopId"),
                        finalStopName = if (o.isNull("finalStopName")) "" else o.optString("finalStopName"),
                        isLowFloor = o.optBoolean("isLowFloor", false),
                        delayMinutes = o.optInt("delayMinutes", 0),
                        occupancyPercent = occ,
                        isInactive = o.optBoolean("isInactive", false),
                        vehicleType = o.optInt("vehicleType", 0)
                    )
                )
            }
            return out
        }
    }
}

data class VehicleEvidence(
    val vehicleId: Long,
    val licensePlate: String,
    val operator: String,
    val depot: String,
    val typeShort: String,
    val typeLong: String,
    val manufacturer: String,
    val year: Int,
    val hasAC: Boolean,
    val hasWifi: Boolean,
    val hasCardPay: Boolean
) {
    companion object {
        fun parseAll(json: JSONObject): Map<Long, VehicleEvidence> {
            val out = HashMap<Long, VehicleEvidence>()
            val arr = json.optJSONArray("vehicles") ?: return out
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("vehicleId")
                out[id] = VehicleEvidence(
                    vehicleId = id,
                    licensePlate = o.optString("licensePlate").let { if (it == "null") "" else it },
                    operator = o.optString("operator"),
                    depot = o.optString("depot"),
                    typeShort = o.optString("typeShort"),
                    typeLong = o.optString("typeLong"),
                    manufacturer = o.optString("manufacturer"),
                    year = o.optInt("year"),
                    hasAC = o.optBoolean("hasAC", false),
                    hasWifi = o.optBoolean("hasWifi", false),
                    hasCardPay = o.optBoolean("hasCardPay", false)
                )
            }
            return out
        }
    }
}

data class RouteStop(
    val stopId: Long,
    val stopName: String,
    val arrivalTime: String,
    val departureTime: String,
    val realArrivalTime: String,
    val realDepartureTime: String,
    val isUsed: Boolean,
    val platform: String,
    val stopMode: String,
    val zone: Int,
    val path: List<Pair<Double, Double>>
)

data class Part(
    val lineName: String,
    val lineId: Long,
    val lineType: Int,
    val course: String,
    val fromStopId: Long,
    val fromStopName: String,
    val toStopId: Long,
    val toStopName: String,
    val departureTime: String,
    val arrivalTime: String,
    val realDepartureTime: String,
    val realArrivalTime: String,
    val departureIso: String,
    val arrivalIso: String,
    val delay: Int,
    val isLowFloor: Boolean,
    val isOnDemand: Boolean,
    val timeLength: String,
    val distance: String,
    val transferDuration: Int,
    val occupancyPercent: Int?,
    val routeFromIndex: Int,
    val routeToIndex: Int,
    val remarks: List<String>,
    val route: List<RouteStop>
)

data class Connection(
    val id: Long,
    val departureTime: String,
    val arrivalTime: String,
    val realDepartureTime: String,
    val realArrivalTime: String,
    val departureIso: String,
    val arrivalIso: String,
    val timeLength: String,
    val distance: String,
    val fromStopName: String,
    val toStopName: String,
    val fromStopId: Long,
    val toStopId: Long,
    val remarks: List<String>,
    val parts: List<Part>,
    val isBrnoZonesOnly: Boolean
) {
    fun hasDelay(): Boolean {
        val d = parts.firstOrNull()?.delay ?: 0
        return d > 0
    }

    fun lineNames(): List<String> = parts.map { it.lineName }

    companion object {
        private fun parseRemarks(o: JSONObject): List<String> {
            val out = mutableListOf<String>()
            val arr = o.optJSONArray("remarks") ?: return out
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val text = r.optString("text")
                if (text.isNotBlank()) out.add(text)
            }
            return out
        }

        private fun parsePart(o: JSONObject): Part {
            val route = mutableListOf<RouteStop>()
            val ra = o.optJSONArray("route")
            if (ra != null) {
                for (i in 0 until ra.length()) {
                    val ro = ra.optJSONObject(i) ?: continue
                    val path = mutableListOf<Pair<Double, Double>>()
                    val pa = ro.optJSONArray("pathToNextStop")
                    if (pa != null) {
                        for (j in 0 until pa.length()) {
                            val pt = pa.optJSONArray(j) ?: continue
                            if (pt.length() >= 2) {
                                path.add(Pair(pt.optDouble(0), pt.optDouble(1)))
                            }
                        }
                    }
                    val platform = if (ro.isNull("platform")) "" else ro.optString("platform")
                    route.add(
                        RouteStop(
                            stopId = ro.optLong("stopId"),
                            stopName = ro.optString("stopName"),
                            arrivalTime = ro.optString("arrivalTime"),
                            departureTime = ro.optString("departureTime"),
                            realArrivalTime = ro.optString("realArrivalTime"),
                            realDepartureTime = ro.optString("realDepartureTime"),
                            isUsed = ro.optBoolean("isUsed", false),
                            platform = platform,
                            stopMode = ro.optString("stopMode"),
                            zone = ro.optInt("zone", 0),
                            path = path
                        )
                    )
                }
            }
            val occ = if (o.isNull("occupancyPercent")) null else o.optInt("occupancyPercent")
            return Part(
                lineName = o.optString("lineName"),
                lineId = o.optLong("lineId"),
                lineType = o.optInt("lineType"),
                course = o.optString("course"),
                fromStopId = o.optLong("fromStopId"),
                fromStopName = o.optString("fromStopName"),
                toStopId = o.optLong("toStopId"),
                toStopName = o.optString("toStopName"),
                departureTime = o.optString("departureTime"),
                arrivalTime = o.optString("arrivalTime"),
                realDepartureTime = o.optString("realDepartureTime"),
                realArrivalTime = o.optString("realArrivalTime"),
                departureIso = o.optString("departureDateTime"),
                arrivalIso = o.optString("arrivalDateTime"),
                delay = o.optInt("delay", 0),
                isLowFloor = o.optBoolean("isLowFloor", false),
                isOnDemand = o.optBoolean("isOnDemand", false),
                timeLength = o.optString("timeLength"),
                distance = o.optString("distance"),
                transferDuration = o.optInt("transferDuration", 0),
                occupancyPercent = occ,
                routeFromIndex = o.optInt("routeFromIndex", 0),
                routeToIndex = o.optInt("routeToIndex", 0),
                remarks = parseRemarks(o),
                route = route
            )
        }

        fun parse(o: JSONObject): Connection {
            val parts = mutableListOf<Part>()
            val pa = o.optJSONArray("parts")
            if (pa != null) {
                for (i in 0 until pa.length()) {
                    pa.optJSONObject(i)?.let { parts.add(parsePart(it)) }
                }
            }
            return Connection(
                id = o.optLong("id"),
                departureTime = o.optString("departureTime"),
                arrivalTime = o.optString("arrivalTime"),
                realDepartureTime = o.optString("realDepartureTime"),
                realArrivalTime = o.optString("realArrivalTime"),
                departureIso = o.optString("departureDateTime"),
                arrivalIso = o.optString("arrivalDateTime"),
                timeLength = o.optString("timeLength"),
                distance = o.optString("distance"),
                fromStopName = o.optString("fromStopName"),
                toStopName = o.optString("toStopName"),
                fromStopId = o.optLong("fromStopId"),
                toStopId = o.optLong("toStopId"),
                remarks = parseRemarks(o),
                parts = parts,
                isBrnoZonesOnly = o.optBoolean("isBrnoZonesOnly", false)
            )
        }
    }
}

data class ConnectionResponse(
    val connections: List<Connection>,
    val result: Int,
    val handle: Long,
    val allowPrevious: Boolean,
    val allowNext: Boolean
) {
    companion object {
        fun parse(json: JSONObject): ConnectionResponse {
            val list = mutableListOf<Connection>()
            val arr = json.optJSONArray("connections")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { list.add(Connection.parse(it)) }
                }
            }
            return ConnectionResponse(
                connections = list,
                result = json.optInt("result", 0),
                handle = json.optLong("handle", 0),
                allowPrevious = json.optBoolean("allowPrevious", false),
                allowNext = json.optBoolean("allowNext", false)
            )
        }
    }
}

data class Departure(
    val lineName: String,
    val finalStopName: String,
    val isLowFloor: Boolean,
    val hasAC: Boolean,
    val timeMark: String,
    val vehicleId: Long,
    val occupancyPercent: Int?
)

data class PostGroup(
    val stopId: Long,
    val postId: Long,
    val name: String,
    val departures: List<Departure>
)

data class DeparturesResponse(
    val stopId: Long,
    val postId: Long,
    val message: String,
    val postList: List<PostGroup>
) {
    companion object {
        fun parse(json: JSONObject): DeparturesResponse {
            val posts = mutableListOf<PostGroup>()
            val arr = json.optJSONArray("postList")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val po = arr.optJSONObject(i) ?: continue
                    val deps = mutableListOf<Departure>()
                    val da = po.optJSONArray("departures")
                    if (da != null) {
                        for (j in 0 until da.length()) {
                            val d = da.optJSONObject(j) ?: continue
                            val occ = if (d.isNull("occupancyPercent")) null else d.optInt("occupancyPercent")
                            deps.add(
                                Departure(
                                    lineName = d.optString("lineName"),
                                    finalStopName = if (d.isNull("finalStopName")) "" else d.optString("finalStopName"),
                                    isLowFloor = d.optBoolean("isLowFloor", false),
                                    hasAC = d.optBoolean("hasAC", false),
                                    timeMark = d.optString("timeMark"),
                                    vehicleId = d.optLong("vehicleId"),
                                    occupancyPercent = occ
                                )
                            )
                        }
                    }
                    posts.add(
                        PostGroup(
                            stopId = po.optLong("stopId"),
                            postId = po.optLong("postId"),
                            name = po.optString("name"),
                            departures = deps
                        )
                    )
                }
            }
            return DeparturesResponse(
                stopId = json.optLong("stopId"),
                postId = json.optLong("postId"),
                message = json.optString("message").let { if (it == "null") "" else it },
                postList = posts
            )
        }
    }
}

data class BrnoTicket(
    val carrierToken: String,
    val productName: String,
    val productNameEn: String,
    val dateFrom: String,
    val dateTo: String,
    val additionalZones: String,
    val shop: String
)

data class BrnoAuthResult(
    val result: String,
    val email: String,
    val firstName: String,
    val lastName: String,
    val tickets: List<BrnoTicket>
) {
    companion object {
        fun parse(json: JSONObject): BrnoAuthResult {
            val tickets = mutableListOf<BrnoTicket>()
            val tpc = json.opt("tickets_per_carrier")
            val list = mutableListOf<JSONObject>()
            when (tpc) {
                is JSONArray -> for (i in 0 until tpc.length()) tpc.optJSONObject(i)?.let { list.add(it) }
                is JSONObject -> {
                    val keys = tpc.keys()
                    while (keys.hasNext()) {
                        tpc.opt(keys.next())?.let { if (it is JSONObject) list.add(it) }
                    }
                }
            }
            for (carrier in list) {
                val token = carrier.optString("carrier_token")
                val ta = carrier.optJSONArray("tickets")
                if (ta != null) {
                    for (i in 0 until ta.length()) {
                        val t = ta.optJSONObject(i) ?: continue
                        val zones = t.opt("additional_zones")?.toString()?.let { if (it == "null") "" else it } ?: ""
                        tickets.add(
                            BrnoTicket(
                                carrierToken = token,
                                productName = t.optString("product_name"),
                                productNameEn = t.optString("product_name_en"),
                                dateFrom = t.optString("date_from"),
                                dateTo = t.optString("date_to"),
                                additionalZones = zones,
                                shop = t.optString("shop")
                            )
                        )
                    }
                }
            }
            return BrnoAuthResult(
                result = json.optString("result"),
                email = json.optString("email"),
                firstName = json.optString("firstname"),
                lastName = json.optString("lastname"),
                tickets = tickets
            )
        }
    }
}

data class StopInfo(val name: String, val lat: Double, val lon: Double)
