package evolved.evolution

import evolved.brain.Brain
import evolved.brain.BrainRobot
import evolved.brain.Genome
import evolved.brain.Network
import evolved.brain.NetworkRobot
import evolved.simulator.Battle
import evolved.simulator.BattleRules
import evolved.simulator.RobotEntry
import evolved.simulator.TurnListener
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.Random
import java.util.concurrent.atomic.LongAdder
import java.util.stream.IntStream
import kotlin.math.abs

/** The sample robots of Robocode that the robots evolve against by default. */
val DEFAULT_OPPONENTS = listOf(
    "sample.SittingDuck", "sample.Tracker", "sample.Walls", "sample.SpinBot", "sample.Crazy", "sample.RamFire",
    "sample.Fire", "sample.Corners", "sample.TrackFire", "sample.VelociRobot",
)

class Settings(args: Array<String>) {
    val values = args.associate { arg ->
        val (key, value) = arg.removePrefix("--").split("=", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        key to value
    }

    private fun int(key: String, default: Int) = values[key]?.toInt() ?: default

    /** `program`: the register machine of [Genome], evolved by GP; `network`: a [Network], evolved by sep-CMA-ES. */
    val brain = values["brain"] ?: "program"
    val population = int("population", if (brain == "network") 100 else 1000)
    val generations = int("generations", 300)
    val selection = values["selection"] ?: "tournament"
    val tournament = int("tournament", 7)
    val elite = int("elite", 10)
    val islands = int("islands", 1)
    val migrateEvery = int("migrate-every", 10)
    val migrants = int("migrants", 5)
    val hallEvery = int("hall-every", 0)
    val hallSample = int("hall-sample", 10)
    val novelty = int("novelty", 0)
    val noveltyNeighbours = int("novelty-neighbours", 15)
    val archiveAdd = int("archive-add", 5)
    val archiveSize = int("archive-size", 2000)
    val battlesPerOpponent = int("battles", 2)
    val rounds = int("rounds", 3)
    val testBattlesPerOpponent = int("test-battles", 20)
    val testEvery = int("test-every", 10)
    val maxInitialSize = int("initial-size", 8)
    val seed = values["seed"]?.toLong() ?: System.nanoTime()
    val evaluate = values["evaluate"]
    val simplify = values["simplify"]
    val analyze = values["analyze"]
    val hidden = int("hidden", 16)
    /** Whether the network learns while it fights (see [Network]); resuming a fixed run with it makes it plastic. */
    val plastic = values.containsKey("plastic")
    /** The memory units of a network: outputs that come back as inputs on the next turn. */
    val memory = int("memory", Network.DEFAULT_MEMORY)
    /** Whether a network gets a fresh random number every turn, so that it can move unpredictably. */
    val noise = values.containsKey("noise")
    /**
     * A network a new run starts from: the mean of its first distribution, grown to `--hidden`, `--memory`, `--noise`
     * and `--plastic` with zero weights (see [Network.resized]).
     */
    val start = values["start"]
    /** Splits the network into the movement and the gun with the radar, each evolved separately (see [Modules]). */
    val modular = values.containsKey("modular")
    /** A suffix of the name of the run directory, to tell runs apart (e.g. `modular`). */
    val name = values["name"]
    val sigma = values["sigma"]?.toDouble() ?: 0.5
    /**
     * Restarts a resumed network run from its mean with `--sigma` and `--population`, as IPOP-CMA-ES does to leave a
     * plateau. Applies once: it is not saved with the other settings.
     */
    val restart = values.containsKey("restart")
    val opponents = Opponents.parse(values["opponents"] ?: DEFAULT_OPPONENTS.joinToString(","))

    init {
        require(brain == "program" || brain == "network") { "Unknown brain $brain" }
        require(brain == "program" || (novelty == 0 && hallEvery == 0 && islands == 1)) {
            "The network brain evolves without the novelty search, the hall of fame and islands"
        }
        require(!modular || brain == "network") { "--modular needs --brain=network" }
        require(selection == "tournament" || selection == "lexicase") { "Unknown selection $selection" }
        require(novelty == 0 || selection == "lexicase") { "The novelty search works with the lexicase selection" }
        require(population % islands == 0) { "The population must divide into $islands islands" }
    }

    /** The arguments, so that a resumed run continues with the same settings. */
    fun format() = (values - "restart" + ("seed" to seed.toString())).entries.joinToString("\n") { "--${it.key}=${it.value}" }
}

/** A new run directory: the time it starts, then `--name`. */
fun newRunDir(settings: Settings) =
    File("runs/" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + (settings.name?.let { "-$it" } ?: ""))

/** Fitness: the share of the total score the evolved robot takes, averaged over battles. Higher is better. */
class Evaluator(private val rounds: Int, private val opponents: List<RobotEntry>, val turns: LongAdder = LongAdder()) {

