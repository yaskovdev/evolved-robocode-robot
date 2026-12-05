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

    @Test
    fun `forward adds up the terms of each unit in the order of the weights`() {
        val random = Random(1)
        for (hidden in listOf(1, 7, 16, 33)) {
            val weights = DoubleArray(Network.weightCount(hidden)) { random.nextGaussian() }
            val network = Network(hidden, weights)
            repeat(1000) {
                val input = DoubleArray(Network.INPUTS) { random.nextDouble() * 2 - 1 }
                val out = DoubleArray(Network.OUTPUTS)
                network.forward(input, DoubleArray(hidden), out)
                var k = 0
                val h = DoubleArray(hidden) {
                    var sum = weights[k++]
                    for (i in 0 until Network.INPUTS) sum += weights[k++] * input[i]
                    Network.tanh(sum)
                }
                for (o in 0 until Network.OUTPUTS) {
                    var sum = weights[k++]
                    for (j in 0 until hidden) sum += weights[k++] * h[j]
                    assertEquals(Network.tanh(sum).toRawBits(), out[o].toRawBits())
                }
            }
        }
    }
}
