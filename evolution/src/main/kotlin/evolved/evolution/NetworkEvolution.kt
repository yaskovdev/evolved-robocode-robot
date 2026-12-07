package evolved.evolution

import evolved.brain.Network
import java.io.File
import java.util.Locale
import java.util.Random
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Separable CMA-ES (Ros and Hansen, 2008): CMA-ES with a diagonal covariance matrix, which learns the scale of each
 * weight about `n / 3` times faster than the full CMA-ES and costs linear time, as suits networks of hundreds of
 * weights. Maximises. The candidates are `mean + sigma * sqrt(c) * z` with `z` from the standard normal distribution.
 */
class SepCma(
    val n: Int,
    val lambda: Int,
    var sigma: Double,
    val mean: DoubleArray = DoubleArray(n),
    val c: DoubleArray = DoubleArray(n) { 1.0 },
    private val ps: DoubleArray = DoubleArray(n),
    private val pc: DoubleArray = DoubleArray(n),
    var generation: Int = 0,
) {
    private val mu = lambda / 2
    private val weights = DoubleArray(mu) { ln(mu + 0.5) - ln(it + 1.0) }.let { w -> w.map { it / w.sum() }.toDoubleArray() }
    private val muEff = 1 / weights.sumOf { it * it }
    private val cs = (muEff + 2) / (n + muEff + 5)
    private val ds = 1 + 2 * max(0.0, sqrt((muEff - 1) / (n + 1)) - 1) + cs
    private val cc = (4 + muEff / n) / (n + 4 + 2 * muEff / n)
    private val c1 = 2 / ((n + 1.3).pow(2) + muEff) * (n + 2) / 3
    private val cmu = min(1 - c1, 2 * (muEff - 2 + 1 / muEff) / ((n + 2.0).pow(2) + muEff) * (n + 2) / 3)
    private val chiN = sqrt(n.toDouble()) * (1 - 1.0 / (4 * n) + 1.0 / (21.0 * n * n))

    fun candidate(z: DoubleArray) = DoubleArray(n) { mean[it] + sigma * sqrt(c[it]) * z[it] }

    /** Moves the distribution towards the best of the candidates made of [zs], which got [fitness]. */
    fun update(zs: List<DoubleArray>, fitness: DoubleArray) {
        val ranking = zs.indices.sortedByDescending { fitness[it] }
        val zw = DoubleArray(n)
        for (i in 0 until mu) {
            val z = zs[ranking[i]]
            for (j in 0 until n) {
                zw[j] += weights[i] * z[j]
            }
        }
        val yw = DoubleArray(n) { sqrt(c[it]) * zw[it] }
        for (j in 0 until n) {
            mean[j] += sigma * yw[j]
            ps[j] = (1 - cs) * ps[j] + sqrt(cs * (2 - cs) * muEff) * zw[j]
        }
        val psNorm = sqrt(ps.sumOf { it * it })
        val hs = psNorm / sqrt(1 - (1 - cs).pow(2.0 * (generation + 1))) / chiN < 1.4 + 2.0 / (n + 1)
        val h = if (hs) 1.0 else 0.0
        for (j in 0 until n) {
            pc[j] = (1 - cc) * pc[j] + h * sqrt(cc * (2 - cc) * muEff) * yw[j]
            var rankMu = 0.0
            for (i in 0 until mu) {
                val z = zs[ranking[i]][j]
                rankMu += weights[i] * c[j] * z * z
            }
            c[j] = (1 - c1 - cmu + (1 - h) * c1 * cc * (2 - cc)) * c[j] + c1 * pc[j] * pc[j] + cmu * rankMu
        }
        sigma *= exp(min(1.0, cs / ds * (psNorm / chiN - 1)))
        generation++
    }

    /**
     * The same distribution with [count] more weights, which start at zero with the median scale of the others, so the
     * search goes on where it was and tries the new weights about as boldly as the old ones.
     */
    fun extended(count: Int): SepCma {
        val scale = c.sorted()[n / 2]
        return SepCma(
            n + count, lambda, sigma, mean.copyOf(n + count), DoubleArray(n + count) { if (it < n) c[it] else scale },
            ps.copyOf(n + count), pc.copyOf(n + count), generation,
        )
    }

    /**
     * A fresh search around the same mean with [lambda] candidates and step [sigma]. The learnt scales of the weights
     * stay, rescaled to the median of one, and the evolution paths start again.
     */
    fun restarted(lambda: Int, sigma: Double): SepCma {
        val median = c.sorted()[n / 2]
        return SepCma(n, lambda, sigma, mean.copyOf(), DoubleArray(n) { c[it] / median }, generation = generation)
    }

    /** The standard deviations of the weights. */
    fun deviations() = DoubleArray(n) { sigma * sqrt(c[it]) }

    fun format() = buildString {
        append("n=$n\nlambda=$lambda\nsigma=$sigma\ngeneration=$generation\n")
        for ((name, values) in listOf("mean" to mean, "c" to c, "ps" to ps, "pc" to pc)) {
            append(name).append('=').append(values.joinToString(",")).append('\n')
        }
    }

    companion object {
        fun parse(text: String): SepCma {
            val v = text.lines().filter { it.isNotBlank() }.associate { it.substringBefore("=") to it.substringAfter("=") }
            val array = { name: String -> v.getValue(name).split(",").map { it.toDouble() }.toDoubleArray() }
            return SepCma(
                v.getValue("n").toInt(), v.getValue("lambda").toInt(), v.getValue("sigma").toDouble(),
                array("mean"), array("c"), array("ps"), array("pc"), v.getValue("generation").toInt(),
            )
        }
    }
}

