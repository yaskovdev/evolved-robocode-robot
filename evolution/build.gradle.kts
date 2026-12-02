plugins {
    kotlin("jvm")
    application
}

kotlin {
    jvmToolchain(23)
}

dependencies {
    implementation(project(":simulator"))
    testImplementation(kotlin("test"))
}

application {
    mainClass = "evolved.evolution.MainKt"
    applicationDefaultJvmArgs = listOf("-Xmx4g")
}

tasks.named<JavaExec>("run") {
    workingDir = rootDir
}

tasks.test {
    useJUnitPlatform()
}
