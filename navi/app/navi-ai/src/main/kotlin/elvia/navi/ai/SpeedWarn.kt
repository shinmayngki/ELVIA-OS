package elvia.navi.ai

/**
 * 0.2.25 과속 경고음을 어떤 제한속도로 울릴지. null 이면 울리지 않음.
 * 보호구역에서는 앞에 실제 속도 단속(고정·구간)이 있을 때만 울린다. 신호 단속만 있는 카메라나 카메라가 없는 곳에서는
 * 들어갈 때 한 번 말하고 화면에만 표시한다. 보호구역 밖에서는 전처럼 도로 제한속도로도 울린다.
 */
object SpeedWarn {
    fun limit(cameraKmh: Int?, signalOnly: Boolean, sectionKmh: Int?, roadKmh: Int?, inZone: Boolean): Int? {
        val cam = cameraKmh?.takeIf { it > 0 && !signalOnly } ?: sectionKmh?.takeIf { it > 0 }
        return cam ?: roadKmh?.takeIf { !inZone || it > 50 }   // 50 넘는 도로는 학교 옆을 지나는 큰길
    }
}
