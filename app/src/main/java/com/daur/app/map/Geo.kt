package com.daur.app.map

import com.daur.app.data.Pt
import com.daur.app.track.haversine

/** Small GeoJSON builders. Doubles are written with Kotlin's toString, which always uses a dot. */
object Geo {
    const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

    private const val FEAT_C = "{\"type\":\"Feature\",\"properties\":{\"c\":\""

    const val ORANGE = "#FF5A1F"
    const val BLUE = "#2747FF"

    fun point(lat: Double, lng: Double): String =
        """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[$lng,$lat]}}]}"""

    data class Mark(val lat: Double, val lng: Double, val color: String)

    fun marks(list: List<Mark>): String {
        if (list.isEmpty()) return EMPTY
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        list.forEachIndexed { i, m ->
            if (i > 0) sb.append(',')
            sb.append(FEAT_C).append(m.color)
                .append("\"},\"geometry\":{\"type\":\"Point\",\"coordinates\":[").append(m.lng).append(',').append(m.lat).append("]}}")
        }
        sb.append("]}")
        return sb.toString()
    }

    /** One line per segment, all in [color]. */
    fun route(pts: List<Pt>, color: String): String {
        if (pts.size < 2) return EMPTY
        val pieces = ArrayList<Pair<String, List<Pt>>>()
        var cur = ArrayList<Pt>()
        for (p in pts) {
            if (cur.isNotEmpty() && cur.last().s != p.s) {
                if (cur.size >= 2) pieces.add(color to cur)
                cur = ArrayList()
            }
            cur.add(p)
        }
        if (cur.size >= 2) pieces.add(color to cur)
        return lines(pieces)
    }

    /**
     * The route coloured by pace: blue where you were faster than your usual pace on this run,
     * orange where slower, [steady] in between.
     */
    fun paceRoute(pts: List<Pt>, steady: String): String {
        if (pts.size < 2) return EMPTY
        val speed = DoubleArray(pts.size)
        for (i in pts.indices) {
            var a = i
            var b = i
            while (a > 0 && i - a < 3 && pts[a - 1].s == pts[i].s) a--
            while (b < pts.size - 1 && b - i < 3 && pts[b + 1].s == pts[i].s) b++
            var d = 0.0
            for (k in a until b) d += haversine(pts[k].la, pts[k].lo, pts[k + 1].la, pts[k + 1].lo)
            val dt = pts[b].t - pts[a].t
            speed[i] = if (dt > 0) d / dt else pts[i].v.toDouble()
        }
        val moving = speed.filter { it > 0.8 }.sorted()
        val median = if (moving.isEmpty()) 0.0 else moving[moving.size / 2]
        fun cls(v: Double): String = when {
            median <= 0 -> steady
            v > median * 1.06 -> BLUE
            v < median * 0.94 -> ORANGE
            else -> steady
        }

        val pieces = ArrayList<Pair<String, List<Pt>>>()
        var cur = ArrayList<Pt>()
        var curColor = ""
        for (i in 0 until pts.size - 1) {
            val p = pts[i]
            val q = pts[i + 1]
            if (p.s != q.s) {
                if (cur.size >= 2) pieces.add(curColor to cur)
                cur = ArrayList()
                curColor = ""
                continue
            }
            val c = cls((speed[i] + speed[i + 1]) / 2)
            if (c != curColor) {
                if (cur.size >= 2) pieces.add(curColor to cur)
                cur = arrayListOf(p)
                curColor = c
            }
            cur.add(q)
        }
        if (cur.size >= 2) pieces.add(curColor to cur)
        return lines(pieces)
    }

    private fun lines(pieces: List<Pair<String, List<Pt>>>): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        pieces.forEachIndexed { i, (color, list) ->
            if (i > 0) sb.append(',')
            sb.append(FEAT_C).append(color)
                .append("\"},\"geometry\":{\"type\":\"LineString\",\"coordinates\":[")
            list.forEachIndexed { j, p ->
                if (j > 0) sb.append(',')
                sb.append('[').append(p.lo).append(',').append(p.la).append(']')
            }
            sb.append("]}}")
        }
        sb.append("]}")
        return sb.toString()
    }

    data class Box(val n: Double, val e: Double, val s: Double, val w: Double)

    fun box(pts: List<Pt>): Box? {
        if (pts.isEmpty()) return null
        var n = -90.0
        var s = 90.0
        var e = -180.0
        var w = 180.0
        for (p in pts) {
            if (p.la > n) n = p.la
            if (p.la < s) s = p.la
            if (p.lo > e) e = p.lo
            if (p.lo < w) w = p.lo
        }
        val pad = 0.0004
        return Box(n + pad, e + pad, s - pad, w - pad)
    }
}
