package evolved.evolution

import java.util.Random
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SepCmaTest {

    @Test
    fun `finds the optimum of a badly scaled function`() {
        val n = 50
        val target = DoubleArray(n) { it * 0.1 - 2 }
        val scale = DoubleArray(n) { 10.0.pow(3.0 * it / (n - 1)) }
        val f = { x: DoubleArray -> -(0 until n).sumOf { scale[it] * (x[it] - target[it]).let { d -> d * d } } }
        val cma = SepCma(n, 20, 1.0)
        val random = Random(1)
        repeat(3000) {
            val zs = List(cma.lambda) { DoubleArray(n) { random.nextGaussian() } }
            cma.update(zs, DoubleArray(zs.size) { f(cma.candidate(zs[it])) })
        }
        assertTrue(f(cma.mean) > -1e-8, "f(mean) = ${f(cma.mean)}")
    }

    @Test
    fun `the text form keeps the state`() {
        val cma = SepCma(3, 6, 0.3)
        val random = Random(2)
        val zs = List(6) { DoubleArray(3) { random.nextGaussian() } }
        cma.update(zs, DoubleArray(6) { it.toDouble() })
        assertEquals(cma.format(), SepCma.parse(cma.format()).format())
    }
}
