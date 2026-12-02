plugins {
    kotlin("jvm")
}

kotlin {
    jvmToolchain(23)
}

dependencies {
    api(project(":brain"))
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
