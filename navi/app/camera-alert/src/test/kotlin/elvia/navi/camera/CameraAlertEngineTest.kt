package elvia.navi.camera

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.cos

/** 가상 주행으로 속도별 안내 거리를 검증한다. 결과 로그는 build/sim-report.txt 에 남긴다. */
class CameraAlertEngineTest {

    companion object {
        val report = StringBuilder()
        // 서울 세종대로 부근을 기준점으로 북쪽으로 달리는 가상 도로
        const val LAT0 = 37.5600
        const val LON0 = 126.9770
        fun north(m: Double) = LAT0 + m / 111_320.0
        fun east(m: Double) = LON0 + m / (111_320.0 * cos(Math.toRadians(LAT0)))

        /** 따옴표 안 쉼표를 처리하는 간단한 CSV 분리 (설치장소에 쉼표가 들어 있음) */
        fun csvSplit(line: String): List<String> {
            val out = mutableListOf<String>(); val sb = StringBuilder(); var q = false; var i = 0
            while (i < line.length) {
                val ch = line[i]
                when {
                    ch == '"' && q && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                    ch == '"' -> q = !q
                    ch == ',' && !q -> { out += sb.toString(); sb.clear() }
                    else -> sb.append(ch)
                }
                i++
            }
            out += sb.toString(); return out
        }

        fun save() = File("build/sim-report.txt").apply { parentFile.mkdirs() }.writeText(report.toString())
    }

    private val cam50 = Camera("C1", north(2000.0), LON0, 50, "속도", false)

    /** 카메라 2km 앞에서 출발해 일정 속도(또는 속도 함수)로 북쪽으로 달리며 1초마다 GPS를 넣는다 */
    private fun drive(
        title: String, cams: List<Camera>, speed: (Double) -> Double,
        settings: CameraAlertSettings = CameraAlertSettings(), heading: Double = 0.0,
        laneOffsetM: Double = 0.0, external: Boolean = false,
    ): List<CameraAlert> {
        val eng = CameraAlertEngine(cams, settings).apply { externalNaviGuiding = external }
        val alerts = mutableListOf<CameraAlert>()
        var pos = 0.0
        var t = 0L
        val dir = if (heading == 180.0) -1 else 1
        if (dir == -1) pos = 4000.0
        while (pos in -10.0..4010.0) {
            val v = speed(pos)
            alerts += eng.onFix(Fix(north(pos), east(laneOffsetM), v, heading, t))
            pos += dir * v / 3.6
            t += 1000
        }
        report.appendLine("■ $title")
        if (alerts.isEmpty()) report.appendLine("   (안내 없음)")
        alerts.forEach {
            report.appendLine("   ${it.stageMeters}m 단계 (실제 ${it.actualMeters}m, 구간 ${it.bandName}, 초과 ${it.speeding}) → \"${it.speech}\"")
        }
        save()
        return alerts
    }

    @Test fun `저속 30km면 100m 앞 한 번`() {
        val a = drive("저속 30km/h", listOf(cam50), { 30.0 })
        assertEquals(listOf(100), a.map { it.stageMeters })
    }

    @Test fun `보통 60km면 300m 그리고 100m`() {
        val a = drive("보통 60km/h", listOf(cam50), { 60.0 })
        assertEquals(listOf(300, 100), a.map { it.stageMeters })
        assertTrue(a.first().speeding)
    }

    @Test fun `고속 100km면 500 300 100`() {
        val a = drive("고속 100km/h (제한 50 → 초과 경고)", listOf(cam50), { 100.0 })
        assertEquals(listOf(500, 300, 100), a.map { it.stageMeters })
        assertTrue(a.all { it.speeding })
        assertTrue("속도를 줄이세요" in a.first().speech)
        // 각 안내는 해당 거리에 늦지 않게(지나치지 않고), 너무 이르지도 않게(+70m 이내) 나와야 함
        a.forEach { assertTrue(it.actualMeters in it.stageMeters..(it.stageMeters + 70), "${it.stageMeters} vs ${it.actualMeters}") }
    }

    @Test fun `사용자 설정 - 저속 200m 보통 400m 고속 700m`() {
        val s = CameraAlertSettings(bands = listOf(
            SpeedBand("저속", 50.0, 200), SpeedBand("보통", 90.0, 400), SpeedBand("고속", Double.POSITIVE_INFINITY, 700)))
        assertEquals(listOf(200, 100), drive("설정 변경: 저속 45km/h", listOf(cam50), { 45.0 }, s).map { it.stageMeters })
        assertEquals(listOf(400, 300, 100), drive("설정 변경: 보통 70km/h", listOf(cam50), { 70.0 }, s).map { it.stageMeters })
        val fast = drive("설정 변경: 고속 110km/h", listOf(cam50), { 110.0 }, s)
        assertEquals(listOf(700, 500, 300, 100), fast.map { it.stageMeters })
        assertTrue(fast.all { it.actualMeters >= it.stageMeters }, "고속에서도 안내가 늦으면 안 됨")
    }

    @Test fun `단계 안내 끄면 처음 한 번만`() {
        val a = drive("단계 안내 끔, 100km/h", listOf(cam50), { 100.0 }, CameraAlertSettings(stepAnnouncements = false))
        assertEquals(listOf(500), a.map { it.stageMeters })
    }

