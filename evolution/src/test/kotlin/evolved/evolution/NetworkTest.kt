package evolved.evolution

import evolved.brain.Network
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NetworkTest {

    @Test
    fun `fast tanh matches Math tanh`() {
        val random = Random(1)
        repeat(1_000_000) {
            val x = (random.nextDouble() - 0.5) * 100
            val error = Math.abs(Network.tanh(x) - Math.tanh(x))
            assertTrue(error < 1e-15, "tanh($x) is off by $error")
        }
        assertEquals(0.0, Network.tanh(0.0))
        assertEquals(1.0, Network.tanh(1000.0))
        assertEquals(-1.0, Network.tanh(-1000.0))
    }
}
