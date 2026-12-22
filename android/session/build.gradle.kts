plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(libs.bouncycastle)
    testImplementation(libs.junit)
    testImplementation(libs.gson)
}

val repository = rootDir.parentFile

tasks.processResources {
    from(repository.resolve("KeeForge/Resources/eff_large_wordlist.txt"))
}

tasks.test {
    val fixtures = repository.resolve("TestFixtures")
    val siteVectors = repository.resolve("Packages/SiteMatching/Tests/SiteMatchingTests/Fixtures")
    inputs.dir(fixtures)
    inputs.dir(siteVectors)
    systemProperty("fixtures", fixtures.path)
    systemProperty("siteVectors", siteVectors.path)
    maxHeapSize = "640m"
    maxParallelForks = 2
}
