package elvia.navi.ai

/** 실제 내비 엔진(지도·경로·설정)에 연결되는 출입구. 앱에서는 MapLibre·GraphHopper·설정 저장소가 구현한다. */
interface NaviPort {
    fun currentPosition(): Place?
    fun searchNearby(category: PlaceCategory, limit: Int = 5): List<Place>
    fun searchPlace(query: String, limit: Int = 5): List<Place>
    fun startGuidance(dest: Place): Boolean
    fun addWaypoint(p: Place): Boolean
    fun stopGuidance()
    fun reroute(): Boolean
    fun setViewMode(m: ViewMode)
    fun setCameraDistance(band: String?, meters: Int): Boolean
    fun setVolume(t: VolumeTarget, level: Int)
    fun volume(t: VolumeTarget): Int
    fun status(): GuidanceStatus
}

data class GuidanceStatus(
    val guiding: Boolean, val destination: Place? = null, val remainingMeters: Int = 0, val remainingSeconds: Int = 0,
    val viewMode: ViewMode = ViewMode.DRIVE_3D, val speedLimit: Int? = null, val addressText: String = "",
    val nextRestArea: Pair<String, Int>? = null, val waypoints: Int = 0,
)

/** 실행 결과: 성공 여부는 실행 뒤 실제 상태를 다시 읽어 확인한다 (요구사항: "실행 성공 여부를 실제 결과로 확인") */
data class ExecResult(val ok: Boolean, val speech: String, val needsChoice: List<Place> = emptyList())

/** Executor AI: 해석된 명령을 실행하고 결과를 검증해 말로 돌려준다 */
class Executor(private val port: NaviPort, private val places: PlaceStore, private val clock: () -> Long = System::currentTimeMillis) {

    fun execute(cmd: NaviCommand): ExecResult = when (cmd) {
        is NaviCommand.GoHome -> goSaved("집", "집이 아직 등록되지 않았어요. 집에 도착했을 때 '여기 집으로 저장'이라고 말해 주세요.")
        is NaviCommand.GoWork -> goSaved("회사", "회사가 아직 등록되지 않았어요. 회사에서 '여기 회사로 저장'이라고 말해 주세요.")
        is NaviCommand.GoFavorite -> goSaved(cmd.name, "'${cmd.name}' 즐겨찾기를 찾지 못했어요.")
        is NaviCommand.SearchNearby -> {
            val r = port.searchNearby(cmd.category)
            when {
                r.isEmpty() -> ExecResult(false, "근처에 ${cmd.category.korean}을 찾지 못했어요.")
                else -> start(r.first(), prefix = "가장 가까운 ${cmd.category.korean}, ")
            }
        }
        is NaviCommand.SearchPlace -> {
            val r = port.searchPlace(cmd.query)
            when (r.size) {
                0 -> ExecResult(false, "'${cmd.query}'을 찾지 못했어요. 다시 말씀해 주세요.")
                1 -> start(r.first())
                else -> ExecResult(true, "'${cmd.query}' 검색 결과가 ${r.size}곳이에요. 몇 번째로 갈까요? 1번 ${r[0].name}, 2번 ${r[1].name}.", r)
            }
        }
        is NaviCommand.AddWaypoint -> {
            if (!port.status().guiding) ExecResult(false, "지금은 길안내 중이 아니라서 경유지를 넣을 수 없어요.")
            else {
                val r = cmd.category?.let { port.searchNearby(it) } ?: port.searchPlace(cmd.query ?: "")
                val p = r.firstOrNull()
                if (p == null) ExecResult(false, "경유할 곳을 찾지 못했어요.")
                else {
                    val before = port.status().waypoints
                    val ok = port.addWaypoint(p) && port.status().waypoints == before + 1
                    ExecResult(ok, if (ok) "${p.name}을 경유지로 추가했어요." else "경유지를 추가하지 못했어요.")
                }
            }
        }
        is NaviCommand.CancelGuidance -> {
            port.stopGuidance()
            val ok = !port.status().guiding
            ExecResult(ok, if (ok) "길안내를 종료할게요." else "길안내를 종료하지 못했어요.")
        }
        is NaviCommand.Reroute -> {
            if (!port.status().guiding) ExecResult(false, "길안내 중이 아니에요.")
            else { val ok = port.reroute(); ExecResult(ok, if (ok) "경로를 다시 찾았어요." else "다른 경로를 찾지 못했어요.") }
        }
        is NaviCommand.SetViewMode -> {
            port.setViewMode(cmd.mode)
            val ok = port.status().viewMode == cmd.mode
            ExecResult(ok, if (ok) "${cmd.mode.korean} 화면으로 바꿨어요." else "화면을 바꾸지 못했어요.")
        }
        is NaviCommand.SetCameraDistance -> {
            val m = CAMERA_CHOICES.minByOrNull { Math.abs(it - cmd.meters) }!!
            val ok = port.setCameraDistance(cmd.band, m)
            val who = cmd.band?.let { "$it 구간" } ?: "모든 속도 구간"
            ExecResult(ok, if (ok) "$who 카메라 안내를 ${m}미터 앞으로 바꿨어요." else "카메라 안내 거리를 바꾸지 못했어요.")
        }
        is NaviCommand.SetVolume -> {
            val cur = port.volume(cmd.target)
            val target = (cmd.level ?: (cur + (cmd.change ?: 0) * 10)).coerceIn(0, 100)
            port.setVolume(cmd.target, target)
            val ok = port.volume(cmd.target) == target
            ExecResult(ok, if (ok) "${cmd.target.korean} 크기를 ${target}으로 맞췄어요." else "소리 크기를 바꾸지 못했어요.")
        }
        is NaviCommand.Ask -> answer(cmd.what)
        is NaviCommand.SaveCurrentAs -> {
            val here = port.currentPosition()
            if (here == null) ExecResult(false, "현재 위치를 아직 잡지 못했어요.")
            else { places.setFavorite(cmd.name, here.copy(name = cmd.name)); ExecResult(true, "지금 위치를 '${cmd.name}'(으)로 저장했어요.") }
        }
        is NaviCommand.Unknown -> ExecResult(false, "")
    }

