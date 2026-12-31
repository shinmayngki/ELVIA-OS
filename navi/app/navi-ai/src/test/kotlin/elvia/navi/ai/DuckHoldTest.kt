package elvia.navi.ai
import kotlin.test.*

class DuckHoldTest {
    @Test fun normalSpeech() { val d = DuckHold(); d.speech(0); assertTrue(d.holding(3000)); d.speechEnd(3000); assertTrue(d.holding(3500)); assertFalse(d.holding(3700)) }
    @Test fun missedEndStillReturns() { val d = DuckHold(); d.speech(0); assertFalse(d.holding(15_001)) }
    @Test fun effectAfterMissedEndReturns() { val d = DuckHold(); d.speech(0); d.effect(20_000); assertTrue(d.holding(21_000)); assertFalse(d.holding(21_801)) }
    @Test fun effectBeforeSpeechKeepsHolding() { val d = DuckHold(); d.effect(0); d.speech(450); assertTrue(d.holding(2500)); d.speechEnd(2600); assertFalse(d.holding(3201)) }
    @Test fun effectDuringSpeechDoesNotCutIt() { val d = DuckHold(); d.speech(0); d.effect(1000); assertTrue(d.holding(5000)) }
    /** GPS 1초 간격이면 경고음은 2초마다 → 그 사이 음악이 커지지 않아야 하고, 멈추면 3초 뒤 돌아와야 함 */
    @Test fun repeatedWarningDoesNotPump() { val d = DuckHold(); for (t in 0L..20_000L step 100) { if (t % 2000 == 0L) d.effect(t, true); assertTrue(d.holding(t), "$t") }; assertFalse(d.holding(23_001)) }
}
