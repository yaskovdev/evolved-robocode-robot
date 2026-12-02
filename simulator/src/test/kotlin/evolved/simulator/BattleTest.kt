package evolved.simulator

import evolved.brain.Genome
import evolved.simulator.sample.SittingDuck
import evolved.simulator.sample.Tracker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BattleTest {

    private fun battle(a: RobotEntry, b: RobotEntry, seed: Long, rounds: Int = 10) =
        Battle(listOf(a, b), BattleRules(numRounds = rounds), seed).run()

    private val tracker = RobotEntry("sample.Tracker") { Tracker() }
    private val sittingDuck = RobotEntry("sample.SittingDuck") { SittingDuck() }

    @Test
    fun `same seed gives the same battle`() {
        val first = battle(tracker, sittingDuck, 42).map { it.score }
        val second = battle(tracker, sittingDuck, 42).map { it.score }
        assertEquals(first, second)
    }

    @Test
    fun `tracker destroys sitting duck`() {
        val (trackerResult, duckResult) = battle(tracker, sittingDuck, 1)
        assertEquals(10, trackerResult.firsts)
        assertEquals(0.0, duckResult.score)
        // Per round: 50 survival + 10 last survivor + 100 bullet damage + 20 kill bonus, ramming aside.
        assertTrue(trackerResult.score >= 1800, "Tracker score ${trackerResult.score}")
    }

    @Test
    fun `hand written genome aims and shoots`() {
        val genome = Genome.parse(
            """
            evolved-genome 1
            program 0 1
            TURN_RADAR 0 0 37 10.0
            program 1 5
            ADD 0 18 32 0.0
            SUB 0 0 19 0.0
            NORMAL_ANGLE 0 0 0 0.0
            TURN_GUN 0 0 0 0.0
            FIRE 0 0 37 2.0
            program 2 0
            program 3 0
            program 4 0
            program 5 0
            program 6 0
            program 7 0
            """
        )
        val (gunner, duck) = battle(RobotEntry("Gunner") { SimEvolvedRobot(genome) }, sittingDuck, 7)
        assertEquals(10, gunner.firsts)
        assertEquals(0.0, duck.score)
    }
}