    private fun goSaved(key: String, missing: String): ExecResult =
        places.favorite(key)?.let { start(it) } ?: ExecResult(false, missing)

    private fun start(p: Place, prefix: String = ""): ExecResult {
        val ok = port.startGuidance(p) && port.status().let { it.guiding && it.destination?.name == p.name }
        if (ok) {
            val c = java.util.Calendar.getInstance().apply { timeInMillis = clock() }
            val wd = (c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 + 1   // 월=1 … 일=7
            places.addRecent(p, clock(), wd, c.get(java.util.Calendar.HOUR_OF_DAY))
            val s = port.status()
            return ExecResult(true, "$prefix${p.name}(으)로 안내를 시작할게요. ${km(s.remainingMeters)}, 약 ${min(s.remainingSeconds)} 걸려요.")
        }
        return ExecResult(false, "${p.name}까지 경로를 찾지 못했어요.")
    }

    private fun answer(q: Question): ExecResult {
        val s = port.status()
        return when (q) {
            Question.CURRENT_LOCATION -> ExecResult(s.addressText.isNotBlank(), if (s.addressText.isNotBlank()) "지금 ${s.addressText}이에요." else "현재 위치를 확인하지 못했어요.")
            Question.SPEED_LIMIT -> ExecResult(s.speedLimit != null, s.speedLimit?.let { "이 도로의 제한속도는 ${it}킬로미터예요." } ?: "이 도로의 제한속도 정보가 없어요.")
            else -> if (!s.guiding) ExecResult(false, "지금은 길안내 중이 아니에요.") else when (q) {
                Question.REMAINING_TIME -> ExecResult(true, "도착까지 약 ${min(s.remainingSeconds)} 남았어요.")
                Question.REMAINING_DISTANCE -> ExecResult(true, "도착까지 ${km(s.remainingMeters)} 남았어요.")
                Question.ARRIVAL_TIME -> {
                    val c = java.util.Calendar.getInstance().apply { timeInMillis = clock() + s.remainingSeconds * 1000L }
                    ExecResult(true, "${c.get(java.util.Calendar.HOUR_OF_DAY)}시 ${c.get(java.util.Calendar.MINUTE)}분쯤 도착해요.")
                }
                Question.NEXT_REST_AREA -> s.nextRestArea?.let { ExecResult(true, "다음 휴게소는 ${it.first}, ${km(it.second)} 앞이에요.") }
                    ?: ExecResult(false, "경로에 휴게소가 없어요.")
                else -> ExecResult(false, "")
            }
        }
    }

    companion object {
        val CAMERA_CHOICES = listOf(100, 200, 300, 500, 700, 1000)
        fun km(m: Int) = if (m < 1000) "${m}미터" else "%.1f킬로미터".format(m / 1000.0).replace(".0킬로", "킬로")
        fun min(s: Int) = if (s < 3600) "${(s + 30) / 60}분" else "${s / 3600}시간 ${(s % 3600) / 60}분"
    }
}
