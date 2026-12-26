package cz.dpmb.nativeapp

import org.json.JSONObject
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

data class PartOption(val part: Part, val raw: JSONObject)

/** Shared logic for finding earlier/later departures of a single connection leg. */
object ConnectionAlternatives {

    fun parseIso(s: String?): OffsetDateTime? {
        if (s.isNullOrBlank()) return null
        return try {
            OffsetDateTime.parse(s)
        } catch (_: Exception) {
            null
        }
    }

    fun partKey(p: Part): String = p.lineName + "|" + p.departureIso + "|" + p.course

    fun search(from: String, to: String, start: OffsetDateTime, maxCount: Int = 25): MutableList<PartOption> {
        val body = JSONObject()
            .put("from", from)
            .put("to", to)
            .put("dateTime", start.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            .put("lowFloorOnly", false)
            .put("wheelchairAccessibleOnly", false)
            .put("maxCount", maxCount)
            .put("maxTransfers", 0)
            .put("via", JSONObject.NULL)
            .put("returnPath", false)
            .put("isDeparture", true)
        val json = Api.searchConnections(body)
        val out = mutableListOf<PartOption>()
        val arr = json.optJSONArray("connections")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                try {
                    val c = Connection.parse(o)
                    if (c.parts.size != 1) continue
                    val rawPart = o.optJSONArray("parts")?.optJSONObject(0) ?: continue
                    out.add(PartOption(c.parts[0], rawPart))
                } catch (_: Exception) {
                }
            }
        }
        return out
    }

    /** Searches from [start]; when nothing is found (e.g. the time has already passed), tries the next day. */
    fun searchWithNextDayFallback(
        from: String,
        to: String,
        start: OffsetDateTime,
        maxCount: Int = 25
    ): MutableList<PartOption> {
        val first = try {
            search(from, to, start, maxCount)
        } catch (_: Exception) {
            mutableListOf()
        }
        if (first.isNotEmpty()) return first
        return try {
            search(from, to, start.plusDays(1), maxCount)
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun buildFinalList(
        options: MutableList<PartOption>,
        current: PartOption,
        prevArr: OffsetDateTime?,
        nextDep: OffsetDateTime?
    ): MutableList<PartOption> {
        val ck = partKey(current.part)
        if (options.none { partKey(it.part) == ck }) options.add(current)
        val cmp = compareBy<PartOption>({ parseIso(it.part.departureIso) ?: OffsetDateTime.MAX }, { it.part.lineName })
        options.sortWith(cmp)
        val filtered = options.filter { opt ->
            val d = parseIso(opt.part.departureIso)
            val a = parseIso(opt.part.arrivalIso)
            (prevArr == null || d == null || !d.isBefore(prevArr)) &&
                (nextDep == null || a == null || !a.isAfter(nextDep))
        }
        val finalList = if (filtered.isNotEmpty()) filtered.toMutableList() else options.toMutableList()
        if (finalList.none { partKey(it.part) == ck }) {
            finalList.add(current)
            finalList.sortWith(cmp)
        }
        return finalList
    }

    /**
     * Searches a window beyond the loaded options: later than [anchorDep] for dir > 0
     * (with a fallback to the start of the next day) or earlier for dir < 0.
     */
    fun searchBeyond(
        from: String,
        to: String,
        anchorDep: OffsetDateTime,
        dir: Int,
        maxCount: Int = 25
    ): MutableList<PartOption> {
        return if (dir > 0) {
            val next = try {
                search(from, to, anchorDep.plusMinutes(1), maxCount)
            } catch (_: Exception) {
                mutableListOf()
            }
            val later = next.filter { (parseIso(it.part.departureIso)?.isAfter(anchorDep)) == true }.toMutableList()
            if (later.isNotEmpty()) later
            else {
                val nextDayStart = anchorDep.toLocalDate().plusDays(1)
                    .atStartOfDay(anchorDep.offset).toOffsetDateTime()
                try {
                    search(from, to, nextDayStart, maxCount)
                } catch (_: Exception) {
                    mutableListOf()
                }
            }
        } else {
            val prev = try {
                search(from, to, anchorDep.minusHours(4), maxCount)
            } catch (_: Exception) {
                mutableListOf()
            }
            prev.filter { (parseIso(it.part.departureIso)?.isBefore(anchorDep)) == true }.toMutableList()
        }
    }
}
