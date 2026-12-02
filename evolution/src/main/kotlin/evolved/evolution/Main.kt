package evolved.evolution

import evolved.brain.Brain
import evolved.brain.BrainRobot
import evolved.brain.Genome
import evolved.simulator.Battle
import evolved.simulator.BattleRules
import evolved.simulator.RobotEntry
import evolved.simulator.TurnListener
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.Random
import java.util.concurrent.atomic.LongAdder
import java.util.stream.IntStream

/** The sample robots of Robocode that the robots evolve against by default. */
val DEFAULT_OPPONENTS = listOf(
    "sample.SittingDuck", "sample.Tracker", "sample.Walls", "sample.SpinBot", "sample.Crazy", "sample.RamFire",
    "sample.Fire", "sample.Corners", "sample.TrackFire", "sample.VelociRobot",
)

class Settings(args: Array<String>) {
    private val values = args.associate { arg ->
        val (key, value) = arg.removePrefix("--").split("=", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        key to value
    }

    private fun int(key: String, default: Int) = values[key]?.toInt() ?: default

    val population = int("population", 1000)
    val generations = int("generations", 300)
    val tournament = int("tournament", 7)
    val elite = int("elite", 10)
    val battlesPerOpponent = int("battles", 2)
    val rounds = int("rounds", 3)
    val testBattlesPerOpponent = int("test-battles", 20)
    val testEvery = int("test-every", 10)
    val maxInitialSize = int("initial-size", 8)
    val seed = values["seed"]?.toLong() ?: System.nanoTime()
    val evaluate = values["evaluate"]
    val opponents = Opponents.parse(values["opponents"] ?: DEFAULT_OPPONENTS.joinToString(","))
}

/** Fitness: the share of the total score the evolved robot takes, averaged over battles. Higher is better. */
class Evaluator(private val rounds: Int, private val opponents: List<RobotEntry>) {

    val turns = LongAdder()

    fun evaluate(genome: Genome, opponent: RobotEntry, seed: Long): Double {
        val evolved = RobotEntry.perBattle("evolved.EvolvedRobot", BrainRobot::class.java) {
            val longTerm = DoubleArray(Brain.LONG_TERM)
            ({ BrainRobot(genome, longTerm) })
        }
        val listener = TurnListener { turns.increment() }
        val results = Battle(listOf(evolved, opponent), BattleRules(numRounds = rounds), seed, null, listener).run()
        val total = results.sumOf { it.score }
        return if (total > 0) results[0].score / total else 0.5
    }

    fun evaluateAll(genomes: List<Genome>, seeds: List<Long>): DoubleArray {
        val battles = opponents.size * seeds.size
        val shares = DoubleArray(genomes.size * battles)
        IntStream.range(0, shares.size).parallel().forEach { i ->
            val battle = i % battles
            shares[i] = evaluate(genomes[i / battles], opponents[battle / seeds.size], seeds[battle % seeds.size])
        }
        return DoubleArray(genomes.size) { g -> (0 until battles).sumOf { shares[g * battles + it] } / battles }
    }
}

/** Prints the score share of a genome against each opponent, like the APS of the RoboRumble with `--rounds=35`. */
fun evaluate(genomeFile: File, settings: Settings) {
    val genome = Genome.parse(genomeFile.readText())
    val seeds = List(settings.testBattlesPerOpponent) { 1_000_000L + it }
    val shares = settings.opponents.map { opponent ->
        val share = Evaluator(settings.rounds, listOf(opponent)).evaluateAll(listOf(genome), seeds)[0]
        println(String.format(Locale.ROOT, "%6.2f%%  %s", 100 * share, opponent))
        share
    }
    println(String.format(Locale.ROOT, "%6.2f%%  average over %d opponents", 100 * shares.average(), shares.size))
}

fun main(args: Array<String>) {
    val settings = Settings(args)
    settings.evaluate?.let { return evaluate(File(it), settings) }
    val random = Random(settings.seed)
    val variation = Variation(random)
    val evaluator = Evaluator(settings.rounds, settings.opponents)
    val testSeeds = List(settings.testBattlesPerOpponent) { 1_000_000L + it }

    val dir = File("runs/" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")))
    dir.mkdirs()
    val log = File(dir, "fitness.csv")
    log.writeText("generation,best,mean,best_size,mean_size,test,seconds,turns_per_second\n")
    println("Run ${dir.path}, seed ${settings.seed}, ${Runtime.getRuntime().availableProcessors()} cores")
    println("Opponents: ${settings.opponents.joinToString(", ")}")

    var population = List(settings.population) { variation.randomGenome(settings.maxInitialSize) }
    var bestTest = -1.0
    for (generation in 0 until settings.generations) {
        val start = System.nanoTime()
        val turnsBefore = evaluator.turns.sum()
        // Everybody plays the same battles in a generation, but the battles change from generation to generation, so
        // that the robots cannot specialise on a few start positions.
        val seeds = List(settings.battlesPerOpponent) { random.nextLong() }
        // Ties are broken in favour of smaller genomes, which keeps the bloat down.
        val fitness = evaluator.evaluateAll(population, seeds)
            .mapIndexed { i, f -> f - 1e-6 * population[i].size() }
        val ranking = population.indices.sortedByDescending { fitness[it] }
        val best = population[ranking[0]]

        var test = Double.NaN
        if (generation % settings.testEvery == 0 || generation == settings.generations - 1) {
            test = evaluator.evaluateAll(listOf(best), testSeeds)[0]
            if (test > bestTest) {
                bestTest = test
                File(dir, "champion.genome").writeText(best.format())
                File(dir, "champion.txt").writeText("generation $generation, test fitness $test\n\n${best.describe()}")
            }
        }
        File(dir, "best.genome").writeText(best.format())

        val seconds = (System.nanoTime() - start) / 1e9
        val turnsPerSecond = (evaluator.turns.sum() - turnsBefore) / seconds
        val mean = fitness.average()
        val meanSize = population.map { it.size() }.average()
        log.appendText(
            "$generation,${fitness[ranking[0]]},$mean,${best.size()},$meanSize,${if (test.isNaN()) "" else test}," +
                "$seconds,$turnsPerSecond\n"
        )
        println(
            String.format(
                Locale.ROOT, "gen %d: best %.4f mean %.4f size %d/%.1f%s (%.1f s, %.0f turns/s)",
                generation, fitness[ranking[0]], mean, best.size(), meanSize,
                if (test.isNaN()) "" else String.format(Locale.ROOT, " test %.4f", test), seconds, turnsPerSecond,
            )
        )

        fun select(): Genome {
            var winner = random.nextInt(population.size)
            repeat(settings.tournament - 1) {
                val other = random.nextInt(population.size)
                if (fitness[other] > fitness[winner]) {
                    winner = other
                }
            }
            return population[winner]
        }

        val next = ArrayList<Genome>(settings.population)
        ranking.take(settings.elite).mapTo(next) { population[it] }
        while (next.size < settings.population) {
            var child = if (random.nextBoolean()) variation.crossover(select(), select()) else select()
            do {
                child = variation.mutate(child)
            } while (random.nextInt(3) == 0)
            next += child
        }
        population = next
    }
    println("Best test fitness $bestTest, champion in ${dir.path}/champion.genome")
}
