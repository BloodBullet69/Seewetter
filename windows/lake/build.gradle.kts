// The lake for the Windows desktop on the JVM, for tests and pictures only: lake.dll is made of the same sources by build.sh.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
    sourceSets.main { kotlin.srcDir("src/jvm/kotlin") }
}

dependencies {
    implementation(project(":weather"))
    testImplementation(libs.kotlin.test)
}

tasks.test {
    useJUnitPlatform()
    // The words are held against those of the app.
    inputs.files(fileTree(rootProject.file("app/src/main/res")) { include("values*/strings.xml") }).withPathSensitivity(PathSensitivity.RELATIVE)
}

tasks.register<JavaExec>("pictures") {
    description = "Draws whole desktops into the folder given with --args."
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "app.seewetter.desktop.Pictures"
}
