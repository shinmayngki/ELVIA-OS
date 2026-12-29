package kr.elvia.navi.data

import android.util.JsonReader
import android.util.Log
import elvia.navi.camera.Camera
import elvia.navi.camera.SectionData
import java.io.File

/**
 * 경찰청 단속카메라 표준데이터(kr-cameras.geojson, navi-cameras 릴리스) 읽기.
 * 파일 전체를 문자열로 올리지 않고 흘려 읽음 → 느린 기기에서 시작이 빠르고 메모리를 적게 씀
 */
object Cameras {
    fun load(f: File): List<Camera> {
        if (!f.exists()) { Log.w("ELVIA", "cameras missing: $f"); return emptyList() }
        val t = System.currentTimeMillis()
        val out = ArrayList<Camera>(30_000)
        runCatching {
            JsonReader(f.bufferedReader(bufferSize = 1 shl 16)).use { r ->
                r.beginObject()
                while (r.hasNext()) {
                    if (r.nextName() != "features") { r.skipValue(); continue }
                    r.beginArray()
                    var i = 0
                    while (r.hasNext()) { readFeature(r, i++)?.let { out += it } }
                    r.endArray()
                }
                r.endObject()
            }
        }.onFailure { Log.e("ELVIA", "cameras parse: $it") }
        Log.i("ELVIA", "cameras loaded: ${out.size} in ${System.currentTimeMillis() - t} ms")
        // 차로마다 한 줄씩 적힌 같은 자리 카메라는 하나로 (같은 말을 차로 수만큼 되풀이했음)
        return out.distinctBy { listOf(Math.round(it.lat * 1e4), Math.round(it.lon * 1e4), it.limitKmh, it.kind, it.schoolZone, it.section, it.direction) }
    }

    private fun readFeature(r: JsonReader, i: Int): Camera? {
        var lat = Double.NaN; var lon = Double.NaN
        val p = HashMap<String, String>()
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "geometry" -> { r.beginObject(); while (r.hasNext()) { if (r.nextName() == "coordinates") { r.beginArray(); lon = r.nextDouble(); lat = r.nextDouble(); while (r.hasNext()) r.skipValue(); r.endArray() } else r.skipValue() }; r.endObject() }
            "properties" -> { r.beginObject(); while (r.hasNext()) { val k = r.nextName(); if (r.peek() == android.util.JsonToken.NULL) { r.nextNull(); continue }
                if (r.peek() == android.util.JsonToken.BEGIN_OBJECT || r.peek() == android.util.JsonToken.BEGIN_ARRAY) r.skipValue() else p[k] = r.nextString() }; r.endObject() }
            else -> r.skipValue()
        }
        r.endObject()
        if (lat.isNaN()) return null
        val kind = p["단속종류"] ?: ""
        val limit = p["제한속도"]?.toIntOrNull() ?: 0
        return Camera(
            id = p["무인교통단속카메라관리번호"] ?: "c$i", lat = lat, lon = lon,
            // 0.2.16: 신호 단속 카메라에 적힌 제한속도도 살림 (전에는 0으로 버려 제한속도 표시·과속 경고가 빠졌음). 종류는 자료 그대로 '신호'로 말함
            limitKmh = if (kind.contains("속도") || p["과속경고"] == "1") limit else 0,
            kind = kind, schoolZone = (p["보호구역"] ?: "").contains("어린이"),
            section = SectionData.role(p["단속구간위치구분"] ?: "", p["설치장소"] ?: "", kind), sectionLenM = SectionData.lengthM(p["과속단속구간길이"] ?: ""),
            road = p["도로노선명"] ?: "", direction = SectionData.direction(p["설치장소"] ?: ""),
        )
    }
}
