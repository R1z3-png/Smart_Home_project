plugins {
    application
}

dependencies {
    implementation(libs.spring.boot.web)
    implementation(project(":domain"))
    implementation(project(":infrastructure"))
}

application {
    mainClass.set("smarthome.server.MainKt")
}
