// Renders scenes to PNG on the PC. Never part of the app.
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":weather"))
}

application { mainClass = "app.seewetter.preview.MainKt" }
