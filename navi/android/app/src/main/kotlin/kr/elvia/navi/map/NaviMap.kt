package kr.elvia.navi.map

import android.content.Context
import android.util.Log
import elvia.navi.guidance.LatLon
import org.json.JSONObject
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.io.File

/** ELVIA 지도: 오프라인 타일 + 테마 스타일 + 경로선 + 내 차 */
class NaviMap(private val ctx: Context, val view: MapView, private val dataDir: File, private val tiles: kr.elvia.navi.data.LocalTileServer? = null) {
    var map: MapLibreMap? = null; private set
    private var style: Style? = null
    var zoom = 16.6
    var tilt = 0.0
    private var lastBearing = 0.0
    private var lastTarget: LatLng? = null
    /** 내 위치를 따라가는 중인지. 손으로 지도를 움직이면 멈추고, 현위치 버튼으로 다시 켠다 */
    var following = true
    var northUp = false
    var textScale = 1f
    var onUserMove: (() -> Unit)? = null
    private var lastPos: LatLon? = null
    private var lastRawBearing = 0.0
    private var moveListener = false

    private fun darker(hex: String): String = runCatching { val c = android.graphics.Color.parseColor(hex)
        "#%02X%02X%02X".format((android.graphics.Color.red(c) * 0.62).toInt(), (android.graphics.Color.green(c) * 0.62).toInt(), (android.graphics.Color.blue(c) * 0.62).toInt()) }.getOrDefault(hex)

    /** 설정의 경로 색 (비어 있으면 테마 기본) */
    var routeColor = ""

