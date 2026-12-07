package com.daur.app

import com.daur.app.data.Pt
import com.daur.app.map.Geo
import com.daur.app.track.KalmanLatLng
import com.daur.app.track.haversine
import com.daur.app.util.Fmt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test
    fun formats() {
        assertEquals("5.23", Fmt.km(5234.0))
        assertEquals("4:05", Fmt.clock(245))
        assertEquals("1:02:09", Fmt.clock(3729))
        assertEquals("5:24", Fmt.pace(324.4))
        assertEquals("--:--", Fmt.pace(null))
        assertTrue(Fmt.spokenCue(5000.0, 1624, 325.0).startsWith("5 kilometres. Time 27 minutes 4 seconds"))
    }

    @Test
    fun distance() {
        // 0.01 degree of latitude is about 1112 m
        val d = haversine(31.50, 74.30, 31.51, 74.30)
        assertTrue(d in 1100.0..1125.0)
    }

    @Test
    fun kalmanSmoothsNoise() {
        val k = KalmanLatLng()
        var out = doubleArrayOf(0.0, 0.0)
        for (i in 0 until 30) {
            val noise = if (i % 2 == 0) 0.00005 else -0.00005 // about 5 m zig-zag
            out = k.process(31.5 + noise, 74.3, 8f, i * 1000L, 0f)
        }
        assertTrue(haversine(out[0], out[1], 31.5, 74.3) < 3.5)
    }

    @Test
    fun paceRouteIsValidJson() {
        val pts = (0 until 50).map { Pt(t = it * 2, la = 31.5 + it * 0.00005, lo = 74.3, v = 3f, s = if (it < 25) 0 else 1) }
        val json = Geo.paceRoute(pts, "#000000")
        assertTrue(json.startsWith("{\"type\":\"FeatureCollection\""))
        assertTrue(json.contains("LineString"))
        assertEquals(json.count { it == '[' }, json.count { it == ']' })
        assertEquals(json.count { it == '{' }, json.count { it == '}' })
    }
}
