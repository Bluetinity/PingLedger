plugins { java }

group = "dev.pingledger"
version = "0.1.0"
base.archivesName.set("PingLedger-BlueMap")

repositories {
    mavenCentral()
    maven("https://repo.bluecolored.de/releases") {
        content { includeGroup("de.bluecolored") }
    }
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.278-stable")
    compileOnly("de.bluecolored:bluemap-api:2.8.4") { isTransitive = false }
    compileOnly("com.google.code.gson:gson:2.14.0")
    testImplementation("com.google.code.gson:gson:2.14.0")
    testImplementation("org.junit.jupiter:junit-jupiter:5.13.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java { toolchain.languageVersion.set(JavaLanguageVersion.of(25)) }
tasks.test { useJUnitPlatform() }
tasks.processResources {
    val release = project.version.toString()
    inputs.property("version", release)
    filesMatching("plugin.yml") { expand("version" to release) }
}
tasks.jar { from(rootProject.file("LICENSE")) { into("META-INF") } }
