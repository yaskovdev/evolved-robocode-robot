plugins {
    kotlin("jvm")
    application
}

kotlin {
    jvmToolchain(23)
}

dependencies {
    implementation(project(":simulator"))
    // The sample robots of Robocode, as opponents.
    runtimeOnly("net.sf.robocode:robocode.samples:1.12.0") {
        isTransitive = false
    }
    testImplementation(kotlin("test"))
}

application {
    mainClass = "evolved.evolution.MainKt"
    // The simulator runs robots as continuations of the JDK.
    applicationDefaultJvmArgs = listOf("-Xmx4g", "--add-exports=java.base/jdk.internal.vm=ALL-UNNAMED")
}

tasks.named<JavaExec>("run") {
    workingDir = rootDir
}

tasks.test {
    useJUnitPlatform()
}
