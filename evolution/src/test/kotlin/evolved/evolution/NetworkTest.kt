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

    @Test
    fun `a plastic network without alpha computes what the fixed one does, and learns with alpha`() {
        val random = Random(7)
        val hidden = 16
        val fixed = Network(hidden, DoubleArray(Network.weightCount(hidden)) { random.nextGaussian() })
        val plastic = fixed.toPlastic()
        val modulator = Network.weightCount(hidden) + Network.traceCount(hidden)
        for (i in modulator until plastic.weights.size) plastic.weights[i] = random.nextGaussian()
        val learning = Network(hidden, true, plastic.weights.copyOf())
        for (i in Network.weightCount(hidden) until modulator) learning.weights[i] = random.nextGaussian()
        assertEquals(learning.format(), Network.parse(learning.format()).format())

        val trace = DoubleArray(Network.traceCount(hidden))
        val learningTrace = DoubleArray(Network.traceCount(hidden))
        val scratch = DoubleArray(Network.traceCount(hidden))
        var differs = false
        repeat(50) {
            val input = DoubleArray(Network.INPUTS) { random.nextDouble() * 2 - 1 }
            val expected = DoubleArray(Network.OUTPUTS).also { fixed.forward(input, DoubleArray(hidden), it) }
            val actual = DoubleArray(Network.OUTPUTS).also { plastic.forward(input, DoubleArray(hidden), it, trace, scratch) }
            val learnt = DoubleArray(Network.OUTPUTS).also { learning.forward(input, DoubleArray(hidden), it, learningTrace, scratch) }
            assertEquals(expected.map { it.toRawBits() }, actual.map { it.toRawBits() })
            if (!expected.contentEquals(learnt)) differs = true
        }
        assertTrue(trace.any { it != 0.0 }, "The traces learn even when they do not matter")
        assertTrue(differs, "With alpha the traces change what the network does")
    }
}
