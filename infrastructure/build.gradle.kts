dependencies {
    implementation(platform(libs.spring.bom))
    implementation(libs.jackson.kotlin)
    runtimeOnly(libs.sqlite.jdbc)
    implementation(project(":domain"))
}
