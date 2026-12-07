package com.daur.app.map

import android.content.Context
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.daur.app.data.Pt
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.math.cos

object MapStyles {
    const val LIGHT = "https://tiles.openfreemap.org/styles/positron"
    const val DARK = "https://tiles.openfreemap.org/styles/dark"
    fun of(dark: Boolean) = if (dark) DARK else LIGHT
}

/**
 * Wraps one MapLibre MapView: style (light/dark), the route line, your position dot and
 * start/finish markers. Calls made before the map is ready are remembered and applied later.
 */
class MapCtl(context: Context, private val interactive: Boolean) {
    val view: MapView = MapView(
        context,
        MapLibreMapOptions.createFromAttributes(context)
            .textureMode(true)
            .logoEnabled(false)
            .attributionEnabled(false)
    )
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var dark: Boolean? = null

    private var routeJson = Geo.EMPTY
    private var meJson = Geo.EMPTY
    private var marksJson = Geo.EMPTY
    private var meColor = Geo.BLUE
    private var accM = 0f
    private var accLat = 0.0
    private var pendingCamera: ((MapLibreMap) -> Unit)? = null

    /** Called when the person drags the map (so the screen can stop following). */
    var onUserMove: (() -> Unit)? = null

    private var started = false
    private var resumed = false
    private var destroyed = false

