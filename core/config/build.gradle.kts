plugins { id("org.jetbrains.kotlin.jvm") }
kotlin { jvmToolchain(17) }
dependencies {
    // Android ships org.json itself; this copy is only for compiling and JVM tests.
    compileOnly("org.json:json:20240303")
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
}
// Sample configs written by the tests are checked by the real Xray binary in CI.
tasks.test { outputs.dir(layout.buildDirectory.dir("xray-samples")) }