    fun evaluate(evolved: RobotEntry, opponent: RobotEntry, seed: Long, recorder: BehaviourRecorder? = null): Double {
        val listener = recorder ?: TurnListener { turns.increment() }
        val results = Battle(listOf(evolved, opponent), BattleRules(numRounds = rounds), seed, null, listener).run()
        val total = results.sumOf { it.score }
        return if (total > 0) results[0].score / total else 0.5
    }

    /** The score share of every genome against every opponent, averaged over the seeds: `[genome][opponent]`. */
    fun evaluateAll(genomes: List<Genome>, seeds: List<Long>): Array<DoubleArray> = evaluateAll(genomes, seeds, null)

    /**
     * Same as the other [evaluateAll], and also fills `behaviours[genome]` with the behaviour of each genome, averaged
     * over all its battles.
     */
    fun evaluateAll(genomes: List<Genome>, seeds: List<Long>, behaviours: Array<DoubleArray>?): Array<DoubleArray> =
        evaluateRobots(genomes.map { evolvedRobot("evolved.EvolvedRobot", it) }, seeds, behaviours)

    /** Like [evaluateAll], for any robots, e.g. [networkRobot]s. */
    fun evaluateRobots(robots: List<RobotEntry>, seeds: List<Long>, behaviours: Array<DoubleArray>? = null): Array<DoubleArray> {
        val battles = opponents.size * seeds.size
        val shares = DoubleArray(robots.size * battles)
        val recorded = if (behaviours != null) arrayOfNulls<DoubleArray>(shares.size) else null
        IntStream.range(0, shares.size).parallel().forEach { i ->
            val battle = i % battles
            val recorder = if (recorded != null) BehaviourRecorder(turns) else null
            shares[i] = evaluate(robots[i / battles], opponents[battle / seeds.size], seeds[battle % seeds.size], recorder)
            if (recorder != null) {
                recorded!![i] = recorder.behaviour()
            }
        }
        if (behaviours != null) {
            for (g in robots.indices) {
                behaviours[g] = DoubleArray(BehaviourRecorder.NAMES.size) { d ->
                    (0 until battles).sumOf { recorded!![g * battles + it]!![d] } / battles
                }
            }
        }
        return Array(robots.size) { g ->
            DoubleArray(opponents.size) { o ->
                (0 until seeds.size).sumOf { shares[g * battles + o * seeds.size + it] } / seeds.size
            }
        }
    }
}

/** A robot driven by an evolved genome, with its own long-term memory in every battle. */
fun evolvedRobot(name: String, genome: Genome): RobotEntry = RobotEntry.perBattle(name, BrainRobot::class.java) {
    val longTerm = DoubleArray(Brain.LONG_TERM)
    ({ BrainRobot(genome, longTerm) })
}

/** A robot driven by an evolved network, with its own Hebbian traces in every battle if the network is plastic. */
fun networkRobot(name: String, network: Network): RobotEntry =
    if (network.plastic) {
        RobotEntry.perBattle(name, NetworkRobot::class.java) {
            val trace = DoubleArray(network.traceCount())
            ({ NetworkRobot(network, trace) })
        }
    } else {
        RobotEntry.of(name, NetworkRobot::class.java) { NetworkRobot(network) }
    }

/**
 * Prints the score share of a genome or a network against each opponent, like the APS of the RoboRumble with
 * `--rounds=35`.
 */
fun evaluate(genomeFile: File, settings: Settings) {
    val text = genomeFile.readText()
    val robot = if (Network.isNetwork(text)) {
        networkRobot("evolved.EvolvedRobot", Network.parse(text))
    } else {
        evolvedRobot("evolved.EvolvedRobot", Genome.parse(text))
    }
    val seeds = List(settings.testBattlesPerOpponent) { 1_000_000L + it }
    val shares = settings.opponents.map { opponent ->
        val share = Evaluator(settings.rounds, listOf(opponent)).evaluateRobots(listOf(robot), seeds)[0][0]
        println(String.format(Locale.ROOT, "%6.2f%%  %s", 100 * share, opponent))
        share
    }
    println(String.format(Locale.ROOT, "%6.2f%%  average over %d opponents", 100 * shares.average(), shares.size))
}

private const val GENOME_HEADER = "evolved-genome "

fun formatPopulation(population: List<Genome>) = population.joinToString("") { it.format() }

fun parsePopulation(text: String): List<Genome> =
    text.split(Regex("(?m)^(?=$GENOME_HEADER)")).filter { it.isNotBlank() }.map { Genome.parse(it) }

/**
 * Starts the log of the score share against each opponent, unless it is there for the same opponents. A run resumed
 * with other opponents keeps the old log as `opponents-until-<generation>.csv` and returns true: its test fitness is
 * not comparable any more.
 */
fun startOpponentLog(file: File, opponents: List<RobotEntry>, generation: Int): Boolean {
    val header = "generation,kind," + opponents.joinToString(",") { "\"$it\"" }
    val changed = file.exists() && file.useLines { it.first() } != header
    if (changed) {
        file.renameTo(File(file.parentFile, "opponents-until-$generation.csv"))
    }
    if (!file.exists()) {
        file.writeText(header + "\n")
    }
    return changed
}

/** Writes atomically, so that a run killed in the middle of writing can still be resumed. */
fun File.writeAtomically(text: String) {
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text)
    Files.move(tmp.toPath(), toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

/**
 * Epsilon-lexicase selection (La Cava et al., 2016): the opponents are taken in a random order and each one in turn
 * keeps only the candidates that did (almost) as well as the best remaining one against it. Unlike selection on the
 * average, this keeps the robots that are the best against some of the opponents, even if they are poor on average.
 */
class Lexicase(private val random: Random, private val scores: Array<DoubleArray>, private val members: IntArray) {
    private val opponents = scores[0].size

    // The epsilon is the median absolute deviation of the scores against the opponent, so it follows the noise.
    private val epsilon = DoubleArray(opponents) { o ->
        val values = members.map { scores[it][o] }
        val median = median(values)
        median(values.map { abs(it - median) })
    }

    fun select(): Int {
        var candidates = members.toList()
        val order = (0 until opponents).toMutableList().also { it.shuffle(random) }
        for (o in order) {
            val best = candidates.maxOf { scores[it][o] }
            candidates = candidates.filter { scores[it][o] >= best - epsilon[o] }
            if (candidates.size == 1) {
                break
            }
        }
        return candidates[random.nextInt(candidates.size)]
    }

    private fun median(values: List<Double>) = values.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }
}

fun main(args: Array<String>) {
    val resume = args.firstOrNull { it.startsWith("--resume=") }?.substringAfter("=")?.let(::File)
    // A resumed run takes its settings from the run directory; the arguments given now override them.
    val settings = Settings(
        (resume?.let { File(it, "args.txt").readLines().filter { it.isNotBlank() } }.orEmpty() +
            args.filterNot { it.startsWith("--resume=") }).toTypedArray()
    )
    settings.evaluate?.let { return evaluate(File(it), settings) }
    settings.simplify?.let { return simplify(File(it), settings) }
    settings.analyze?.let { return analyze(File(it), settings) }
    if (settings.brain == "network") {
        return evolveNetworks(settings, resume)
    }
    val evaluator = Evaluator(settings.rounds, settings.opponents)
    val testSeeds = List(settings.testBattlesPerOpponent) { 1_000_000L + it }
    val islandSize = settings.population / settings.islands

    val dir = resume ?: newRunDir(settings)
    val log = File(dir, "fitness.csv")
    // The score share against each opponent: the mean of the population every generation and the champion candidate
    // whenever it is tested, to see against whom the evolution makes progress.
    val opponentLog = File(dir, "opponents.csv")
    val state = File(dir, "state.txt")
    val populationFile = File(dir, "population.txt")
    // The hall of fame: every `--hall-every` generations the best robot joins it for good, and a sample of it fights
    // the population together with the fixed opponents, so that the evolution also has to beat its own champions.
    // The novelty search: the archive of the behaviours of past robots, and the log of the behaviours.
    val archiveFile = File(dir, "archive.csv")
    val noveltyLog = File(dir, "novelty.csv")
    val archive = if (archiveFile.exists()) {
        archiveFile.readLines().filter { it.isNotBlank() }.mapTo(ArrayList()) { l -> l.split(",").map { it.toDouble() }.toDoubleArray() }
    } else {
        ArrayList()
    }
    val hallDir = File(dir, "hall")
    val hallLog = File(dir, "hall.csv")
    val hall = (hallDir.listFiles { f -> f.name.endsWith(".genome") } ?: emptyArray())
        .sortedBy { it.name }
        .mapTo(ArrayList()) { evolvedRobot("hall.Gen" + it.name.removeSuffix(".genome").toInt(), Genome.parse(it.readText())) }
    var population: List<Genome>
    var firstGeneration = 0
    var bestTest = -1.0
    if (resume != null) {
        val values = state.readLines().associate { it.substringBefore("=") to it.substringAfter("=") }
        firstGeneration = values.getValue("generation").toInt()
        bestTest = values.getValue("bestTest").toDouble()
        population = parsePopulation(populationFile.readText())
        require(population.size == settings.population) { "The population in $populationFile has ${population.size}" }
        File(dir, "args.txt").writeText(settings.format() + "\n")
        println("Resuming ${dir.path} at generation $firstGeneration")
    } else {
        dir.mkdirs()
        File(dir, "args.txt").writeText(settings.format() + "\n")
        log.writeText("generation,best,mean,best_size,mean_size,test,seconds,turns_per_second\n")
        val variation = Variation(Random(settings.seed))
        population = List(settings.population) { variation.randomGenome(settings.maxInitialSize) }
    }
    if (startOpponentLog(opponentLog, settings.opponents, firstGeneration)) {
        bestTest = -1.0
    }
    println("Run ${dir.path}, seed ${settings.seed}, ${Runtime.getRuntime().availableProcessors()} cores")
    println("Opponents: ${settings.opponents.joinToString(", ")}")

    for (generation in firstGeneration until settings.generations) {
        // A random per generation, so that a resumed run continues exactly as an uninterrupted one would.
        val random = Random(settings.seed * 1_000_003L + generation)
        val variation = Variation(random)
        val start = System.nanoTime()
        val turnsBefore = evaluator.turns.sum()
        // Everybody plays the same battles in a generation, but the battles change from generation to generation, so
        // that the robots cannot specialise on a few start positions.
        val seeds = List(settings.battlesPerOpponent) { random.nextLong() }
        val sample = hall.shuffled(random).take(settings.hallSample)
        val behaviours = if (settings.novelty > 0) Array(population.size) { DoubleArray(0) } else null
        val battleScores = Evaluator(settings.rounds, settings.opponents + sample, evaluator.turns)
            .evaluateAll(population, seeds, behaviours)
        // With the novelty search, the novelty is one more case for the lexicase selection, repeated `--novelty` times
        // to weigh it against the opponents: when it comes first, unusual robots survive, and the next cases keep those
        // of them that are good against some opponents.
        val noveltyScores = behaviours?.let { novelty(it, archive, settings.noveltyNeighbours) }
        val scores = if (noveltyScores == null) battleScores else Array(population.size) { g ->
            battleScores[g] + DoubleArray(settings.novelty) { noveltyScores[g] }
        }
        // Ties are broken in favour of smaller genomes, which keeps the bloat down.
        val fitness = DoubleArray(population.size) { battleScores[it].average() - 1e-6 * population[it].size() }
        // The log only counts the fixed opponents, so that it stays comparable with the runs without the hall.
        val fixed = settings.opponents.size
        val fixedFitness = DoubleArray(population.size) { battleScores[it].copyOf(fixed).average() }
        if (behaviours != null && noveltyScores != null) {
            if (!noveltyLog.exists()) {
                noveltyLog.writeText(
                    "generation,archive,mean_novelty," + BehaviourRecorder.NAMES.joinToString(",") { "mean_$it" } + "," +
                        BehaviourRecorder.NAMES.joinToString(",") { "best_$it" } + "\n"
                )
            }
            val means = DoubleArray(BehaviourRecorder.NAMES.size) { d -> behaviours.sumOf { it[d] } / behaviours.size }
            val top = population.indices.maxBy { fixedFitness[it] }
            noveltyLog.appendText(
                "$generation,${archive.size},${noveltyScores.average()}," + means.joinToString(",") + "," +
                    behaviours[top].joinToString(",") + "\n"
            )
            repeat(settings.archiveAdd) { archive += behaviours[random.nextInt(behaviours.size)] }
            while (archive.size > settings.archiveSize) {
                archive.removeAt(0)
            }
        }
        val islands = List(settings.islands) { i ->
            IntArray(islandSize) { i * islandSize + it }.sortedByDescending { fitness[it] }
        }
        val ranking = population.indices.sortedByDescending { fitness[it] }
        val best = population[ranking[0]]

        var test = Double.NaN
        if (generation % settings.testEvery == 0 || generation == settings.generations - 1) {
            // The best of every island is tested, as the islands may have found different ways to fight.
            val candidates = islands.map { population[it[0]] }
            val testScores = evaluator.evaluateAll(candidates, testSeeds)
            val tests = testScores.map { it.average() }
            val winner = tests.indices.maxBy { tests[it] }
            opponentLog.appendText("$generation,test," + testScores[winner].joinToString(",") + "\n")
            test = tests[winner]
            if (test > bestTest) {
                bestTest = test
                val champion = candidates[winner]
                File(dir, "champion.genome").writeText(champion.format())
                File(dir, "champion.txt").writeText(
                    "generation $generation, island $winner, test fitness $test\n\n${champion.describe()}"
                )
            }
        }
        File(dir, "best.genome").writeText(best.format())

        val seconds = (System.nanoTime() - start) / 1e9
        val turnsPerSecond = (evaluator.turns.sum() - turnsBefore) / seconds
        val mean = fixedFitness.average()
        val meanSize = population.map { it.size() }.average()
        val meanScores = DoubleArray(fixed) { o -> battleScores.sumOf { it[o] } / battleScores.size }
        if (sample.isNotEmpty()) {
            if (!hallLog.exists()) {
                hallLog.writeText("generation,hall_size,mean_vs_hall,best_vs_hall\n")
            }
            val vsHall = { g: Int -> battleScores[g].copyOfRange(fixed, battleScores[g].size).average() }
            hallLog.appendText("$generation,${hall.size},${population.indices.sumOf(vsHall) / population.size},${vsHall(ranking[0])}\n")
        }
        if (settings.hallEvery > 0 && generation % settings.hallEvery == 0) {
            hallDir.mkdirs()
            File(hallDir, "%06d.genome".format(generation)).writeText(best.format())
            hall += evolvedRobot("hall.Gen$generation", best)
        }
        opponentLog.appendText("$generation,mean," + meanScores.joinToString(",") + "\n")
        log.appendText(
            "$generation,${fixedFitness[ranking[0]]},$mean,${best.size()},$meanSize,${if (test.isNaN()) "" else test}," +
                "$seconds,$turnsPerSecond\n"
        )
        println(
            String.format(
                Locale.ROOT, "gen %d: best %.4f mean %.4f size %d/%.1f%s (%.1f s, %.0f turns/s)",
                generation, fixedFitness[ranking[0]], mean, best.size(), meanSize,
                if (test.isNaN()) "" else String.format(Locale.ROOT, " test %.4f", test), seconds, turnsPerSecond,
            )
        )

        val migrate = settings.islands > 1 && generation > 0 && generation % settings.migrateEvery == 0
        val next = ArrayList<Genome>(settings.population)
        for ((i, island) in islands.withIndex()) {
            val members = island.toIntArray()
            val lexicase = if (settings.selection == "lexicase") Lexicase(random, scores, members) else null
            fun select(): Genome {
                if (lexicase != null) {
                    return population[lexicase.select()]
                }
                var winner = members[random.nextInt(members.size)]
                repeat(settings.tournament - 1) {
                    val other = members[random.nextInt(members.size)]
                    if (fitness[other] > fitness[winner]) {
                        winner = other
                    }
                }
                return population[winner]
            }

            val start = next.size
            island.take(settings.elite).mapTo(next) { population[it] }
            // Ring migration: the best of the previous island join this one.
            if (migrate) {
                islands[(i + settings.islands - 1) % settings.islands].take(settings.migrants).mapTo(next) { population[it] }
            }
            while (next.size - start < islandSize) {
                var child = if (random.nextBoolean()) variation.crossover(select(), select()) else select()
                do {
                    child = variation.mutate(child)
                } while (random.nextInt(3) == 0)
                next += child
            }
        }
        population = next
        populationFile.writeAtomically(formatPopulation(population))
        if (settings.novelty > 0) {
            archiveFile.writeAtomically(archive.joinToString("") { it.joinToString(",") + "\n" })
        }
        state.writeAtomically("generation=${generation + 1}\nbestTest=$bestTest\n")
    }
    println("Best test fitness $bestTest, champion in ${dir.path}/champion.genome")
}
