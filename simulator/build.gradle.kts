plugins {
    kotlin("jvm")
    `java-library`
}

kotlin {
    jvmToolchain(23)
}

dependencies {
    api(project(":brain"))
    // The real Robocode robot API, so that the simulator hosts real robots. It has no dependencies.
    api("net.sf.robocode:robocode.api:1.12.0")
    // Rewrites the bytecode of robots, e.g. to make their random numbers deterministic.
    implementation("org.ow2.asm:asm:9.11.1")
    testImplementation(kotlin("test"))
    // The sample robots, as real robots for the tests.
    testImplementation("net.sf.robocode:robocode.samples:1.12.0")
}

// The robots run as continuations of the JDK (see evolved.simulator.host.RobotRunner), which are internal API.
val continuationExports = "--add-exports=java.base/jdk.internal.vm=ALL-UNNAMED"

tasks.withType<JavaCompile> {
    options.compilerArgs.add(continuationExports)
}

tasks.test {
    useJUnitPlatform()
    jvmArgs(continuationExports)
}
