package com.daur.app.map

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import java.util.concurrent.TimeUnit

/** An area you can download for use without signal. */
data class Pack(
    val id: String,
    val name: String,
    val sub: String,
    val n: Double,
    val e: Double,
    val s: Double,
    val w: Double,
    val minZ: Double,
    val maxZ: Double,
)

data class PackState(
    val queued: Boolean = false,
    val running: Boolean = false,
    /** 0..1 */
    val progress: Float = 0f,
    val done: Boolean = false,
    val bytes: Long = 0L,
    val error: String? = null,
)

/**
 * Map downloads with MapLibre's offline database. Tiles come from OpenFreeMap, which allows
 * downloads of up to 3,000 tiles and 50 MB each, started by the user, with at most 4 requests
 * at a time. Every pack here is well under that: the country at overview detail, and cities
 * at full street detail.
 */
object OfflineMaps {
    val PAKISTAN = Pack("pk", "Pakistan overview", "Whole country · main roads, towns", 37.1, 77.9, 23.6, 60.8, 0.0, 8.0)

    val CITIES = listOf(
        Pack("lhr", "Lahore", "Full street detail", 31.66, 74.52, 31.36, 74.18, 10.0, 14.0),
        Pack("isb", "Islamabad & Rawalpindi", "Full street detail", 33.79, 73.20, 33.50, 72.90, 10.0, 14.0),
        Pack("khi", "Karachi", "Full street detail", 25.10, 67.35, 24.78, 66.90, 10.0, 14.0),
        Pack("fsd", "Faisalabad", "Full street detail", 31.50, 73.20, 31.33, 72.98, 10.0, 14.0),
        Pack("mux", "Multan", "Full street detail", 30.27, 71.57, 30.12, 71.38, 10.0, 14.0),
        Pack("pew", "Peshawar", "Full street detail", 34.08, 71.65, 33.93, 71.43, 10.0, 14.0),
        Pack("uet", "Quetta", "Full street detail", 30.28, 67.10, 30.10, 66.93, 10.0, 14.0),
        Pack("grw", "Gujranwala", "Full street detail", 32.23, 74.26, 32.10, 74.10, 10.0, 14.0),
        Pack("skt", "Sialkot", "Full street detail", 32.55, 74.60, 32.45, 74.45, 10.0, 14.0),
        Pack("hdd", "Hyderabad", "Full street detail", 25.45, 68.45, 25.32, 68.30, 10.0, 14.0),
    )

    /** About 20 x 20 km around a point, full detail. */
    fun aroundMe(lat: Double, lng: Double): Pack {
        val dLat = 0.09
        val dLng = 0.09 / kotlin.math.cos(Math.toRadians(lat)).coerceAtLeast(0.2)
        return Pack("here", "Around me", "20 km square, full street detail", lat + dLat, lng + dLng, lat - dLat, lng - dLng, 10.0, 14.0)
    }

    private val _states = MutableStateFlow<Map<String, PackState>>(emptyMap())
    val states: StateFlow<Map<String, PackState>> = _states.asStateFlow()

    private lateinit var app: Context
    private val queue = ArrayDeque<Pair<Pack, Boolean>>() // pack, dark style
    private var busy = false
    private var offlineOnly = false

    fun init(context: Context) {
        app = context.applicationContext
        // OpenFreeMap asks for at most 4 requests at a time. MapLibre already sends a User-Agent with our package name.
        val dispatcher = Dispatcher().apply {
            maxRequestsPerHost = 4
            maxRequests = 8
        }
        HttpRequestUtil.setOkHttpClient(
            OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        )
        val om = OfflineManager.getInstance(app)
        om.setMaximumAmbientCacheSize(150L * 1024 * 1024, null)
        refresh()
    }

    /** Map only from the phone (no mobile data used for maps). Downloads still work. */
    fun setOfflineOnly(value: Boolean) {
        offlineOnly = value
        applyConnectivity()
    }

    private fun applyConnectivity() {
        try {
            MapLibre.setConnected(if (offlineOnly && !busy) false else null)
        } catch (_: Exception) {
        }
    }

    private fun meta(region: OfflineRegion): JSONObject? = try {
        JSONObject(String(region.metadata))
    } catch (e: Exception) {
        null
    }

    private fun update(id: String, f: (PackState) -> PackState) {
        val m = _states.value.toMutableMap()
        m[id] = f(m[id] ?: PackState())
        _states.value = m
    }

