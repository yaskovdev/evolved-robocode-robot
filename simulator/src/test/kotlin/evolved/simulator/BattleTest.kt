package evolved.simulator

import evolved.brain.Brain
import evolved.brain.BrainRobot
import evolved.brain.Genome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class BattleTest {

    private fun battle(a: RobotEntry, b: RobotEntry, seed: Long, rounds: Int = 10) =
        Battle(listOf(a, b), BattleRules(numRounds = rounds), seed).run()

    private val tracker = RobotEntry.fromClasspath("sample.Tracker")
    private val sittingDuck = RobotEntry.fromClasspath("sample.SittingDuck")

    @Test
    fun `same seed gives the same battle`() {
        val first = battle(tracker, sittingDuck, 42).map { it.score }
        val second = battle(tracker, sittingDuck, 42).map { it.score }
        assertEquals(first, second)
    }

    @Test
    fun `tracker destroys sitting duck`() {
        val (trackerResult, duckResult) = battle(tracker, sittingDuck, 1)
        assertEquals("sample.Tracker", trackerResult.name)
        assertEquals(10, trackerResult.firsts)
        assertEquals(0.0, duckResult.score)
        // Per round: 50 survival + 10 last survivor + 100 bullet damage + 20 kill bonus, ramming aside.
        assertTrue(trackerResult.score >= 1800, "Tracker score ${trackerResult.score}")
    }

    @Test
    fun `robots with the same name are numbered`() {
        val results = battle(tracker, tracker, 1, rounds = 1)
        assertEquals(listOf("sample.Tracker (1)", "sample.Tracker (2)"), results.map { it.name })
    }

    @Test
    fun `static fields are kept between rounds but not between battles`() {
        val counter = RobotEntry.fromClasspath("testrobots.StaticCounterRobot")
        TestObservations.take()
        val oneBattle = listOf<Any>("[1] 101", "[1, 2] 102", "[1, 2, 3] 103")
        // The class loader of the first battle is reused by the next ones (see RobotSource.isReusable).
        for (seed in 1L..3L) {
            battle(counter, sittingDuck, seed, rounds = 3)
            assertEquals(oneBattle, TestObservations.take())
        }
    }

    @Test
    fun `random numbers of robots depend on the seed only`() {
        val random = RobotEntry.fromClasspath("testrobots.RandomRobot")
        TestObservations.take()
        val first = battle(random, sittingDuck, 1, rounds = 2).map { it.score } + TestObservations.take()
        val second = battle(random, sittingDuck, 1, rounds = 2).map { it.score } + TestObservations.take()
        val other = battle(random, sittingDuck, 2, rounds = 2).map { it.score } + TestObservations.take()
        assertEquals(first, second)
        assertNotEquals(first, other)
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
        val gunner = RobotEntry.of("Gunner", BrainRobot::class.java) { BrainRobot(genome, DoubleArray(Brain.LONG_TERM)) }
        val (gunnerResult, duck) = battle(gunner, sittingDuck, 7)
        assertEquals(10, gunnerResult.firsts)
        assertEquals(0.0, duck.score)
    }
}
