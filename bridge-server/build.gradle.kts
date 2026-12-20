plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(11)
}

dependencies {
    implementation(project(":core:workspace"))
    implementation(project(":core:bridge-client"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.moshi.kotlin)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp)
    testImplementation(libs.kotlinx.coroutines.test)
}
