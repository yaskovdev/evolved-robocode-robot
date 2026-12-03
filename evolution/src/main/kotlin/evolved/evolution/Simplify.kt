package evolved.evolution

import evolved.brain.Genome
import evolved.brain.Program
import java.io.File
import java.util.Locale

/**
 * Removes the instructions that do not change a single battle: what is left behaves exactly like the original genome
 * on the given seeds, but can be read. Then reports how much each remaining instruction is worth: the drop of the
 * fitness when it alone is removed.
 */
fun simplify(genomeFile: File, settings: Settings) {
    val evaluator = Evaluator(settings.rounds, settings.opponents)
    val seeds = List(settings.testBattlesPerOpponent) { 1_000_000L + it }
    var genome = Genome.parse(genomeFile.readText())
    val target = evaluator.evaluateAll(listOf(genome), seeds)[0]
    println(String.format(Locale.ROOT, "%d instructions, fitness %.4f", genome.size(), target.average()))

    fun same(scores: DoubleArray) = scores.contentEquals(target)

    while (true) {
        val positions = positions(genome)
        val results = evaluator.evaluateAll(positions.map { (c, i) -> without(genome, c, i) }, seeds)
        val neutral = positions.indices.filter { same(results[it]) }.map { positions[it] }
        if (neutral.isEmpty()) {
            break
        }
        // Removing all the neutral instructions at once usually works; when it does not (e.g. one of two duplicates
        // is needed), only the first one goes and the search repeats.
        val all = neutral.sortedWith(compareBy({ -it.first }, { -it.second }))
            .fold(genome) { g, (c, i) -> without(g, c, i) }
        genome = if (same(evaluator.evaluateAll(listOf(all), seeds)[0])) all else neutral.first().let { (c, i) -> without(genome, c, i) }
        println("${genome.size()} instructions")
    }

    val out = File(genomeFile.path.removeSuffix(".genome") + ".simplified.genome")
    out.writeText(genome.format())
    println("Equivalent genome of ${genome.size()} instructions in $out\n")
    println(genome.describe())

    println("Fitness lost without each instruction:")
    val positions = positions(genome)
    val results = evaluator.evaluateAll(positions.map { (c, i) -> without(genome, c, i) }, seeds)
    for ((k, position) in positions.withIndex()) {
        val (c, i) = position
        val worst = results[k].indices.minBy { results[k][it] - target[it] }
        println(
            String.format(
                Locale.ROOT, "  context %d, instruction %2d: %+.4f (most against %s: %+.4f)", c, i,
                results[k].average() - target.average(), settings.opponents[worst], results[k][worst] - target[worst],
            )
        )
    }
}

private fun positions(genome: Genome) =
    genome.programs.withIndex().flatMap { (c, p) -> (0 until p.size()).map { c to it } }

private fun without(genome: Genome, context: Int, index: Int): Genome = Genome(Array(genome.programs.size) { c ->
    val p = genome.programs[c]
    if (c != context) {
        p
    } else {
        val code = p.code.toMutableList().apply { subList(index * Program.FIELDS, (index + 1) * Program.FIELDS).clear() }
        Program(code.toIntArray(), p.constants.toMutableList().apply { removeAt(index) }.toDoubleArray())
    }
})
