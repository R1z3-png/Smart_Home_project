plugins {
    alias(libs.plugins.kotlin.jvm) apply false
}

val libraries = libs

subprojects {
    apply(plugin = "org.jetbrains.kotlin.jvm")

    extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> {
        jvmToolchain(25)
    }


    dependencies {
        "testImplementation"(platform(libraries.junit.bom))
        "testImplementation"(libraries.junit.jupiter)
        "testRuntimeOnly"(libraries.junit.platform.launcher)
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        testLogging { events("passed", "skipped", "failed") }
    }
}
