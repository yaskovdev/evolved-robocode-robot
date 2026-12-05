package evolved.evolution

import evolved.brain.Genome
import evolved.brain.Network
import evolved.simulator.RobotEntry
import java.io.File

/**
 * Opponents, given as a comma-separated list of
 * - class names of robots on the class path, e.g. the sample robots of Robocode (`sample.Walls`),
 * - paths of robot jars (`opponents/jars/mae.Mae1_1.1.jar`),
 * - paths of evolved genomes or networks, e.g. earlier champions (`champions/nano-novelty-gen2960.genome`),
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
                item.endsWith(".genome") || item.endsWith(".network") -> listOf(fromFile(File(item)))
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

    /** An evolved robot, e.g. an earlier champion, named `champion.<file name>`. */
    private fun fromFile(file: File): RobotEntry {
        val name = "champion." + file.nameWithoutExtension
        val text = file.readText()
        return if (Network.isNetwork(text)) networkRobot(name, Network.parse(text)) else evolvedRobot(name, Genome.parse(text))
    }

    private fun fromRumble(name: String): RobotEntry {
        val jar = File(JARS, name.replace(' ', '_') + ".jar")
        require(jar.isFile) { "No $jar for $name, run tools/fetch-opponents.sh" }
        return RobotEntry.fromJar(jar, name.substringBefore(' '))
    }
}
