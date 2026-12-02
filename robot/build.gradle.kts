plugins {
    java
}

// The real robot for Robocode: EvolvedRobot plus the brain sources plus the genome compiled in as a constant.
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
        val file = output.get().file("evolved/EvolvedGenome.java").asFile
        file.parentFile.mkdirs()
        file.writeText(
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
