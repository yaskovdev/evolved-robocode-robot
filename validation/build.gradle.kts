plugins {
    kotlin("jvm")
    application
}

// Runs the same battles in the real Robocode (from robocode-home, see tools/install-robocode.sh) and in the simulator
// and compares them turn by turn.

kotlin {
    jvmToolchain(23)
}

dependencies {
    // Robocode's own robocode.jar (in robocode-home/libs) provides the robot API.
    implementation(project(":simulator")) {
        exclude(group = "net.sf.robocode")
    }
    implementation(fileTree(rootDir.resolve("robocode-home/libs")) {
        include("*.jar")
        exclude("kotlin-stdlib-*.jar", "annotations-*.jar")
    })
}

application {
    mainClass = "evolved.validation.MainKt"
    applicationDefaultJvmArgs = listOf(
        "-Xmx1g",
        // For the continuations that the simulator runs robots as.
        "--add-exports=java.base/jdk.internal.vm=ALL-UNNAMED",
        "-Djava.security.manager=allow",
        "-XX:+IgnoreUnrecognizedVMOptions",
        "--add-opens=java.base/sun.net.www.protocol.jar=ALL-UNNAMED",
        "--add-opens=java.base/java.lang.reflect=ALL-UNNAMED",
        "--add-opens=java.desktop/javax.swing.text=ALL-UNNAMED",
        "--add-opens=java.desktop/sun.awt=ALL-UNNAMED",
    )
}

val deployOpponents by tasks.registering(Copy::class) {
    description = "Copies the RoboRumble robots of opponents/jars (see tools/fetch-opponents.sh) into robocode-home/robots."
    from(rootDir.resolve("opponents/jars")) { include("*.jar") }
    into(rootDir.resolve("robocode-home/robots"))
}

tasks.named<JavaExec>("run") {
    workingDir = rootDir
    dependsOn(deployOpponents)
    // The genome is a Gradle property (-Pgenome=...), so that the deployed robot and the simulator use the same one.
    dependsOn(":robot:deployRobot")
    systemProperty("genome", providers.gradleProperty("genome").getOrElse("champions/best.genome"))
    System.getProperties().stringPropertyNames().filter { it == "verbose" || it == "only" }.forEach {
        systemProperty(it, System.getProperty(it))
    }
}
