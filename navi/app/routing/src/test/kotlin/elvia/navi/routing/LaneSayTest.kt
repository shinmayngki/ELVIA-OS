package elvia.navi.routing
import kotlin.test.*

class LaneSayTest {
    private fun say(s: String) = LaneIndex.say(s.map { Lane(emptyList(), it == 'o') })
    @Test fun words() {
        assertEquals("1차로로 주행하세요.", say("oxx")); assertEquals("3차로로 주행하세요.", say("xxo")); assertEquals("1, 2차로로 주행하세요.", say("oox")); assertEquals("2, 3차로로 주행하세요.", say("xoox"))
        assertEquals("왼쪽 차로로 주행하세요.", say("ooox")); assertEquals("오른쪽 차로로 주행하세요.", say("xooo")); assertEquals("가운데 차로로 주행하세요.", say("xooox"))
        assertNull(say("ooo")); assertNull(say("xxx")); assertNull(say("oxo")); assertNull(say(""))
    }
}
