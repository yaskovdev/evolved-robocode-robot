plugins {
    `java-library`
}

// The brain is also compiled into the real robot, which Robocode may run on old JVMs.
java {
    toolchain.languageVersion = JavaLanguageVersion.of(23)
}
tasks.withType<JavaCompile> {
    options.release = 8
    options.compilerArgs.add("-Xlint:-options")
}

dependencies {
    // BrainRobot is a real Robocode robot. The simulator provides the API at runtime, as Robocode does.
    compileOnly("net.sf.robocode:robocode.api:1.12.0")
}
