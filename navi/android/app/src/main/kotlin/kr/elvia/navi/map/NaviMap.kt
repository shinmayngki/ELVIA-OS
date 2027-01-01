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
    var onGesture: (() -> Unit)? = null
    private var lastPos: LatLon? = null
    private var lastRawBearing = 0.0
    private var moveListener = false

    private fun darker(hex: String): String = runCatching { val c = android.graphics.Color.parseColor(hex)
        "#%02X%02X%02X".format((android.graphics.Color.red(c) * 0.62).toInt(), (android.graphics.Color.green(c) * 0.62).toInt(), (android.graphics.Color.blue(c) * 0.62).toInt()) }.getOrDefault(hex)

    /** 설정의 경로 색 (비어 있으면 테마 기본) */
    var routeColor = ""

    private var failListener = false
    /** 건물 입체(3D 모드 + 설정 켬일 때만 보임) */
    var buildings = true
    fun showBuildings(on: Boolean) { buildings = on; style?.let { applyBuildings(it); applyStores(it); applyRoadNames(it) } }
    /** 입체 건물을 끄면 평면 건물을 주행 배율(15 이상)까지 보여 줌 — 전에는 건물이 아예 사라졌음 */
    private fun applyBuildings(s: Style) = runCatching {
        s.getLayer("building-3d")?.setProperties(org.maplibre.android.style.layers.PropertyFactory.visibility(if (buildings) Property.VISIBLE else Property.NONE))
        s.getLayer("dest-building")?.setProperties(org.maplibre.android.style.layers.PropertyFactory.visibility(if (buildings) Property.VISIBLE else Property.NONE))
        s.getLayer("building-flat")?.setMaxZoom(if (buildings) 15f else 24f)
    }

    /** 0.2.42 3D에서는 도로 이름을 가로로 똑바로 세움(길 방향으로 눕히면 세로 글씨가 되거나 멀수록 납작해져 못 읽음). 2D는 길을 따라 씀 */
    private fun applyRoadNames(s: Style) = runCatching {
        s.getLayer("road-name")?.setProperties(textRotationAlignment(if (tilt > 1) Property.TEXT_ROTATION_ALIGNMENT_VIEWPORT else Property.TEXT_ROTATION_ALIGNMENT_MAP))
    }.onFailure { Log.w("ELVIA", "road names: $it") }

    /** 가게 이름을 얼마나 보여 줄지 (설정 + 속도). 지도를 다시 부르지 않고 바로 바뀜 */
    var storeLevel = "normal"; private set
    private var storeFast = false
    fun showStores(level: String) { storeLevel = level; style?.let { applyStores(it) } }
    fun storeSpeed(kmh: Double) { val f = elvia.navi.ai.StoreLabels.fast(kmh, storeFast); if (f != storeFast) { storeFast = f; style?.let { applyStores(it) } } }
    private fun applyStores(s: Style) = runCatching {
        s.getLayer("store-poi")?.minZoom = elvia.navi.ai.StoreLabels.chainZoom(storeLevel).toFloat()
        val all = elvia.navi.ai.StoreLabels.allZoom(storeLevel, storeFast, tilt < 1)   // 2D는 기울기 0
        s.getLayer("store-more")?.let { l -> if (all != null) l.minZoom = all.toFloat()
            l.setProperties(org.maplibre.android.style.layers.PropertyFactory.visibility(if (all != null) Property.VISIBLE else Property.NONE)) }
    }.onFailure { Log.w("ELVIA", "stores: $it") }

    fun load(themeKey: String, onReady: () -> Unit) {
        if (!failListener) { failListener = true; view.addOnDidFailLoadingMapListener { e -> Log.e("ELVIA", "map load failed: $e") } }   // 한 번만 등록
        // 새 스타일을 불러오는 동안 옛 스타일을 건드리면 지도 엔진이 앱을 끔 → 다 뜰 때까지 손대지 않음
        style = null; stopMotion(); carPos = null; farOf = null
        view.getMapAsync { m ->
            map = m
            if (!moveListener) { moveListener = true
                m.addOnCameraMoveStartedListener { r ->
                    if (r == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) { lastGestureAt = android.os.SystemClock.uptimeMillis(); glide = null; easeUntil = 0L; m.prefetchZoomDelta = BROWSE_PREFETCH; onGesture?.invoke() }
                    if (r == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE && following) { following = false; onUserMove?.invoke() }
                }
                hands(m)
                m.addOnCameraIdleListener { onIdle?.invoke() }
                // 0.2.49 경로 비교: 지도에서 경로 선이나 시간 말풍선을 눌러 고름
                m.addOnMapClickListener { p -> val i = choiceAt(m, p); if (i >= 0) onPickRoute?.invoke(i); i >= 0 }
                m.addOnMapLongClickListener { p -> onHold?.invoke(LatLon(p.latitude, p.longitude)); false }
            }
            m.prefetchZoomDelta = if (following) 0 else BROWSE_PREFETCH      // 계속 움직이는 주행 화면에서 미리받기 타일이 취소·재요청되며 지도가 안 뜨는 문제 방지
            // 0.2.42 3D에서 먼 곳은 성긴 타일로: 1km 넘게 앞의 가게 이름까지 다 계산하느라 움직임이 끊기던 것. 가까운 곳은 그대로
            if (!lodSet) { lodSet = true; runCatching { m.tileLodPitchThreshold = m.tileLodPitchThreshold * 2 / 3; m.tileLodMinRadius = m.tileLodMinRadius / 2 }.onFailure { Log.w("ELVIA", "lod: $it") }
                view.addOnDidFinishRenderingFrameListener(MapView.OnDidFinishRenderingFrameListener { _, _, _ -> pace.drawn() }) }
            m.uiSettings.isAttributionEnabled = false; m.uiSettings.isLogoEnabled = false; m.uiSettings.isCompassEnabled = false
            var json = ctx.assets.open("styles/elvia-$themeKey.json").bufferedReader().readText()
            val route = JSONObject(json).optJSONObject("metadata")?.optJSONObject("elvia:route")
            // 지도 파일: 앱 안의 작은 서버(부분 읽기)로, 서버가 없으면 파일 직접
            fun pm(n: String) = tiles?.let { "pmtiles://" + it.url(n) } ?: "pmtiles://file://${File(dataDir, n).absolutePath}"
            json = json.replace("pmtiles://korea.pmtiles", pm("korea.pmtiles")).replace("pmtiles://kr-stores.pmtiles", pm("kr-stores.pmtiles"))
                .let { j -> tiles?.let { j.replace(Regex("\"glyphs\"\\s*:\\s*\"[^\"]*\""), "\"glyphs\": \"" + it.url("glyphs/{fontstack}/{range}.pbf") + "\"") } ?: j }
                .replace("asset://kr-cameras.geojson", "file://${File(dataDir, "kr-cameras.geojson").absolutePath}")
            if (textScale != 1f) json = scaledJson(json, textScale)   // 글자 크기: 불러오기 전에 스타일 숫자를 직접 키움
            m.setStyle(Style.Builder().fromJson(json)) { s ->
                style = s
                applyBuildings(s); applyStores(s); applyRoadNames(s)
                fun col(k: String, d: String): String {
                    if (routeColor.isNotBlank() && k == "line") return routeColor
                    if (routeColor.isNotBlank() && k == "case") return darker(routeColor)
                    return route?.optString(k, d) ?: d
                }
                s.addSource(GeoJsonSource("route-done")); s.addSource(GeoJsonSource("route")); s.addSource(GeoJsonSource("route-done-far")); s.addSource(GeoJsonSource("route-far"))
                s.addSource(GeoJsonSource("ends")); s.addSource(GeoJsonSource("dest-building")); markedFor = null
                s.addSource(GeoJsonSource("car", org.maplibre.android.style.sources.GeoJsonOptions().withSynchronousUpdate(true)))   // 지도와 같은 장면에 그려지게
                val w = org.maplibre.android.style.expressions.Expression.interpolate(
                    org.maplibre.android.style.expressions.Expression.exponential(1.5f), org.maplibre.android.style.expressions.Expression.zoom(),
                    org.maplibre.android.style.expressions.Expression.stop(12, 5f), org.maplibre.android.style.expressions.Expression.stop(18, 18f))
                val wc = org.maplibre.android.style.expressions.Expression.interpolate(
                    org.maplibre.android.style.expressions.Expression.exponential(1.5f), org.maplibre.android.style.expressions.Expression.zoom(),
                    org.maplibre.android.style.expressions.Expression.stop(12, 8f), org.maplibre.android.style.expressions.Expression.stop(18, 26f))
                fun add(l: Layer) { val under = listOf("store-more", "road-name").firstOrNull { s.getLayer(it) != null }; if (under != null) s.addLayerBelow(l, under) else s.addLayer(l) }
                // 0.2.49 경로 비교에서 고르지 않은 경로들
                s.addSource(GeoJsonSource("choices"))
                add(LineLayer("choices-case", "choices").withProperties(lineColor("#5C6B7A"), lineWidth(wc), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                add(LineLayer("choices", "choices").withProperties(lineColor("#A9B7C6"), lineWidth(w), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                s.addSource(GeoJsonSource("route-alt")); add(LineLayer("route-alt", "route-alt").withProperties(lineColor("#8FA3FF"), org.maplibre.android.style.layers.PropertyFactory.lineOpacity(0.85f), lineWidth(wc), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND))); alt?.let { setAlt(it) }   // 0.2.48 더 빠른 길
                add(LineLayer("route-done", "route-done").withProperties(lineColor(col("done", "#B9C4CE")), lineWidth(w), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                add(LineLayer("route-done-far", "route-done-far").withProperties(lineColor(col("done", "#B9C4CE")), lineWidth(w), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                add(LineLayer("route-case", "route").withProperties(lineColor(col("case", "#109468")), lineWidth(wc), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                add(LineLayer("route-case-far", "route-far").withProperties(lineColor(col("case", "#109468")), lineWidth(wc), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                add(LineLayer("route-line", "route").withProperties(lineColor(col("line", "#19D195")), lineWidth(w), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                add(LineLayer("route-line-far", "route-far").withProperties(lineColor(col("line", "#19D195")), lineWidth(w), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                // 실시간 교통: 서행 주황, 정체 빨강 (원활은 기본 초록 경로선)
                s.addSource(GeoJsonSource("traffic"))
                add(LineLayer("route-traffic", "traffic").withProperties(lineWidth(w), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
                    lineColor(org.maplibre.android.style.expressions.Expression.match(get("c"), org.maplibre.android.style.expressions.Expression.literal("#19D195"),
                        org.maplibre.android.style.expressions.Expression.stop(2, "#F59E0B"), org.maplibre.android.style.expressions.Expression.stop(3, "#E5484D")))))
                // 0.2.49 경로 방향 표시 · 단지 안 점선 · 회전할 곳의 화살표
                runCatching { s.addImage("chev", chev()); s.addImage("turn-tip", turnTip()) }
                s.addSource(GeoJsonSource("dir")); s.addLayer(SymbolLayer("dir", "dir").withProperties(iconImage("chev"), symbolPlacement(Property.SYMBOL_PLACEMENT_LINE), symbolSpacing(90f), iconAllowOverlap(true), iconIgnorePlacement(true), iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP)))
                s.addSource(GeoJsonSource("link")); add(LineLayer("link", "link").withProperties(lineColor("#2F7BFF"), lineWidth(5f), lineDasharray(arrayOf(1.2f, 1.1f)), lineJoin(Property.LINE_JOIN_ROUND)))
                fun tw(a: Float, b: Float) = org.maplibre.android.style.expressions.Expression.interpolate(org.maplibre.android.style.expressions.Expression.exponential(1.5f), org.maplibre.android.style.expressions.Expression.zoom(),
                    org.maplibre.android.style.expressions.Expression.stop(14, a), org.maplibre.android.style.expressions.Expression.stop(18, b))
                s.addSource(GeoJsonSource("turn")); s.addSource(GeoJsonSource("turn-tip"))
                add(LineLayer("turn-case", "turn").withProperties(lineColor("#1B2733"), lineWidth(tw(6f, 15f)), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)).apply { minZoom = 14f })
                add(LineLayer("turn-line", "turn").withProperties(lineColor("#FFFFFF"), lineWidth(tw(4f, 11f)), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)).apply { minZoom = 14f })
                add(SymbolLayer("turn-tip", "turn-tip").withProperties(iconImage("turn-tip"), iconSize(tw(0.55f, 1.15f)), iconRotate(get("b")), iconAllowOverlap(true), iconIgnorePlacement(true), iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP), iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP)).apply { minZoom = 14f })
                // 0.2.46 목적지 건물 색칠, 목적지·들를 곳 핀
                if (s.getLayer("building-3d") != null) s.addLayerAbove(org.maplibre.android.style.layers.FillExtrusionLayer("dest-building", "dest-building").withProperties(
                    fillExtrusionColor("#FF8A65"), fillExtrusionHeight(get("h")), fillExtrusionBase(get("b")), fillExtrusionOpacity(0.95f)), "building-3d")
                s.addLayer(SymbolLayer("ends", "ends").withProperties(iconImage(get("i")), iconAnchor(Property.ICON_ANCHOR_BOTTOM), iconAllowOverlap(true), iconIgnorePlacement(true)))
                s.addSource(GeoJsonSource("start")); s.addLayer(SymbolLayer("start", "start").withProperties(iconImage("pin-go"), iconAnchor(Property.ICON_ANCHOR_BOTTOM), iconAllowOverlap(true), iconIgnorePlacement(true)))
                s.addSource(GeoJsonSource("bubbles")); s.addLayer(SymbolLayer("bubbles", "bubbles").withProperties(iconImage(get("i")), iconAnchor(Property.ICON_ANCHOR_BOTTOM), iconAllowOverlap(true), iconIgnorePlacement(true), symbolSortKey(get("k"))))
                runCatching { s.addImage("loc-dot", locDot()); s.addImage("loc-dot-nav", locDot(nav = true)); s.addImage("loc-arrow", locArrow()) }   // 코드로 그린 현위치 표시
                s.addLayer(SymbolLayer("car", "car").withProperties(iconImage(carIcon), iconSize(carSize), iconAllowOverlap(true), iconIgnorePlacement(true),
                    iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP), iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP), iconRotate(get("b"))))
                Log.i("ELVIA", "style ready: $themeKey sources=${s.sources.joinToString { it.id }} omt=${json.substringAfter("\"omt\"").take(160)}")
                if (mapCheck) view.postDelayed({   // 지도 타일이 실제로 그려졌는지 확인 (시험할 때만: 화면 전체를 훑어 느려짐)
                    val n = m.queryRenderedFeatures(android.graphics.RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())).size
                    val layers = m.queryRenderedFeatures(android.graphics.RectF(0f, 0f, view.width.toFloat(), view.height.toFloat()))
                        .mapNotNull { runCatching { it.getStringProperty("class") }.getOrNull() }.groupingBy { it }.eachCount()
                    val src = m.style?.getSourceAs<org.maplibre.android.style.sources.VectorSource>("omt")
                    val sf = runCatching { src?.querySourceFeatures(arrayOf("transportation"), null)?.size }.getOrNull()
                    Log.i("ELVIA", "MAPCHECK layers=${m.style?.layers?.size} omtTransportFeatures=$sf rendered features=$n zoom=${m.cameraPosition.zoom} classes=$layers")
                }, 25000)
                onReady()
            }
        }
    }

    /** 0.2.25 지나온 길/남은 길 갱신: 긴 경로 전체를 매번 다시 넣으면 화면이 잠깐씩 멈춤 → 가까운 토막만 자주, 먼 부분은 토막이 바뀔 때만 */
    private var farOf: List<LatLon>? = null; private var farAt = -1
    fun progress(all: List<LatLon>, i: Int, at: LatLon) {
        if (style == null || all.size < 2) return
        if (busy) { later = { progress(all, i, at) }; return }   // 손으로 지도를 옮기는 동안에는 미룸
        val c = i / CHUNK; val a = c * CHUNK; val b = minOf(all.size - 1, a + 2 * CHUNK)
        if (farOf !== all || farAt != c) { put("route-done-far", all.subList(0, a + 1)); put("route-far", all.subList(b, all.size)); farOf = all; farAt = c }
        put("route-done", all.subList(a, i + 1) + at); put("route", listOf(at) + all.subList(i + 1, maxOf(b, i + 1) + 1))
    }
    private fun put(id: String, p: List<LatLon>) {
        style?.getSourceAs<GeoJsonSource>(id)?.let { if (p.size >= 2) it.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(p.map { q -> Point.fromLngLat(q.lon, q.lat) }))) else it.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(emptyList())) }
    }

    /** 경로 끝 점을 받아 (들를 곳, 목적지) 를 돌려줌 */
    var ends: (LatLon) -> Pair<LatLon?, LatLon?> = { null to it }
    private var markedFor: LatLon? = null
    /** 목적지 가까이 왔을 때 그 건물만 색칠. 화면 안에 들어와 그려진 뒤에만 찾을 수 있어, 찾을 때까지 몇 초마다 다시 부른다 */
    private fun low(h: Double) = if (h <= 25) h else 15 + 0.4 * h   // 지도 그림(build_style.py LOW)과 같은 식
    fun markBuilding(p: LatLon) {
        val m = map ?: return; val s = style ?: return; if (markedFor == p || busy || !buildings) return
        runCatching {
            val at = m.projection.toScreenLocation(LatLng(p.lat, p.lon)); if (at.x < 0 || at.y < 0 || at.x > view.width || at.y > view.height) return
            val d = 14 * ctx.resources.displayMetrics.density
            val polys = m.queryRenderedFeatures(android.graphics.RectF(at.x - d, at.y - d, at.x + d, at.y + d), "building-3d").flatMap { f ->
                val h = runCatching { f.getNumberProperty("render_height").toDouble() }.getOrDefault(6.0); val b = runCatching { f.getNumberProperty("render_min_height").toDouble() }.getOrDefault(0.0)
                when (val g = f.geometry()) { is org.maplibre.geojson.Polygon -> listOf(g.coordinates()); is org.maplibre.geojson.MultiPolygon -> g.coordinates(); else -> emptyList() }.map { Triple(it, h, b) } }
            val i = elvia.navi.guidance.Footprint.pick(polys.map { q -> q.first[0].map { LatLon(it.latitude(), it.longitude()) } }, p); if (i < 0) return
            val (g, h, b) = polys[i]
            s.getSourceAs<GeoJsonSource>("dest-building")?.setGeoJson(Feature.fromGeometry(org.maplibre.geojson.Polygon.fromLngLats(g)).apply { addNumberProperty("h", low(h) + 0.3); addNumberProperty("b", low(b)) })
            markedFor = p
        }.onFailure { Log.w("ELVIA", "dest building: $it") }
    }

    fun setRoute(done: List<LatLon>, todo: List<LatLon>) {
        val s = style ?: return
        later = null
        farOf = null; put("route-done-far", emptyList()); put("route-far", emptyList())
        fun ls(p: List<LatLon>) = Feature.fromGeometry(LineString.fromLngLats(p.map { Point.fromLngLat(it.lon, it.lat) }))
        val empty = org.maplibre.geojson.FeatureCollection.fromFeatures(emptyList())
        s.getSourceAs<GeoJsonSource>("route-done")?.let { if (done.size >= 2) it.setGeoJson(ls(done)) else it.setGeoJson(empty) }
        s.getSourceAs<GeoJsonSource>("route")?.let { if (todo.size >= 2) it.setGeoJson(ls(todo)) else it.setGeoJson(empty) }
        val (via, dest) = if (todo.size >= 2) ends(todo.last()) else (null to null)
        s.getSourceAs<GeoJsonSource>("ends")?.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(listOfNotNull(via?.let { it to "pin-via" }, dest?.let { it to "pin-dest" }).map { (p, i) ->
            Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply { addStringProperty("i", i) } }))
        if (markedFor != dest) { markedFor = null; s.getSourceAs<GeoJsonSource>("dest-building")?.setGeoJson(empty) }
    }

    // ── 0.2.49 경로 비교 · 장소 확인 · 회전 화살표 ──
    var onIdle: (() -> Unit)? = null; var onHold: ((LatLon) -> Unit)? = null; var onPickRoute: ((Int) -> Unit)? = null
    private val none get() = org.maplibre.geojson.FeatureCollection.fromFeatures(emptyList())
    private fun lineOf(l: List<LatLon>) = Feature.fromGeometry(LineString.fromLngLats(l.map { Point.fromLngLat(it.lon, it.lat) }))
    private fun src(id: String, f: List<Feature>) { style?.getSourceAs<GeoJsonSource>(id)?.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(f)) }
    private var choiceN = 0
    /** 고를 수 있는 경로를 한꺼번에: 고른 것([sel])은 진짜 경로선(정체 색)으로 따로 그려지므로 나머지만 회색으로. 시간 말풍선은 모두 */
    fun setChoices(routes: List<List<LatLon>>, sel: Int, labels: List<String>) {
        val s = style ?: return; choiceN = routes.size; if (routes.isEmpty()) src("start", emptyList())
        src("choices", routes.withIndex().filter { it.index != sel && it.value.size >= 2 }.map { (i, l) -> lineOf(l).apply { addNumberProperty("n", i) } })
        src("dir", routes.getOrNull(sel)?.takeIf { it.size >= 2 }?.let { listOf(lineOf(it)) } ?: emptyList())
        val at = if (routes.size < 2) routes.map { null } else elvia.navi.guidance.RouteView.bubbles(routes)
        src("bubbles", at.withIndex().mapNotNull { (i, p) -> if (p == null) null else { runCatching { s.addImage("bub-$i", bubble(labels.getOrElse(i) { "" }, i == sel)) }
            Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply { addStringProperty("i", "bub-$i"); addNumberProperty("n", i); addNumberProperty("k", if (i == sel) 9 else 0) } } })
    }
    private fun choiceAt(m: MapLibreMap, p: LatLng): Int { if (choiceN < 2) return -1
        return runCatching { val a = m.projection.toScreenLocation(p); val d = 16 * ctx.resources.displayMetrics.density
            (m.queryRenderedFeatures(a, "bubbles").ifEmpty { m.queryRenderedFeatures(android.graphics.RectF(a.x - d, a.y - d, a.x + d, a.y + d), "choices") }).firstOrNull()?.getNumberProperty("n")?.toInt() ?: -1 }.getOrDefault(-1) }
    /** 단지 안처럼 도로 자료가 없는 곳을 잇는 점선 */
    fun setLink(l: List<List<LatLon>>) = src("link", l.filter { it.size >= 2 }.map { lineOf(it) })
    /** 다음 회전 화살표 (null 이면 지움) */
    fun setTurn(t: Pair<List<LatLon>, Double>?) { src("turn", if (t == null) emptyList() else listOf(lineOf(t.first)))
        src("turn-tip", if (t == null) emptyList() else listOf(Feature.fromGeometry(t.first.last().let { Point.fromLngLat(it.lon, it.lat) }).apply { addNumberProperty("b", t.second) })) }
    /** 핀 하나만 (장소 확인). null 이면 지움 */
    fun setPin(p: LatLon?) = src("ends", if (p == null) emptyList() else listOf(Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)).apply { addStringProperty("i", "pin-dest") }))
    /** 경로 비교: 목적지 핀은 그대로 두고 '출발' 핀을 더함 */
    fun startPin(p: LatLon) { val s = style ?: return; runCatching { s.addImage("pin-go", goPin()) }; src("start", listOf(Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat)))) }
    private fun goPin(): android.graphics.Bitmap { val dp = ctx.resources.displayMetrics.density; val b = bmp((52 * dp).toInt(), (46 * dp).toInt()); val c = android.graphics.Canvas(b); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD; textSize = 15 * dp }
        val path = android.graphics.Path().apply { addRoundRect(3 * dp, 3 * dp, 49 * dp, 33 * dp, 15 * dp, 15 * dp, android.graphics.Path.Direction.CW); moveTo(19 * dp, 32 * dp); lineTo(26 * dp, 43 * dp); lineTo(33 * dp, 32 * dp); close() }
        p.color = android.graphics.Color.WHITE; p.style = android.graphics.Paint.Style.FILL_AND_STROKE; p.strokeWidth = 3 * dp; p.strokeJoin = android.graphics.Paint.Join.ROUND; c.drawPath(path, p); p.style = android.graphics.Paint.Style.FILL; p.color = 0xFF14A56F.toInt(); c.drawPath(path, p)
        p.color = android.graphics.Color.WHITE; c.drawText("출발", 26 * dp - p.measureText("출발") / 2, 18 * dp - (p.ascent() + p.descent()) / 2, p); return b }
    /** 화면 한가운데(아래로 비운 곳 빼고)의 좌표 */
    fun center(): LatLon? = map?.projection?.fromScreenLocation(android.graphics.PointF(view.width / 2f, (view.height - bottomGap()) / 2f))?.let { LatLon(it.latitude, it.longitude) }

    private fun bmp(w: Int, h: Int) = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).apply { density = ctx.resources.displayMetrics.densityDpi }
    private fun bubble(text: String, on: Boolean): android.graphics.Bitmap {
        val dp = ctx.resources.displayMetrics.density; val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 18 * dp; typeface = android.graphics.Typeface.DEFAULT_BOLD }
        val tw = p.measureText(text); val w = tw + 28 * dp; val h = 38 * dp; val b = bmp((w + 8 * dp).toInt(), (h + 14 * dp).toInt()); val c = android.graphics.Canvas(b); val x = 4 * dp; val y = 2 * dp
        val path = android.graphics.Path().apply { addRoundRect(x, y, x + w, y + h, h / 2, h / 2, android.graphics.Path.Direction.CW); val m = x + w / 2; moveTo(m - 7 * dp, y + h - dp); lineTo(m, y + h + 9 * dp); lineTo(m + 7 * dp, y + h - dp); close() }
        p.color = 0x38000000; c.save(); c.translate(0f, 1.5f * dp); c.drawPath(path, p); c.restore()
        p.color = if (on) 0xFF077250.toInt() else android.graphics.Color.WHITE; c.drawPath(path, p)
        p.color = if (on) android.graphics.Color.WHITE else 0xFF14202B.toInt(); c.drawText(text, x + (w - tw) / 2, y + h / 2 - (p.ascent() + p.descent()) / 2, p)
        return b
    }
    /** 경로 위 진행 방향 표시. 선을 따라 놓이는 그림은 오른쪽이 앞 */
    private fun chev(): android.graphics.Bitmap { val dp = ctx.resources.displayMetrics.density; val b = bmp((12 * dp).toInt(), (12 * dp).toInt()); val c = android.graphics.Canvas(b)
        c.drawPath(android.graphics.Path().apply { moveTo(4 * dp, 2.5f * dp); lineTo(8 * dp, 6 * dp); lineTo(4 * dp, 9.5f * dp) }, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 2 * dp; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND; color = android.graphics.Color.WHITE }); return b }
    /** 회전 화살촉 (위쪽이 진행 방향) */
    private fun turnTip(): android.graphics.Bitmap { val dp = ctx.resources.displayMetrics.density; val n = 44 * dp; val b = bmp(n.toInt(), n.toInt()); val c = android.graphics.Canvas(b)
        val path = android.graphics.Path().apply { moveTo(n / 2, 5 * dp); lineTo(n / 2 + 15 * dp, 25 * dp); lineTo(n / 2 - 15 * dp, 25 * dp); close() }
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = android.graphics.Paint.Join.ROUND; style = android.graphics.Paint.Style.FILL_AND_STROKE; strokeWidth = 5 * dp; color = 0xFF1B2733.toInt() }
        c.drawPath(path, p); p.strokeWidth = 1.5f * dp; p.color = android.graphics.Color.WHITE; c.drawPath(path, p); return b }

    private var alt: List<LatLon>? = null
    /** 0.2.48 물어보는 중인 더 빠른 길 (빈 목록이면 지움) */
    fun setAlt(p: List<LatLon>) { alt = p.takeIf { it.size >= 2 }
        style?.getSourceAs<GeoJsonSource>("route-alt")?.setGeoJson(alt?.let { l -> org.maplibre.geojson.FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(l.map { Point.fromLngLat(it.lon, it.lat) }))) } ?: org.maplibre.geojson.FeatureCollection.fromFeatures(emptyList())) }

    fun setTraffic(r: elvia.navi.guidance.Route, segs: List<kr.elvia.navi.data.Traffic>) {
        val s = style ?: return
        val feats = segs.filter { it.level >= 2 && it.to > it.from }.map { seg ->
            Feature.fromGeometry(LineString.fromLngLats(r.coords.subList(seg.from, seg.to + 1).map { Point.fromLngLat(it.lon, it.lat) })).apply { addNumberProperty("c", seg.level) }
        }
        s.getSourceAs<GeoJsonSource>("traffic")?.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(feats))
    }

    /** 지도 글자 크기: 모든 글자 레이어의 크기에 배율을 곱한다 */
    /** 내 차 아이콘(지도 그림 파일 안의 이름). 바꾸면 지도를 다시 불러오지 않고 바로 적용 */
    var carIcon = "loc-dot"
    var carSize = 1f
    fun changeCarSize(k: Float) { carSize = k; runCatching { style?.getLayer("car")?.setProperties(iconSize(k)) } }
    fun changeCarIcon(name: String) { carIcon = name; runCatching { style?.getLayer("car")?.setProperties(iconImage(name)) } }

    /** 현위치 표시(0.2.6): 흰 테두리 파란 점 + 점 바깥 진행 방향에 붙은 파란 삼각 표시(흰 테두리).
     *  nav=true(안내 중)는 조금 더 크게. 그림 파일 없이 코드로 그림(아이콘 회전은 지도 방향 기준이라 위쪽이 진행 방향) */
    private fun locDot(nav: Boolean = false): android.graphics.Bitmap {
        val dp = ctx.resources.displayMetrics.density
        val k = if (nav) 1.18f else 1f
        val n = (72 * dp).toInt(); val c = n / 2f
        val bmp = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888).apply { density = ctx.resources.displayMetrics.densityDpi }   // 지도 엔진이 dp 크기로 그리게
        val cv = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val blue = 0xFF2F7BFF.toInt()
        val ring = 11.5f * dp * k; val dot = 8.5f * dp * k
        // 진행 방향 삼각 표시: 흰 테두리 원 바로 바깥, 위쪽
        val base = c - ring + 3f * dp * k; val tip = c - ring - 8.5f * dp * k; val half = 7f * dp * k   // 밑변은 흰 원 밑으로 들어가 붙어 보이게
        val tri = android.graphics.Path().apply { moveTo(c, tip); lineTo(c + half, base); lineTo(c - half, base); close() }
        p.color = 0x40000000; cv.save(); cv.translate(0f, 1.5f * dp); cv.drawPath(tri, p); cv.drawCircle(c, c, ring + 0.5f * dp, p); cv.restore()   // 그림자
        p.style = android.graphics.Paint.Style.STROKE; p.strokeJoin = android.graphics.Paint.Join.ROUND; p.strokeWidth = 3f * dp; p.color = android.graphics.Color.WHITE
        cv.drawPath(tri, p)                                                       // 삼각 흰 테두리
        p.style = android.graphics.Paint.Style.FILL; p.color = blue; cv.drawPath(tri, p)
        p.color = android.graphics.Color.WHITE; cv.drawCircle(c, c, ring, p)      // 흰 테두리
        p.color = blue; cv.drawCircle(c, c, dot, p)                               // 파란 점
        return bmp
    }

    /** 안내 중 내 차: 흰 원판(그림자) 위에 굵은 파란 화살촉. 어두운 지도·밝은 지도 모두에서 잘 보이게 */
    private fun locArrow(): android.graphics.Bitmap {
        val dp = ctx.resources.displayMetrics.density
        val n = (84 * dp).toInt(); val c = n / 2f
        val bmp = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888).apply { density = ctx.resources.displayMetrics.densityDpi }
        val cv = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        // 부드러운 그림자
        p.shader = android.graphics.RadialGradient(c, c + 2 * dp, 34 * dp, intArrayOf(0x55000000, 0x00000000), floatArrayOf(0.6f, 1f), android.graphics.Shader.TileMode.CLAMP)
        cv.drawCircle(c, c + 2 * dp, 34 * dp, p); p.shader = null
        // 흰 원판 + 옅은 파란 테두리
        p.color = android.graphics.Color.WHITE; cv.drawCircle(c, c, 27 * dp, p)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 2 * dp; p.color = 0x552F7BFF; cv.drawCircle(c, c, 27 * dp, p)
        p.style = android.graphics.Paint.Style.FILL
        // 파란 화살촉 (위쪽이 진행 방향), 아래는 안쪽으로 파인 모양
        val path = android.graphics.Path().apply {
            moveTo(c, c - 17 * dp); lineTo(c + 13 * dp, c + 14 * dp); lineTo(c, c + 6 * dp); lineTo(c - 13 * dp, c + 14 * dp); close() }
        p.shader = android.graphics.LinearGradient(c, c - 17 * dp, c, c + 14 * dp, 0xFF4F95FF.toInt(), 0xFF1F5FE0.toInt(), android.graphics.Shader.TileMode.CLAMP)
        cv.drawPath(path, p); p.shader = null
        return bmp
    }

    /** 시험용 지도 점검 로그(인텐트 "mapcheck"일 때만) */
    var mapCheck = false

    /** 모든 글자 레이어의 text-size를 k배: 숫자는 그대로 곱하고, ["interpolate"|"step", …, ["zoom"], z, v, …]는 출력값 v만 곱한다.
     *  (전에는 product(k, 배율식)을 썼는데 지도 엔진이 배율식을 맨 바깥에만 허용해 조용히 무시돼 적용이 안 됐음) */
    private fun scaledJson(json: String, k: Float): String = runCatching {
        val root = JSONObject(json); val layers = root.getJSONArray("layers")
        for (i in 0 until layers.length()) {
            val lay = layers.getJSONObject(i).optJSONObject("layout") ?: continue
            if (!lay.has("text-size")) continue
            when (val v = lay.get("text-size")) {
                is Number -> lay.put("text-size", v.toDouble() * k)
                is org.json.JSONArray -> if (v.length() > 3 && (v.optString(0) == "interpolate" || v.optString(0) == "step")) {
                    val start = 4   // interpolate: [op, type, input, z1, v1, …] / step: [op, input, v0, z1, v1, …] → 출력값은 4번부터 두 칸씩
                    if (v.optString(0) == "step") v.put(2, v.optDouble(2) * k)
                    var j = start
                    while (j < v.length()) { val o = v.get(j); if (o is Number) v.put(j, o.toDouble() * k); j += 2 }
                }
            }
        }
        root.toString()
    }.getOrElse { Log.w("ELVIA", "text scale failed: $it"); json }


    /** 둘러보는 중에도 +/- 버튼이 바로 먹게 */
    /** +/− 버튼: 누르는 즉시 반영. (전에는 따라가는 중이면 다음 GPS 위치가 올 때까지 미뤄져, GPS가 약하면 수십 초 걸렸음) */
    /** 지금 화면 배율(손가락으로 바꾼 것 포함) */
    fun currentZoom(): Double = map?.cameraPosition?.zoom?.let { if (glide != null || android.os.SystemClock.uptimeMillis() < easeUntil) zoom else if (following) it - zoomNow else it } ?: zoom   // 확대 중에 또 누르면 목표값에서 이어서
    /** 손으로 지도를 마지막으로 움직인 시각 (uptime) */
    var lastGestureAt = 0L
    /** 0.2.16 속도에 따른 배율 보정: 목표값(zoomAim)까지 서서히 바뀜. 사용자가 고른 배율(zoom)은 그대로 두고 더하기만 함 */
    var zoomAim = 0.0
    private var zoomNow = 0.0; private var zoomAt = 0L
    fun applyZoom() {
        val p = lastPos
        if (following && p != null) follow(p, lastRawBearing, 250) else { fling = null; easeUntil = android.os.SystemClock.uptimeMillis() + 250; map?.easeCamera(CameraUpdateFactory.zoomTo(zoom), 250) }
    }
    /** 3D/2D 등 배율·기울기를 바꾼 뒤 즉시 화면에 반영(GPS 위치를 기다리지 않음) */
    fun applyView() {
        val m = map ?: return; val p = lastPos
        if (following && p != null) { follow(p, lastRawBearing, 400); return }
        fling = null; easeUntil = android.os.SystemClock.uptimeMillis() + 400
        m.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(m.cameraPosition).zoom(zoom).tilt(tilt).build()), 400)
    }

    /** 0.2.17 출발 전 경로 보기: 경로 전체가 [l],[t],[r],[b] 픽셀 여백 안에 들어오게(북쪽 위, 평면) */
    fun fit(pts: List<LatLon>, l: Double, t: Double, r: Double, b: Double) = fit(pts, listOf(doubleArrayOf(l, t, r, b)))
    /** 여백 후보([왼쪽, 위, 오른쪽, 아래])가 여럿이면 경로가 가장 크게 보이는 쪽으로 (세로로 긴 길은 창 옆, 가로로 긴 길은 창 아래) */
    fun fit(pts: List<LatLon>, pads: List<DoubleArray>, max: Double = 16.0) {
        val m = map ?: return; if (pts.isEmpty()) return
        stopMotion(); following = false; m.prefetchZoomDelta = BROWSE_PREFETCH
        fun y(lat: Double) = 0.5 - Math.log(Math.tan(Math.PI / 4 + Math.toRadians(lat) / 2)) / (2 * Math.PI)
        val x0 = pts.minOf { it.lon } / 360; val x1 = pts.maxOf { it.lon } / 360; val y0 = y(pts.maxOf { it.lat }); val y1 = y(pts.minOf { it.lat })
        val tile = 512.0 * ctx.resources.displayMetrics.density
        fun z(q: DoubleArray): Double { val w = (view.width - q[0] - q[2]).coerceAtLeast(40.0); val h = (view.height - q[1] - q[3]).coerceAtLeast(40.0)
            return minOf(Math.log(w / (tile * (x1 - x0).coerceAtLeast(1e-7))), Math.log(h / (tile * (y1 - y0).coerceAtLeast(1e-7)))) / Math.log(2.0) }
        val pad = pads.maxByOrNull { z(it) } ?: return
        val lat = Math.toDegrees(2 * Math.atan(Math.exp((0.5 - (y0 + y1) / 2) * 2 * Math.PI)) - Math.PI / 2)
        m.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(LatLng(lat, (x0 + x1) * 180)).zoom(z(pad).coerceIn(4.0, max)).tilt(0.0).bearing(0.0).padding(pad).build()), 500)
        lastBearing = 0.0
    }
    /** 현위치 버튼: 다시 내 차를 따라간다 */
    fun recenter() { following = true; fling = null; map?.prefetchZoomDelta = 0; lastPos?.let { follow(it, lastRawBearing, 450) } }

    /** 안내 전: 내 위치를 가운데쯤, 북쪽 위로 */
    fun showIdle(pos: LatLon, heading: Double = 0.0) { stopMotion(); follow(pos, if (heading.isNaN()) 0.0 else heading) }

    /** 내 차 위치·방향으로 지도를 따라가게 (디자인처럼 차는 화면 아래쪽 약간 오른쪽) */
    private val motion = elvia.navi.guidance.CarMotion()
    private val pace = elvia.navi.guidance.FramePace(); private var lodSet = false; private var carAt = 0L
    /** 화면 신호를 받는 중 */
    private var ticking = false; private var easeUntil = 0L
    private fun wake() { if (!ticking) { ticking = true; pace.reset(); android.view.Choreographer.getInstance().postFrameCallback(frame) } }

    // ── 0.2.46 손으로 옮기기 ──
    /** 시점을 옮기는 중 / 손을 뗀 뒤 미끄러지는 중 / 손이 닿아 있음 */
    private var glide: elvia.navi.guidance.Glide? = null; private var fling: elvia.navi.guidance.Fling? = null; private var touching = false
    private val busy get() = touching || fling != null
    private var later: (() -> Unit)? = null
    private fun calm() { lastGestureAt = android.os.SystemClock.uptimeMillis(); later?.let { later = null; it() } }
    /** 지도 엔진의 관성은 짧고 거리도 짧아 뚝 서는 느낌 → 손 속도를 그대로 이어받는 우리 것으로 바꿈. 두 손가락 확대·회전은 엔진 것 그대로 */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun hands(m: MapLibreMap) {
        m.uiSettings.isFlingVelocityAnimationEnabled = false
        var track: android.view.VelocityTracker? = null; var moved = false; var many = false
        m.addOnMoveListener(object : MapLibreMap.OnMoveListener {
            override fun onMoveBegin(d: org.maplibre.android.gestures.MoveGestureDetector) { moved = true }
            override fun onMove(d: org.maplibre.android.gestures.MoveGestureDetector) {}
            override fun onMoveEnd(d: org.maplibre.android.gestures.MoveGestureDetector) {}
        })
        view.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { touching = true; moved = false; many = false; fling = null; track?.recycle(); track = android.view.VelocityTracker.obtain() }
                android.view.MotionEvent.ACTION_POINTER_DOWN -> many = true
            }
            track?.addMovement(e)
            if (e.actionMasked == android.view.MotionEvent.ACTION_UP || e.actionMasked == android.view.MotionEvent.ACTION_CANCEL) {
                touching = false
                val t = track; track = null
                if (e.actionMasked == android.view.MotionEvent.ACTION_UP && moved && !many && !following && t != null) {
                    t.computeCurrentVelocity(1000)
                    fling = elvia.navi.guidance.Fling.of(t.xVelocity.toDouble(), t.yVelocity.toDouble(), ctx.resources.displayMetrics.density.toDouble(), e.eventTime)
                }
                t?.recycle(); if (fling != null) wake() else calm()
            }
            false   // 지도 엔진도 그대로 받음
        }
    }
    /** 0.2.25 [line] 도로 선, [along] 그 선에서 지금 GPS 자리(m), [speed] m/s. 다음 GPS 까지도 그 선을 따라 계속 움직인다 */
    fun drive(line: List<LatLon>, along: Double, speed: Double) {
        motion.fix(line, along, speed, android.os.SystemClock.uptimeMillis())
        if (map == null || style == null) { motion.pose?.let { lastPos = it.at; lastRawBearing = it.bearing }; return }
        wake()
    }
    private fun stopMotion() { motion.reset(); glide = null; fling = null; ticking = false; android.view.Choreographer.getInstance().removeFrameCallback(frame) }
    /** 화면 신호에 맞춰 고르게(기기가 되면 초당 60장, 벅차면 30장): 차 표시와 지도를 같은 장면에서 함께 옮긴다 (따로 옮기면 차가 떨려 보임) */
    private val frame: android.view.Choreographer.FrameCallback = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(ns: Long) {
            if (!ticking) return
            if (view.windowVisibility != android.view.View.VISIBLE) { ticking = false; glide = null; fling = null; return }   // 화면이 안 보이면 쉼 (다음 GPS 때 다시 시작)
            val now = ns / 1_000_000   // uptimeMillis 와 같은 시계
            fling?.let { f -> val (x, y) = f.step(now); map?.scrollBy(x.toFloat(), y.toFloat()); if (f.done) { fling = null; calm() } }
            var idle = false
            if (pace.due(ns)) {
                val p = motion.step(now)
                if (p != null) follow(p.at, p.bearing, frame = true, at = now) else lastPos?.let { if (glide != null) follow(it, lastRawBearing, frame = true, at = now) }
                var turn = 0.0; if (following && p != null) turn = Math.abs((((if (northUp) 0.0 else p.bearing) - lastBearing + 540) % 360) - 180)
                idle = p == null || (p.settled && turn < 0.3 && Math.abs(zoomAim - zoomNow) < 0.001)
            }
            if (idle && glide == null && fling == null) { ticking = false; return }
            android.view.Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /** animMs>0: 버튼으로 시점을 바꿀 때 부드럽게 이동(주행 중 GPS 갱신은 0 = 즉시) */
    private val BROWSE_PREFETCH = 4   // 둘러볼 때는 성긴 지도를 먼저 깔아, 옮긴 쪽이 비어 보이지 않게
    private val CHUNK = 200
    /** 아래로 비운 높이(px). 차가 아래 막대에 가리지 않게 */
    var bottomGap: () -> Int = { 0 }
    private var carPos: LatLon? = null; private var carB = 0.0; private var turnAt = 0L
    /** frame: 주행 중 매 장면. 버튼으로 시점을 옮기는 중이면 그 움직임([glide])에 달리는 차의 자리를 섞음 */
    fun follow(pos: LatLon, bearing: Double, animMs: Int = 0, frame: Boolean = false, at: Long = android.os.SystemClock.uptimeMillis()) {
        val m = map ?: return; val s = style ?: return
        val now = at
        val same = carPos?.let { it.lat == pos.lat && it.lon == pos.lon } == true && Math.abs(((bearing - carB + 540) % 360) - 180) < 0.1
        // 0.2.42 손으로 지도를 옮기는 동안에는 차 표시를 초당 10번만 고침(매 장면 고치면 손을 따라오는 움직임이 끊김)
        if (!same && (following || !frame || now - carAt >= (if (busy) 200 else 100))) { carAt = now
            val f = Feature.fromGeometry(Point.fromLngLat(pos.lon, pos.lat)); f.addNumberProperty("b", bearing)
            s.getSourceAs<GeoJsonSource>("car")?.setGeoJson(f); carPos = pos; carB = bearing
        }
        lastPos = pos; lastRawBearing = bearing
        if (!following) return          // 사용자가 지도를 둘러보는 중: 차 표시만 옮긴다
        val bearing = if (northUp) 0.0 else bearing
        val zdt = (now - zoomAt).coerceIn(0L, 200L); zoomAt = now   // 1초에 최대 0.35단계
        zoomNow += (zoomAim - zoomNow).coerceIn(-0.00035 * zdt, 0.00035 * zdt)
        // 방향은 부드럽게 (급회전 때 화면이 휙 돌지 않게)
        var d = ((bearing - lastBearing + 540) % 360) - 180
        val bdt = (now - turnAt).coerceIn(0L, 200L); turnAt = now
        lastBearing = (lastBearing + d * (if (frame) 1 - Math.exp(-bdt / 250.0) else 1.0) + 360) % 360
        val dens = ctx.resources.displayMetrics.density
        val h = view.height.toDouble(); val w = view.width.toDouble()
        // 지도 영역 안에서 차 위치: 가로 720/1280, 세로 0.76 (확정 디자인 Map 기준, 창 비율 그대로)
        // 0.2.12 세로 화면: 가로 가운데, 세로 0.72 (아래 막대·빠른 메뉴가 두 줄로 쌓여 더 높음)
        val port = h > w * 1.1
        val left = (2 * (if (port) 0.5 else 0.5625) * w - w).coerceAtLeast(0.0); val top = (2 * (if (port) 0.72 else 0.76) * (h - bottomGap()) - h).coerceAtLeast(0.0)
        var c = elvia.navi.guidance.Cam(pos.lat, pos.lon, zoom + zoomNow, tilt, lastBearing, left, top)
        if (animMs > 0) { val b = m.cameraPosition; val t = b.target; val pad = b.padding
            glide = if (t == null) null else elvia.navi.guidance.Glide(elvia.navi.guidance.Cam(t.latitude, t.longitude, b.zoom, b.tilt, b.bearing, pad?.getOrNull(0) ?: 0.0, pad?.getOrNull(1) ?: 0.0), c, now, animMs, w, h, dens.toDouble())
            if (glide != null) { wake(); return } }
        glide?.let { g -> c = g.at(c, now); if (g.done(now)) glide = null }
        m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(LatLng(c.lat, c.lon)).zoom(c.zoom).tilt(c.tilt).bearing(c.bearing).padding(c.pl, c.pt, 0.0, 0.0).build()))
        lastTarget = LatLng(pos.lat, pos.lon)
        if (dens <= 0) Log.w("ELVIA", "density?")
    }
}