    fun load(themeKey: String, onReady: () -> Unit) {
        view.addOnDidFailLoadingMapListener { e -> Log.e("ELVIA", "map load failed: $e") }
        view.getMapAsync { m ->
            map = m
            if (!moveListener) { moveListener = true
                m.addOnCameraMoveStartedListener { r ->
                    if (r == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE && following) { following = false; onUserMove?.invoke() }
                }
            }
            m.prefetchZoomDelta = 0      // 계속 움직이는 주행 화면에서 미리받기 타일이 취소·재요청되며 지도가 안 뜨는 문제 방지
            m.uiSettings.isAttributionEnabled = false; m.uiSettings.isLogoEnabled = false; m.uiSettings.isCompassEnabled = false
            var json = ctx.assets.open("styles/elvia-$themeKey.json").bufferedReader().readText()
            val route = JSONObject(json).optJSONObject("metadata")?.optJSONObject("elvia:route")
            // 지도 파일: 앱 안의 작은 서버(부분 읽기)로, 서버가 없으면 파일 직접
            fun pm(n: String) = tiles?.let { "pmtiles://" + it.url(n) } ?: "pmtiles://file://${File(dataDir, n).absolutePath}"
            json = json.replace("pmtiles://korea.pmtiles", pm("korea.pmtiles")).replace("pmtiles://kr-stores.pmtiles", pm("kr-stores.pmtiles"))
                .replace("asset://kr-cameras.geojson", "file://${File(dataDir, "kr-cameras.geojson").absolutePath}")
            m.setStyle(Style.Builder().fromJson(json)) { s ->
                style = s
                fun col(k: String, d: String): String {
                    if (routeColor.isNotBlank() && k == "line") return routeColor
                    if (routeColor.isNotBlank() && k == "case") return darker(routeColor)
                    return route?.optString(k, d) ?: d
                }
                s.addSource(GeoJsonSource("route-done")); s.addSource(GeoJsonSource("route")); s.addSource(GeoJsonSource("car"))
                val w = org.maplibre.android.style.expressions.Expression.interpolate(
                    org.maplibre.android.style.expressions.Expression.exponential(1.5f), org.maplibre.android.style.expressions.Expression.zoom(),
                    org.maplibre.android.style.expressions.Expression.stop(12, 5f), org.maplibre.android.style.expressions.Expression.stop(18, 18f))
                val wc = org.maplibre.android.style.expressions.Expression.interpolate(
                    org.maplibre.android.style.expressions.Expression.exponential(1.5f), org.maplibre.android.style.expressions.Expression.zoom(),
                    org.maplibre.android.style.expressions.Expression.stop(12, 8f), org.maplibre.android.style.expressions.Expression.stop(18, 26f))
                fun add(l: Layer) { if (s.getLayer("road-name") != null) s.addLayerBelow(l, "road-name") else s.addLayer(l) }
                add(LineLayer("route-done", "route-done").withProperties(lineColor(col("done", "#B9C4CE")), lineWidth(w), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                add(LineLayer("route-case", "route").withProperties(lineColor(col("case", "#109468")), lineWidth(wc), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                add(LineLayer("route-line", "route").withProperties(lineColor(col("line", "#19D195")), lineWidth(w), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                // 실시간 교통: 서행 주황, 정체 빨강 (원활은 기본 초록 경로선)
                s.addSource(GeoJsonSource("traffic"))
                add(LineLayer("route-traffic", "traffic").withProperties(lineWidth(w), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
                    lineColor(org.maplibre.android.style.expressions.Expression.match(get("c"), org.maplibre.android.style.expressions.Expression.literal("#19D195"),
                        org.maplibre.android.style.expressions.Expression.stop(2, "#F59E0B"), org.maplibre.android.style.expressions.Expression.stop(3, "#E5484D")))))
                s.addLayer(SymbolLayer("car", "car").withProperties(iconImage("car-arrow-glow"), iconSize(1.0f), iconAllowOverlap(true), iconIgnorePlacement(true),
                    iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP), iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP), iconRotate(get("b"))))
                Log.i("ELVIA", "style ready: $themeKey sources=${s.sources.joinToString { it.id }} omt=${json.substringAfter("\"omt\"").take(160)}")
                view.postDelayed({   // 지도 타일이 실제로 그려졌는지 확인 (테스트 로그)
                    val n = m.queryRenderedFeatures(android.graphics.RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())).size
                    val layers = m.queryRenderedFeatures(android.graphics.RectF(0f, 0f, view.width.toFloat(), view.height.toFloat()))
                        .mapNotNull { runCatching { it.getStringProperty("class") }.getOrNull() }.groupingBy { it }.eachCount()
                    val src = m.style?.getSourceAs<org.maplibre.android.style.sources.VectorSource>("omt")
                    val sf = runCatching { src?.querySourceFeatures(arrayOf("transportation"), null)?.size }.getOrNull()
                    Log.i("ELVIA", "MAPCHECK layers=${m.style?.layers?.size} omtTransportFeatures=$sf rendered features=$n zoom=${m.cameraPosition.zoom} classes=$layers")
                }, 25000)
                if (textScale != 1f) scaleText(s, textScale)
                onReady()
            }
        }
    }

    fun setRoute(done: List<LatLon>, todo: List<LatLon>) {
        val s = style ?: return
        fun ls(p: List<LatLon>) = Feature.fromGeometry(LineString.fromLngLats(p.map { Point.fromLngLat(it.lon, it.lat) }))
        val empty = org.maplibre.geojson.FeatureCollection.fromFeatures(emptyList())
        s.getSourceAs<GeoJsonSource>("route-done")?.let { if (done.size >= 2) it.setGeoJson(ls(done)) else it.setGeoJson(empty) }
        s.getSourceAs<GeoJsonSource>("route")?.let { if (todo.size >= 2) it.setGeoJson(ls(todo)) else it.setGeoJson(empty) }
    }

    fun setTraffic(r: elvia.navi.guidance.Route, segs: List<kr.elvia.navi.data.Traffic>) {
        val s = style ?: return
        val feats = segs.filter { it.level >= 2 && it.to > it.from }.map { seg ->
            Feature.fromGeometry(LineString.fromLngLats(r.coords.subList(seg.from, seg.to + 1).map { Point.fromLngLat(it.lon, it.lat) })).apply { addNumberProperty("c", seg.level) }
        }
        s.getSourceAs<GeoJsonSource>("traffic")?.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(feats))
    }

    /** 지도 글자 크기: 모든 글자 레이어의 크기에 배율을 곱한다 */
    private fun scaleText(s: Style, k: Float) {
        s.layers.filterIsInstance<SymbolLayer>().forEach { l ->
            runCatching {
                val ts = l.textSize
                when {
                    ts.isExpression -> l.setProperties(textSize(org.maplibre.android.style.expressions.Expression.product(
                        org.maplibre.android.style.expressions.Expression.literal(k), ts.expression!!)))
                    ts.value != null -> l.setProperties(textSize(ts.value!! * k))
                }
            }
        }
    }

    /** 둘러보는 중에도 +/- 버튼이 바로 먹게 */
    fun applyZoom() { if (!following) map?.animateCamera(CameraUpdateFactory.zoomTo(zoom), 250) }

    /** 현위치 버튼: 다시 내 차를 따라간다 */
    fun recenter() { following = true; lastPos?.let { follow(it, lastRawBearing) } }

    /** 안내 전: 내 위치를 가운데쯤, 북쪽 위로 */
    fun showIdle(pos: LatLon, heading: Double = 0.0) = follow(pos, if (heading.isNaN()) 0.0 else heading)

    /** 내 차 위치·방향으로 지도를 따라가게 (디자인처럼 차는 화면 아래쪽 약간 오른쪽) */
    fun follow(pos: LatLon, bearing: Double) {
        val m = map ?: return; val s = style ?: return
        val f = Feature.fromGeometry(Point.fromLngLat(pos.lon, pos.lat)); f.addNumberProperty("b", bearing)
        s.getSourceAs<GeoJsonSource>("car")?.setGeoJson(f)
        lastPos = pos; lastRawBearing = bearing
        if (!following) return          // 사용자가 지도를 둘러보는 중: 차 표시만 옮긴다
        val bearing = if (northUp) 0.0 else bearing
        // 방향은 부드럽게 (급회전 때 화면이 휙 돌지 않게)
        var d = ((bearing - lastBearing + 540) % 360) - 180
        lastBearing = (lastBearing + d * 0.35 + 360) % 360
        val dens = ctx.resources.displayMetrics.density
        val h = view.height.toDouble(); val w = view.width.toDouble()
        // 차 위치: 화면 UI와 같은 기준 틀(1280×640, 가운데 정렬) 안의 (720, 486) → 어떤 해상도·창 크기에서도 버튼·창과 같은 자리 관계
        val k = minOf(w / 1280.0, h / 640.0); val ox = (w - 1280 * k) / 2; val oy = (h - 640 * k) / 2
        val carX = ox + 720 * k; val carY = oy + 0.76 * 640 * k
        val left = (2 * carX - w).coerceAtLeast(0.0); val top = (2 * carY - h).coerceAtLeast(0.0)
        m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(LatLng(pos.lat, pos.lon))
            .zoom(zoom).tilt(tilt).bearing(lastBearing).padding(left, top, 0.0, 0.0).build()))
        lastTarget = LatLng(pos.lat, pos.lon)
        if (dens <= 0) Log.w("ELVIA", "density?")
    }
}