    @Test fun `제한속도 이하면 소리 없이 화면만 (옵션)`() {
        val a = drive("규정속도 45km/h + 초과 시에만 소리", listOf(cam50), { 45.0 },
            CameraAlertSettings(soundOnlyWhenSpeeding = true))
        assertTrue(a.isNotEmpty() && a.none { it.playSound })
    }

    @Test fun `지나온 카메라와 옆 도로 카메라는 안내 안 함`() {
        assertTrue(drive("반대 방향으로 멀어짐", listOf(Camera("B", north(-500.0), LON0, 50, "속도", false)),
            { 80.0 }).isEmpty())
        assertTrue(drive("80m 옆 평행 도로의 카메라", listOf(cam50), { 80.0 }, laneOffsetM = 80.0).isEmpty())
    }

    @Test fun `다른 내비가 길안내 중이면 끔`() {
        assertTrue(drive("외부 내비 길안내 중", listOf(cam50), { 100.0 }, external = true).isEmpty())
    }

    @Test fun `감속하며 접근해도 단계마다 한 번씩만`() {
        // 고속으로 접근하다 300m 부근에서 40km로 감속
        val a = drive("100km/h → 300m 앞에서 40km/h로 감속", listOf(cam50), { p -> if (p < 1700) 100.0 else 40.0 })
        assertEquals(listOf(500, 300, 100), a.map { it.stageMeters })
    }

    @Test fun `빠르면 최소 12초 앞에서 처음 안내`() {
        val all100 = CameraAlertSettings(bands = listOf(SpeedBand("저속", 40.0, 100), SpeedBand("보통", 80.0, 100), SpeedBand("고속", Double.POSITIVE_INFINITY, 100)))
        assertEquals(listOf(400, 300, 100), drive("모두 100m 설정, 110km/h", listOf(cam50), { 110.0 }, all100).map { it.stageMeters })
        assertEquals(listOf(100), drive("최소 시간 끔, 110km/h", listOf(cam50), { 110.0 }, all100.copy(minWarnSeconds = 0.0)).map { it.stageMeters })
        assertEquals(1000, CameraAlertSettings().firstAlertFor(500, 400.0))
    }

    @Test fun `어린이보호구역 문구`() {
        val school = Camera("S", north(2000.0), LON0, 30, "신호", true)
        val a = drive("어린이보호구역 30, 40km/h", listOf(school), { 40.0 })
        assertEquals(listOf(300, 100), a.map { it.stageMeters })
        assertTrue("어린이보호구역" in a.first().speech && a.first().speeding)
    }

    @Test fun `실제 전국 데이터로 세종대로 북쪽 주행`() {
        val f = File(System.getenv("CAMERAS_CSV") ?: "kr-cameras.csv")
        if (!f.exists()) { report.appendLine("■ 실제 데이터 시험: kr-cameras.csv 없음 (건너뜀)"); save(); return }
        val lines = f.readLines().drop(1)
        val cams = lines.mapNotNull { l ->
            val c = csvSplit(l)
            if (c.size < 19) return@mapNotNull null
            // 열: 0 관리번호, 7 위도, 8 경도, 10 제한속도, 13 보호구역구분, 16 단속종류
            Camera(c[0], c[7].toDoubleOrNull() ?: return@mapNotNull null, c[8].toDoubleOrNull() ?: return@mapNotNull null,
                c[10].toIntOrNull() ?: 0, c[16], c[13] == "2")
        }
        val t0 = System.nanoTime()
        val eng = CameraAlertEngine(cams)
        val build = (System.nanoTime() - t0) / 1e6
        // 서울역 → 광화문 → 경복궁 (세종대로를 북쪽으로)
        val path = listOf(37.5547 to 126.9707, 37.5600 to 126.9752, 37.5660 to 126.9769, 37.5715 to 126.9768, 37.5760 to 126.9768)
        val out = mutableListOf<CameraAlert>()
        var t = 0L; var calls = 0; var maxMs = 0.0
        for ((a, b) in path.zipWithNext()) {
            val (d, brg) = CameraAlertEngine.distanceAndBearing(a.first, a.second, b.first, b.second)
            val steps = (d / (50 / 3.6)).toInt()
            for (i in 0 until steps) {
                val f2 = i.toDouble() / steps
                val s = System.nanoTime()
                out += eng.onFix(Fix(a.first + (b.first - a.first) * f2, a.second + (b.second - a.second) * f2, 50.0, brg, t))
                maxMs = maxOf(maxMs, (System.nanoTime() - s) / 1e6); calls++; t += 1000
            }
        }
        report.appendLine("■ 실제 데이터: 카메라 ${cams.size}대 불러오기 ${"%.0f".format(build)}ms, GPS ${calls}회 처리, 1회 최대 ${"%.2f".format(maxMs)}ms")
        out.forEach { report.appendLine("   ${it.camera.id} ${it.stageMeters}m (실제 ${it.actualMeters}m) → \"${it.speech}\"") }
        save()
        assertTrue(cams.size > 40_000)
        assertTrue(maxMs < 20.0, "GPS 1회 처리 20ms 이내")
    }
}
