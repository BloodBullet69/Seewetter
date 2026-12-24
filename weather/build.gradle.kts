plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin { jvmToolchain(17) }

dependencies {
    api(project(":scene"))
    implementation(libs.serialization.json)
    testImplementation(libs.kotlin.test)
}

tasks.test { useJUnitPlatform() }
