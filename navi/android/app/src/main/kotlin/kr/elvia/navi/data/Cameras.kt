package kr.elvia.navi.data

import android.util.Log
import elvia.navi.camera.Camera
import org.json.JSONObject
import java.io.File

/** 경찰청 단속카메라 표준데이터(kr-cameras.geojson, navi-cameras 릴리스) 읽기 */
object Cameras {
    fun load(f: File): List<Camera> {
        if (!f.exists()) { Log.w("ELVIA", "cameras missing: $f"); return emptyList() }
        val feats = JSONObject(f.readText()).getJSONArray("features")
        val out = ArrayList<Camera>(feats.length())
        for (i in 0 until feats.length()) {
            val ft = feats.getJSONObject(i); val p = ft.getJSONObject("properties"); val c = ft.getJSONObject("geometry").getJSONArray("coordinates")
            val kind = p.optString("단속종류")
            val limit = p.optString("제한속도").toIntOrNull() ?: 0
            out += Camera(
                id = p.optString("무인교통단속카메라관리번호", "c$i"), lat = c.getDouble(1), lon = c.getDouble(0),
                limitKmh = if (kind.contains("속도") || p.optString("과속경고") == "1" && !kind.contains("신호")) limit else 0,
                kind = kind, schoolZone = p.optString("보호구역").contains("어린이"),
            )
        }
        Log.i("ELVIA", "cameras loaded: ${out.size}")
        return out
    }
}