/**
 * Evolves the weights of a [Network] with [SepCma]: every generation `--population` networks around the mean of the
 * distribution fight the same battles, and the distribution moves towards the better ones. The mean is the network the
 * run bets on, so it is what gets tested and becomes the champion.
 *
 * With `--modular` the network is made of [Modules], each evolved by a [SepCma] of its own (cooperative coevolution):
 * the `--population` candidates of each module fight with the means of the others, so the scores of a module's
 * candidates differ only by what the module does.
 */
fun evolveNetworks(settings: Settings, resume: File?) {
    val evaluator = Evaluator(settings.rounds, settings.opponents)
    val testSeeds = List(settings.testBattlesPerOpponent) { 1_000_000L + it }
    val dir = resume ?: newRunDir(settings)
    val log = File(dir, "fitness.csv")
    val opponentLog = File(dir, "opponents.csv")
    val state = File(dir, "state.txt")
    val hidden = settings.hidden
    val plastic = settings.plastic
    val memory = settings.memory
    val noise = settings.noise
    val weightCount = Network.weightCount(hidden, plastic, memory, noise)
    val modules = if (settings.modular) Modules(hidden, plastic, memory, noise) else null
    val indices = modules?.indices ?: listOf(IntArray(weightCount) { it })
    val names = if (modules != null) Modules.NAMES else listOf("")
    val cmaFiles = names.map { File(dir, if (it.isEmpty() || it == Modules.NAMES[0]) "cma.txt" else "cma-$it.txt") }
    val cmaLogs = names.map { File(dir, if (it.isEmpty() || it == Modules.NAMES[0]) "cma.csv" else "cma-$it.csv") }
    val network = { parts: List<DoubleArray> ->
        val weights = DoubleArray(weightCount)
        for ((p, part) in parts.withIndex()) {
            indices[p].forEachIndexed { k, index -> weights[index] = part[k] }
        }
        Network(hidden, plastic, memory, noise, weights)
    }
    var cmas: List<SepCma>
    var bestTest = -1.0
    if (resume != null) {
        bestTest = state.readLines().associate { it.substringBefore("=") to it.substringAfter("=") }.getValue("bestTest").toDouble()
        cmas = cmaFiles.map { SepCma.parse(it.readText()) }
        if (plastic && modules == null && cmas[0].n == Network.weightCount(hidden)) {
            cmas = listOf(cmas[0].extended(weightCount - cmas[0].n))
            println("Made the network plastic: ${cmas[0].n} weights")
        }
        if (settings.restart) {
            cmas = cmas.map { it.restarted(settings.population, settings.sigma) }
            println("Restarted with population ${settings.population} and sigma ${settings.sigma}")
        }
        require(cmas.indices.all { cmas[it].n == indices[it].size && cmas[it].lambda == settings.population }) {
            "${cmaFiles[0]} does not match --hidden, --memory, --noise, --modular and --population"
        }
        File(dir, "args.txt").writeText(settings.format() + "\n")
        println("Resuming ${dir.path} at generation ${cmas[0].generation}")
    } else {
        dir.mkdirs()
        File(dir, "args.txt").writeText(settings.format() + "\n")
        log.writeText("generation,best,mean,best_size,mean_size,test,seconds,turns_per_second\n")
        cmaLogs.forEach { it.writeText("generation,sigma,min_deviation,median_deviation,max_deviation\n") }
        val start = settings.start?.let { Network.parse(File(it).readText()).resized(hidden, plastic, memory, noise) }
        cmas = indices.map { part ->
            SepCma(part.size, settings.population, settings.sigma, DoubleArray(part.size) { start?.weights?.get(part[it]) ?: 0.0 })
        }
        if (start != null) {
            println("Starting from ${settings.start}" + if (modules != null) " without the weights between the modules" else "")
        }
    }
    if (startOpponentLog(opponentLog, settings.opponents, cmas[0].generation)) {
        bestTest = -1.0
    }
    println(
        "Run ${dir.path}, seed ${settings.seed}, ${cmas.sumOf { it.n }} weights" +
            (if (modules != null) " (" + names.indices.joinToString(", ") { "${names[it]} ${cmas[it].n}" } + ")" else "") +
            ", ${Runtime.getRuntime().availableProcessors()} cores"
    )
    println("Opponents: ${settings.opponents.joinToString(", ")}")

    while (cmas[0].generation < settings.generations) {
        val generation = cmas[0].generation
        val random = Random(settings.seed * 1_000_003L + generation)
        val start = System.nanoTime()
        val turnsBefore = evaluator.turns.sum()
        val seeds = List(settings.battlesPerOpponent) { random.nextLong() }
        val means = cmas.map { it.mean.copyOf() }
        val zs = cmas.map { cma -> List(cma.lambda) { DoubleArray(cma.n) { random.nextGaussian() } } }
        val networks = cmas.indices.flatMap { p ->
            zs[p].map { z -> network(means.mapIndexed { q, mean -> if (q == p) cmas[p].candidate(z) else mean }) }
        }
        val scores = evaluator.evaluateRobots(networks.map { networkRobot("evolved.EvolvedRobot", it) }, seeds)
        val fitness = DoubleArray(networks.size) { scores[it].average() }
        val best = fitness.indices.maxBy { fitness[it] }
        File(dir, "best.network").writeText(networks[best].format())

        var test = Double.NaN
        if (generation % settings.testEvery == 0 || generation == settings.generations - 1) {
            val mean = network(means)
            val testScores = evaluator.evaluateRobots(listOf(networkRobot("evolved.EvolvedRobot", mean)), testSeeds)[0]
            opponentLog.appendText("$generation,test," + testScores.joinToString(",") + "\n")
            test = testScores.average()
            if (test > bestTest) {
                bestTest = test
                File(dir, "champion.network").writeText(mean.format())
                File(dir, "champion.txt").writeText("generation $generation, test fitness $test\n")
            }
        }

        val seconds = (System.nanoTime() - start) / 1e9
        val turnsPerSecond = (evaluator.turns.sum() - turnsBefore) / seconds
        val meanScores = DoubleArray(settings.opponents.size) { o -> scores.sumOf { it[o] } / scores.size }
        opponentLog.appendText("$generation,mean," + meanScores.joinToString(",") + "\n")
        log.appendText(
            "$generation,${fitness[best]},${fitness.average()},,,${if (test.isNaN()) "" else test},$seconds,$turnsPerSecond\n"
        )
        var offset = 0
        for ((p, cma) in cmas.withIndex()) {
            cma.update(zs[p], fitness.copyOfRange(offset, offset + cma.lambda))
            offset += cma.lambda
            val deviations = cma.deviations().sorted()
            cmaLogs[p].appendText(
                "$generation,${cma.sigma},${deviations.first()},${deviations[deviations.size / 2]},${deviations.last()}\n"
            )
        }
        println(
            String.format(
                Locale.ROOT, "gen %d: best %.4f mean %.4f sigma %s%s (%.1f s, %.0f turns/s)",
                generation, fitness[best], fitness.average(),
                cmas.joinToString("/") { String.format(Locale.ROOT, "%.4f", it.sigma) },
                if (test.isNaN()) "" else String.format(Locale.ROOT, " test %.4f", test), seconds, turnsPerSecond,
            )
        )
        cmas.forEachIndexed { p, cma -> cmaFiles[p].writeAtomically(cma.format()) }
        state.writeAtomically("generation=${cmas[0].generation}\nbestTest=$bestTest\n")
    }
    println("Best test fitness $bestTest, champion in ${dir.path}/champion.network")
}
