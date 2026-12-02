package evolved.evolution

import evolved.simulator.RobotEntry
import java.io.File

/**
 * Opponents, given as a comma-separated list of
 * - class names of robots on the class path, e.g. the sample robots of Robocode (`sample.Walls`),
 * - paths of robot jars (`opponents/jars/mae.Mae1_1.1.jar`),
 * - names of RoboRumble robots from `opponents/nano.txt`, with or without version (`mae.Mae1 1.1`, `mae.Mae1`), whose
 *   jars `tools/fetch-opponents.sh` downloads into `opponents/jars`,
 * - `nano` for all robots of `opponents/nano.txt`.
 */
object Opponents {

    private val NANO_LIST = File("opponents/nano.txt")
    private val JARS = File("opponents/jars")

    fun parse(spec: String): List<RobotEntry> = spec.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        .flatMap { item ->
            when {
                item == "nano" -> nanoNames().map(::fromRumble)
                item.endsWith(".jar") -> listOf(RobotEntry.fromJar(File(item)))
                item.contains(' ') -> listOf(fromRumble(item))
                else -> listOf(nanoNames().firstOrNull { it.substringBefore(' ') == item }?.let(::fromRumble)
                    ?: RobotEntry.fromClasspath(item))
            }
        }

    private fun nanoNames(): List<String> =
        if (NANO_LIST.isFile) {
            NANO_LIST.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
                .map { it.substringBefore(',').trim() }
        } else {
            emptyList()
        }

    private fun fromRumble(name: String): RobotEntry {
        val jar = File(JARS, name.replace(' ', '_') + ".jar")
        require(jar.isFile) { "No $jar for $name, run tools/fetch-opponents.sh" }
        return RobotEntry.fromJar(jar, name.substringBefore(' '))
    }
}
