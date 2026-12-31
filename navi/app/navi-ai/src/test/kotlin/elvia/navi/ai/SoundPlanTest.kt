package elvia.navi.ai
import kotlin.test.*

class SoundPlanTest {
    @Test fun defaults() { for (c in Cue.entries) assertTrue(c.default in c.options, c.key)
        assertEquals("off", Cue.GPS_LOST.default); assertEquals("off", Cue.GPS_BACK.default); assertEquals("voice", SoundPlan.mode(Cue.CAMERA, "이상한 값")); assertEquals("both", SoundPlan.mode(Cue.CAMERA, "both"))
        assertEquals("voice", SoundPlan.mode(Cue.TURN, "off")) }   // 회전 안내는 끌 수 없음
    @Test fun noDoubleSoundButNeverSilent() { assertFalse(SoundPlan.sounds("voice", true)); assertTrue(SoundPlan.sounds("voice", false)); assertTrue(SoundPlan.sounds("both", true)); assertFalse(SoundPlan.sounds("off", false)); assertFalse(SoundPlan.speaks("sound")) }
    private fun run(c: SpeedCue, from: Long, to: Long, over: Double?, mode: String = "first", talk: Boolean = true, slow: Long = SpeedCue.FAR) = (from..to step 100).mapNotNull { t -> c.step(t, over, mode, talk, slow).takeIf { it != SpeedCue.Act.NONE }?.let { t to it } }
    @Test fun saysOnceThenBeeps() { val c = SpeedCue(); val r = run(c, 0, 12_000, 0.1)
        assertEquals(0L to SpeedCue.Act.SAY, r.first()); assertEquals(1, r.count { it.second == SpeedCue.Act.SAY }); assertTrue(r[1].first >= 5000 && r[1].second == SpeedCue.Act.BEEP, "$r"); assertTrue(r.size in 5..9, "$r") }
    @Test fun farOverBeepsAtOnce() { val r = run(SpeedCue(), 0, 1000, 0.3); assertEquals(0L to SpeedCue.Act.BEEP_HI, r.first()); assertTrue(r.none { it.second == SpeedCue.Act.SAY }) }
    @Test fun notRepeatedWithinAMinute() { val c = SpeedCue(); run(c, 0, 3000, 0.1); val r = run(c, 20_000, 21_000, 0.1); assertEquals(SpeedCue.Act.BEEP, r.first().second); assertEquals(SpeedCue.Act.SAY, run(c, 90_000, 90_200, 0.1).first().second) }
    @Test fun waitsForCameraSpeech() { val r = run(SpeedCue(), 1000, 8000, 0.1, slow = 500); assertTrue(r.none { it.second == SpeedCue.Act.SAY }); assertTrue(r.first().first >= 5500, "$r") }
    @Test fun mutedVoiceBeeps() { assertEquals(SpeedCue.Act.BEEP, run(SpeedCue(), 0, 100, 0.1, talk = false).first().second); assertEquals(SpeedCue.Act.BEEP, run(SpeedCue(), 0, 100, 0.1, "sound").first().second); assertTrue(run(SpeedCue(), 0, 5000, 0.5, "off").isEmpty()); assertTrue(run(SpeedCue(), 0, 5000, null).isEmpty()) }
}
