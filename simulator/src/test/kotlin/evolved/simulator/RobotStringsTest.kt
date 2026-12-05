package evolved.simulator

import evolved.simulator.host.RobotStrings
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class RobotStringsTest {

    @Test
    fun `finds the same suffixes as StringBuffer in buffers that are only appended to`() {
        val random = Random(1)
        repeat(300) {
            val buffers = List(2) { StringBuffer() }
            val alphabet = 1 + random.nextInt(4)
            repeat(random.nextInt(600)) {
                val buffer = buffers[if (random.nextInt(50) == 0) 1 else 0]
                buffer.append((0xFFF8 + random.nextInt(alphabet)).toChar())
                val fromIndex = random.nextInt(buffer.length + 20) - 10
                for (depth in 70 downTo 0) {
                    val str = buffer.substring(maxOf(buffer.length - depth, 0))
                    assertEquals(buffer.lastIndexOf(str, fromIndex), RobotStrings.lastIndexOf(buffer, str, fromIndex))
                }
                val other = "\uFFF8\uFFF9"
                assertEquals(buffer.lastIndexOf(other, fromIndex), RobotStrings.lastIndexOf(buffer, other, fromIndex))
            }
        }
    }
}
