package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EveningStageTest {
    @Test
    fun `after a failure there is the bowl, and nobody asks again before the app is opened anew`() {
        for (state in EveningStage.entries) assertEquals(EveningStage.BOWL, state.after(StageEvent.FAILED))
        for (event in StageEvent.entries - StageEvent.AFRESH) assertEquals(EveningStage.BOWL, EveningStage.BOWL.after(event))
        assertEquals(EveningStage.NONE, EveningStage.BOWL.after(StageEvent.AFRESH))
    }

    @Test
    fun `it is asked for only where there is none, and never opens for the garden to run into`() {
        for (state in EveningStage.entries) {
            assertEquals(state == EveningStage.NONE, state != EveningStage.ASKED && state.after(StageEvent.ASK) == EveningStage.ASKED)
            assertTrue(state.after(StageEvent.LEAVE).let { it.clear || it == EveningStage.GOES })
        }
        assertEquals(EveningStage.GOES, EveningStage.GOES.after(StageEvent.CAME))
        assertEquals(EveningStage.NONE, EveningStage.NONE.after(StageEvent.CAME))
    }

    @Test
    fun `the evening waits only while a stage may still come`() {
        assertEquals(setOf(EveningStage.OPEN, EveningStage.BOWL), EveningStage.entries.filter { it.decided }.toSet())
        assertEquals(setOf(EveningStage.NONE, EveningStage.BOWL), EveningStage.entries.filter { it.clear }.toSet())
    }
}
