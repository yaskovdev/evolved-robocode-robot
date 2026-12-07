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
                val input = DoubleArray(network.inputs) { random.nextDouble() * 2 - 1 }
                val out = DoubleArray(network.outputs)
                network.forward(input, DoubleArray(hidden), out)
                var k = 0
                val h = DoubleArray(hidden) {
                    var sum = weights[k++]
                    for (i in 0 until network.inputs) sum += weights[k++] * input[i]
                    Network.tanh(sum)
                }
                for (o in 0 until network.outputs) {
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
        val modulator = Network.weightCount(hidden) + fixed.traceCount()
        for (i in modulator until plastic.weights.size) plastic.weights[i] = random.nextGaussian()
        val learning = Network(hidden, true, plastic.weights.copyOf())
        for (i in Network.weightCount(hidden) until modulator) learning.weights[i] = random.nextGaussian()
        assertEquals(learning.format(), Network.parse(learning.format()).format())

        val trace = DoubleArray(fixed.traceCount())
        val learningTrace = DoubleArray(fixed.traceCount())
        val scratch = DoubleArray(fixed.traceCount())
        var differs = false
        repeat(50) {
            val input = DoubleArray(fixed.inputs) { random.nextDouble() * 2 - 1 }
            val expected = DoubleArray(fixed.outputs).also { fixed.forward(input, DoubleArray(hidden), it) }
            val actual = DoubleArray(fixed.outputs).also { plastic.forward(input, DoubleArray(hidden), it, trace, scratch) }
            val learnt = DoubleArray(fixed.outputs).also { learning.forward(input, DoubleArray(hidden), it, learningTrace, scratch) }
            assertEquals(expected.map { it.toRawBits() }, actual.map { it.toRawBits() })
            if (!expected.contentEquals(learnt)) differs = true
        }
        assertTrue(trace.any { it != 0.0 }, "The traces learn even when they do not matter")
        assertTrue(differs, "With alpha the traces change what the network does")
    }

    @Test
    fun `a grown network computes what the original one does`() {
        val random = Random(3)
        val small = Network(16, true, DoubleArray(Network.weightCount(16, true)) { random.nextGaussian() })
        val big = small.resized(24, true, 8, true)
        assertEquals(big.format(), Network.parse(big.format()).format())
        val runs = listOf(small, big).map { network ->
            val trace = DoubleArray(network.traceCount())
            val scratch = DoubleArray(network.traceCount())
            val input = DoubleArray(network.inputs)
            val out = DoubleArray(network.outputs)
            val inputs = Random(5)
            List(50) {
                for (i in 0 until Network.SENSORS) input[i] = inputs.nextDouble() * 2 - 1
                if (network.noise) input[Network.SENSORS] = random.nextDouble() * 2 - 1
                System.arraycopy(out, Network.ACTIONS, input, network.inputs - network.memory, network.memory)
                network.forward(input, DoubleArray(network.hidden), out, trace, scratch)
                out.take(small.outputs).map { it.toRawBits() }
            }
        }
        assertEquals(runs[0], runs[1])
    }

    @Test
    fun `the modules of a modular network do not affect each other's outputs`() {
        val random = Random(1)
        val modules = Modules(hidden = 7, plastic = true, memory = 5, noise = true)
        val all = modules.indices.flatMap { it.toList() }
        assertEquals(all.size, all.toSet().size, "the modules share weights")
        val movementOutputs = setOf(0, 1, 4) + (Network.ACTIONS until Network.ACTIONS + 2)
        for (module in modules.indices.indices) {
            val weights = DoubleArray(Network.weightCount(7, true, 5, true))
            all.forEach { weights[it] = random.nextGaussian() }
            val changed = weights.copyOf()
            modules.indices[module].forEach { changed[it] += random.nextGaussian() }
            val outputs = listOf(weights, changed).map { w ->
                val network = Network(7, true, 5, true, w)
                val trace = DoubleArray(network.traceCount())
                val out = DoubleArray(network.outputs)
                // Only the first turn: later the shared modulating unit lets each module learn as fast as both say.
                val input = Random(2)
                network.forward(DoubleArray(network.inputs) { input.nextDouble() * 2 - 1 }, DoubleArray(7), out, trace,
                    DoubleArray(network.traceCount()))
                out
            }
            for (o in 0 until Network.ACTIONS + 5) {
                val inModule = (o in movementOutputs) == (module == Modules.MOVEMENT)
                if (!inModule) {
                    assertEquals(outputs[0][o], outputs[1][o], "output $o changed with the weights of module $module")
                }
            }
        }
    }
}
