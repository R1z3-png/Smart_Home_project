dependencies {
    implementation(platform(libs.spring.bom))
    implementation(libs.flyway.core)
    implementation(libs.jackson.kotlin)
    runtimeOnly(libs.sqlite.jdbc)
    implementation(project(":domain"))
}
