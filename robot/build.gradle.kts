plugins {
    java
}

// The real robot for Robocode: EvolvedRobot plus the brain sources plus the genome (or network) compiled in as a
// constant. EvolvedRobot is generated: a BrainRobot for a genome, a NetworkRobot for a network.
// Robocode itself is not on Maven Central in this version, so it is taken from the local installation
// (see tools/install-robocode.sh).

val robocodeHome = rootProject.layout.projectDirectory.dir("robocode-home")
val genomeFile = rootProject.layout.projectDirectory.file(
    providers.gradleProperty("genome").getOrElse("champions/best.genome")
)
val generatedDir = layout.buildDirectory.dir("generated/genome")

java {
    toolchain.languageVersion = JavaLanguageVersion.of(23)
}

val generateGenome by tasks.registering {
    val input = genomeFile
    val output = generatedDir
    inputs.file(input)
    outputs.dir(output)
    doLast {
        val text = input.asFile.readText().trim()
        val literal = text.lines().joinToString(" +\n            ") {
            "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\\n\""
        }
        val isNetwork = text.startsWith("evolved-network")
        val genome = output.get().file("evolved/EvolvedGenome.java").asFile
        genome.parentFile.mkdirs()
        genome.writeText(
            """
            |package evolved;
            |
            |/** Generated from ${input.asFile.name}. Do not edit. */
            |final class EvolvedGenome {
            |    static final String TEXT =
            |            $literal;
            |
            |    private EvolvedGenome() {
            |    }
            |}
            |""".trimMargin()
        )
        val robot = if (isNetwork) {
            """
            |package evolved;
            |
            |import evolved.brain.Network;
            |import evolved.brain.NetworkRobot;
            |
            |/** The evolved robot for Robocode: a {@link NetworkRobot} with the evolved network compiled in. Generated. */
            |public class EvolvedRobot extends NetworkRobot {
            |
            |    private static final Network NETWORK = Network.parse(EvolvedGenome.TEXT);
            |
            |    /** Static, so kept between the rounds of a battle; Robocode loads the class anew for every battle. */
            |    private static final double[] TRACE = new double[Network.traceCount(NETWORK.hidden)];
            |
            |    public EvolvedRobot() {
            |        super(NETWORK, TRACE);
            |    }
            |}
            |""".trimMargin()
        } else {
            """
            |package evolved;
            |
            |import evolved.brain.Brain;
            |import evolved.brain.BrainRobot;
            |import evolved.brain.Genome;
            |
            |/** The evolved robot for Robocode: a {@link BrainRobot} with the evolved genome compiled in. Generated. */
            |public class EvolvedRobot extends BrainRobot {
            |
            |    private static final Genome GENOME = Genome.parse(EvolvedGenome.TEXT);
            |
            |    /** Static, so kept between the rounds of a battle; Robocode loads the class anew for every battle. */
            |    private static final double[] LONG_TERM = new double[Brain.LONG_TERM];
            |
            |    public EvolvedRobot() {
            |        super(GENOME, LONG_TERM);
            |    }
            |}
            |""".trimMargin()
        }
        output.get().file("evolved/EvolvedRobot.java").asFile.writeText(robot)
    }
}

sourceSets {
    main {
        java.srcDir(project(":brain").layout.projectDirectory.dir("src/main/java"))
        java.srcDir(generateGenome)
    }
}

dependencies {
    compileOnly(files(robocodeHome.file("libs/robocode.jar")))
}

tasks.withType<JavaCompile> {
    options.release = 8
    options.compilerArgs.add("-Xlint:-options")
}

val deployRobot by tasks.registering(Copy::class) {
    description = "Copies the robot classes into robocode-home/robots, where Robocode finds them."
    from(sourceSets.main.map { it.output.classesDirs })
    from(layout.projectDirectory.file("src/main/resources"))
    into(robocodeHome.dir("robots"))
}