    /** Reads what is already downloaded. */
    fun refresh() {
        val om = OfflineManager.getInstance(app)
        om.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                val regions = offlineRegions.orEmpty().filter { !meta(it)?.optString("pack").isNullOrEmpty() }
                if (regions.isEmpty()) return
                val agg = HashMap<String, PackState>()
                val count = HashMap<String, Int>()
                var left = regions.size
                fun finishOne() {
                    left--
                    if (left > 0) return
                    val m = _states.value.toMutableMap()
                    for ((id, st) in agg) {
                        val cur = m[id]
                        if (cur?.running == true || cur?.queued == true) continue
                        // A pack is complete when both its light and dark maps are.
                        m[id] = st.copy(done = st.done && (count[id] ?: 0) >= 2)
                    }
                    _states.value = m
                }
                for (r in regions) {
                    val id = meta(r)?.optString("pack") ?: ""
                    count[id] = (count[id] ?: 0) + 1
                    r.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                        override fun onStatus(status: OfflineRegionStatus?) {
                            if (status != null) {
                                val a = agg[id] ?: PackState(done = true)
                                val p = if (status.requiredResourceCount > 0)
                                    status.completedResourceCount.toFloat() / status.requiredResourceCount else 0f
                                agg[id] = a.copy(
                                    done = a.done && status.isComplete,
                                    bytes = a.bytes + status.completedResourceSize,
                                    progress = if (a.progress == 0f) p else (a.progress + p) / 2f,
                                )
                            }
                            finishOne()
                        }

                        override fun onError(error: String?) {
                            finishOne()
                        }
                    })
                }
            }

            override fun onError(error: String) = Unit
        })
    }

    fun download(pack: Pack) {
        val st = _states.value[pack.id]
        if (st?.queued == true || st?.running == true) return
        update(pack.id) { PackState(queued = true) }
        deleteRegions(pack.id) {
            queue.addLast(pack to false)
            queue.addLast(pack to true)
            next()
        }
    }

    fun delete(pack: Pack) {
        queue.removeAll { it.first.id == pack.id }
        deleteRegions(pack.id) {
            update(pack.id) { PackState() }
        }
    }

    private fun deleteRegions(packId: String, then: () -> Unit) {
        val om = OfflineManager.getInstance(app)
        om.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                val mine = offlineRegions.orEmpty().filter { meta(it)?.optString("pack") == packId }
                if (mine.isEmpty()) {
                    then()
                    return
                }
                var left = mine.size
                for (r in mine) {
                    r.setDownloadState(OfflineRegion.STATE_INACTIVE)
                    r.setObserver(null)
                    r.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                        override fun onDelete() {
                            if (--left == 0) then()
                        }

                        override fun onError(error: String) {
                            if (--left == 0) then()
                        }
                    })
                }
            }

            override fun onError(error: String) {
                then()
            }
        })
    }

    private fun next() {
        if (busy) return
        val item = queue.removeFirstOrNull()
        if (item == null) {
            applyConnectivity()
            return
        }
        busy = true
        applyConnectivity()
        val (pack, dark) = item
        update(pack.id) { it.copy(queued = false, running = true, error = null, done = false) }
        val density = app.resources.displayMetrics.density
        val def = OfflineTilePyramidRegionDefinition(
            MapStyles.of(dark),
            LatLngBounds.from(pack.n, pack.e, pack.s, pack.w),
            pack.minZ, pack.maxZ, density,
        )
        val metadata = JSONObject().put("pack", pack.id).put("name", pack.name).put("style", if (dark) "dark" else "light")
            .toString().toByteArray()
        OfflineManager.getInstance(app).createOfflineRegion(def, metadata, object : OfflineManager.CreateOfflineRegionCallback {
            override fun onCreate(offlineRegion: OfflineRegion) {
                watch(pack, dark, offlineRegion)
                offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
            }

            override fun onError(error: String) {
                update(pack.id) { it.copy(running = false, error = error) }
                busy = false
                next()
            }
        })
    }

    private fun watch(pack: Pack, dark: Boolean, region: OfflineRegion) {
        // The light map is the bigger half of the work; the dark one reuses the same tiles.
        val base = if (dark) 0.85f else 0f
        val span = if (dark) 0.15f else 0.85f
        region.setObserver(object : OfflineRegion.OfflineRegionObserver {
            override fun onStatusChanged(status: OfflineRegionStatus) {
                val p = if (status.requiredResourceCount > 0)
                    status.completedResourceCount.toFloat() / status.requiredResourceCount else 0f
                if (status.isComplete) {
                    region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                    region.setObserver(null)
                    update(pack.id) {
                        it.copy(
                            running = dark.not(),
                            done = dark,
                            progress = base + span,
                            bytes = (if (dark) it.bytes else 0L) + status.completedResourceSize,
                        )
                    }
                    busy = false
                    next()
                } else {
                    update(pack.id) { it.copy(progress = base + span * p, error = null) }
                }
            }

            override fun onError(error: OfflineRegionError) {
                // Connection problems are retried by MapLibre on its own; just say so.
                val msg = if (error.reason == OfflineRegionError.REASON_CONNECTION) "Waiting for internet" else error.message
                update(pack.id) { it.copy(error = msg) }
            }

            override fun mapboxTileCountLimitExceeded(limit: Long) {
                region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                region.setObserver(null)
                update(pack.id) { it.copy(running = false, error = "Area too large") }
                busy = false
                next()
            }
        })
    }

    fun totalBytes(): Long = _states.value.values.sumOf { it.bytes }
}
