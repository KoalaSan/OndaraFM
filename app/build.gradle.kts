plugins {
    alias(libs.plugins.ksp)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "com.buddyapps.ondarafm"
    compileSdk = 36
    defaultConfig {
        applicationId = "es.koalasan.ondarafm"
        minSdk = 28
        targetSdk = 36
        versionCode = 30
        versionName = "0.4.21"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true; buildConfig = true }
    buildTypes {
        debug { applicationIdSuffix = ".debug"; versionNameSuffix = "-debug"; buildConfigField("String", "GITHUB_REPOSITORY", "\"KoalaSan/OndaraFM\"") }
        release { signingConfig = null; buildConfigField("String", "GITHUB_REPOSITORY", "\"KoalaSan/OndaraFM\"") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation(project(":radio"))
    implementation("androidx.core:core:1.17.0")
    implementation(libs.activity.compose)
    implementation(libs.material3)
    implementation(libs.coroutines)
    implementation(libs.datastore)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.glance)
    testImplementation(libs.junit)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.ext)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:1.9.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.9.2")
}

tasks.register("writeRuntimeComponents") {
    val runtime = configurations.named("debugRuntimeClasspath")
    val output = layout.buildDirectory.file("reports/runtime-components.txt")
    outputs.file(output)
    outputs.upToDateWhen { false }
    doLast {
        val modules = runtime.get().incoming.resolutionResult.allComponents
            .mapNotNull { it.id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier }
            .map { "${it.group}:${it.module}:${it.version}" }
            .distinct().sorted()
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(modules.joinToString(separator = "\n", postfix = "\n"))
        }
    }
}