    init {
        view.onCreate(null)
        view.getMapAsync { m ->
            map = m
            val ui = m.uiSettings
            ui.setLogoEnabled(false)
            ui.setAttributionEnabled(false)
            ui.setCompassEnabled(false)
            ui.setRotateGesturesEnabled(false)
            ui.setTiltGesturesEnabled(false)
            if (!interactive) ui.setAllGesturesEnabled(false)
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) onUserMove?.invoke()
            }
            applyStyle()
            pendingCamera?.let { cam ->
                pendingCamera = null
                view.post { if (!destroyed) cam(m) }
            }
        }
    }

    fun setDark(value: Boolean) {
        if (dark == value) return
        dark = value
        applyStyle()
    }

    private fun applyStyle() {
        val m = map ?: return
        val d = dark ?: return
        style = null
        m.setStyle(Style.Builder().fromUri(MapStyles.of(d))) { s ->
            if (destroyed || dark != d) return@setStyle
            addLayers(s, d)
            style = s
            pushAll()
        }
    }

    private fun addLayers(s: Style, d: Boolean) {
        s.addSource(GeoJsonSource(SRC_ROUTE, routeJson))
        s.addSource(GeoJsonSource(SRC_ME, meJson))
        s.addSource(GeoJsonSource(SRC_MARKS, marksJson))
        s.addLayer(
            LineLayer("daur-route-casing", SRC_ROUTE).withProperties(
                PropertyFactory.lineColor(if (d) "#0A0A0A" else "#FFFFFF"),
                PropertyFactory.lineWidth(10f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            )
        )
        s.addLayer(
            LineLayer("daur-route", SRC_ROUTE).withProperties(
                PropertyFactory.lineColor(Expression.toColor(Expression.get("c"))),
                PropertyFactory.lineWidth(5.5f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            )
        )
        s.addLayer(
            CircleLayer("daur-marks", SRC_MARKS).withProperties(
                PropertyFactory.circleColor(Expression.toColor(Expression.get("c"))),
                PropertyFactory.circleRadius(8f),
                PropertyFactory.circleStrokeColor(if (d) "#FFFFFF" else "#0B0B0B"),
                PropertyFactory.circleStrokeWidth(3f),
            )
        )
        s.addLayer(
            CircleLayer("daur-acc", SRC_ME).withProperties(
                PropertyFactory.circleColor(Geo.BLUE),
                PropertyFactory.circleOpacity(0.14f),
                PropertyFactory.circleStrokeColor(Geo.BLUE),
                PropertyFactory.circleStrokeWidth(1.5f),
                PropertyFactory.circleRadius(0f),
            )
        )
        s.addLayer(
            CircleLayer("daur-me", SRC_ME).withProperties(
                PropertyFactory.circleColor(meColor),
                PropertyFactory.circleRadius(9f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(4f),
            )
        )
    }

    private fun pushAll() {
        val s = style ?: return
        s.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(routeJson)
        s.getSourceAs<GeoJsonSource>(SRC_ME)?.setGeoJson(meJson)
        s.getSourceAs<GeoJsonSource>(SRC_MARKS)?.setGeoJson(marksJson)
        s.getLayer("daur-me")?.setProperties(PropertyFactory.circleColor(meColor))
        s.getLayer("daur-acc")?.setProperties(PropertyFactory.circleRadius(accRadius()))
    }

    /** Accuracy circle radius in screen pixels at every zoom level. */
    private fun accRadius(): Expression {
        if (accM <= 0f) return Expression.literal(0)
        val metresPerPxZ0 = 40_075_016.686 * cos(Math.toRadians(accLat)) / 512.0
        val r0 = accM / metresPerPxZ0
        return Expression.interpolate(
            Expression.exponential(2),
            Expression.zoom(),
            Expression.stop(0, r0),
            Expression.stop(22, r0 * 4_194_304.0),
        )
    }

    fun setRoute(json: String) {
        if (json == routeJson) return
        routeJson = json
        style?.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(json)
    }

    fun setMarks(list: List<Geo.Mark>) {
        val json = Geo.marks(list)
        if (json == marksJson) return
        marksJson = json
        style?.getSourceAs<GeoJsonSource>(SRC_MARKS)?.setGeoJson(json)
    }

    /** Your position. [accuracyM] > 0 draws the blue accuracy circle. */
    fun setMe(lat: Double?, lng: Double?, accuracyM: Float, color: String) {
        meJson = if (lat == null || lng == null) Geo.EMPTY else Geo.point(lat, lng)
        accM = accuracyM
        accLat = lat ?: 0.0
        meColor = color
        val s = style ?: return
        s.getSourceAs<GeoJsonSource>(SRC_ME)?.setGeoJson(meJson)
        s.getLayer("daur-me")?.setProperties(PropertyFactory.circleColor(meColor))
        s.getLayer("daur-acc")?.setProperties(PropertyFactory.circleRadius(accRadius()))
    }

    private fun camera(block: (MapLibreMap) -> Unit) {
        val m = map
        if (m == null) {
            pendingCamera = block
        } else {
            view.post { if (!destroyed) block(m) }
        }
    }

    fun moveTo(lat: Double, lng: Double, zoom: Double) = camera { m ->
        m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lng), zoom))
    }

    fun follow(lat: Double, lng: Double) = camera { m ->
        m.animateCamera(CameraUpdateFactory.newLatLng(LatLng(lat, lng)), 700)
    }

    fun followZoom(lat: Double, lng: Double, zoom: Double) = camera { m ->
        m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lng), zoom), 700)
    }

    /** Fits the whole route on screen. Padding is in pixels (left, top, right, bottom). */
    fun fit(pts: List<Pt>, padL: Int, padT: Int, padR: Int, padB: Int, animate: Boolean = false) = camera { m ->
        val b = Geo.box(pts) ?: return@camera
        val bounds = LatLngBounds.from(b.n, b.e, b.s, b.w)
        val w = view.width
        val h = view.height
        if (w <= padL + padR + 20 || h <= padT + padB + 20) {
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng((b.n + b.s) / 2, (b.e + b.w) / 2), 15.0))
            return@camera
        }
        val update = CameraUpdateFactory.newLatLngBounds(bounds, padL, padT, padR, padB)
        if (animate) m.animateCamera(update, 600) else m.moveCamera(update)
    }

    fun start() {
        if (destroyed || started) return
        started = true
        view.onStart()
    }

    fun resume() {
        if (destroyed || resumed) return
        if (!started) start()
        resumed = true
        view.onResume()
    }

    fun pause() {
        if (destroyed || !resumed) return
        resumed = false
        view.onPause()
    }

    fun stop() {
        if (destroyed || !started) return
        if (resumed) pause()
        started = false
        view.onStop()
    }

    fun destroy() {
        if (destroyed) return
        stop()
        destroyed = true
        onUserMove = null
        view.onDestroy()
    }

    private companion object {
        const val SRC_ROUTE = "daur-route-src"
        const val SRC_ME = "daur-me-src"
        const val SRC_MARKS = "daur-marks-src"
    }
}

@Composable
fun rememberMapCtl(interactive: Boolean = true): MapCtl {
    val context = LocalContext.current
    val ctl = remember { MapCtl(context, interactive) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> ctl.start()
                Lifecycle.Event.ON_RESUME -> ctl.resume()
                Lifecycle.Event.ON_PAUSE -> ctl.pause()
                Lifecycle.Event.ON_STOP -> ctl.stop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            ctl.destroy()
        }
    }
    return ctl
}

@Composable
fun MapBox(ctl: MapCtl, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { _ ->
            (ctl.view.parent as? ViewGroup)?.removeView(ctl.view)
            ctl.view
        },
        modifier = modifier,
    )
}
