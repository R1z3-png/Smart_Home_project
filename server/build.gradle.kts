plugins {
    application
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":infrastructure"))
}

application {
    mainClass.set("MainKt")
}
