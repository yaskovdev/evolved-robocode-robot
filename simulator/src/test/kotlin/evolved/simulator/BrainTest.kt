package evolved.simulator

import evolved.brain.Actuators
import evolved.brain.Brain
import evolved.brain.Genome
import kotlin.test.Test
import kotlin.test.assertEquals

class BrainTest {

    private class Recorder : Actuators {
        val ahead = ArrayList<Double>()
        override fun setAhead(distance: Double) {
            ahead += distance
        }
        override fun setTurnRightRadians(radians: Double) {}
        override fun setTurnGunRightRadians(radians: Double) {}
        override fun setTurnRadarRightRadians(radians: Double) {}
        override fun setMaxVelocity(velocity: Double) {}
        override fun setMaxTurnRate(degrees: Double) {}
        override fun setFire(power: Double) {}
        override fun setAdjustGunForRobotTurn(independent: Boolean) {}
        override fun setAdjustRadarForGunTurn(independent: Boolean) {}
        override fun setAdjustRadarForRobotTurn(independent: Boolean) {}
    }

    private fun genome(tick: String) = Genome.parse(
        "evolved-genome 1\nprogram 0 ${tick.trim().lines().size}\n${tick.trimIndent()}\n" +
            (1 until Brain.CONTEXTS).joinToString("") { "program $it 0\n" }
    )

    private fun tick(genome: Genome, longTerm: DoubleArray): List<Double> {
        val recorder = Recorder()
        Brain(genome, longTerm).run(Brain.TICK, 0.0, 0.0, 0.0, 0.0, 0.0, recorder)
        return recorder.ahead
    }

    @Test
    fun `loop fills the long-term memory, which outlives the brain`() {
        // do { m0 += 1; long[m0] = m0 } while (m0 < 10); m1 = long[5] + long[300]; ahead(m1)
        val genome = genome(
            """
            ADD 0 0 37 1.0
            STORE 0 0 0 0.0
            BACK_IF_LESS 1 0 37 10.0
            LOAD 1 0 37 5.0
            LOAD 2 0 37 300.0
            ADD 1 1 2 0.0
            AHEAD 0 0 1 0.0
            """
        )
        val longTerm = DoubleArray(Brain.LONG_TERM)
        assertEquals(listOf(5.0), tick(genome, longTerm))
        assertEquals(10.0, longTerm[10])
        longTerm[44] = 7.0 // 300 mod 256
        assertEquals(listOf(12.0), tick(genome, longTerm))
    }

    @Test
    fun `endless loop stops when the budget is spent`() {
        val genome = genome(
            """
            ADD 0 0 37 1.0
            BACK_IF_LESS 0 0 37 1.0E9
            AHEAD 0 0 0 0.0
            """
        )
        assertEquals(listOf(Brain.STEPS / 2.0), tick(genome, DoubleArray(Brain.LONG_TERM)))
    }
}
