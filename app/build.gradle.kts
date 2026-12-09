plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}
android {
    namespace = "room.mios"
    compileSdk = 36
    defaultConfig { applicationId = "room.mios.app"; minSdk = 26; targetSdk = 36; versionCode = 69; versionName = "0.5.45"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    val releaseSigning = listOf("MIOS_RELEASE_STORE_FILE", "MIOS_RELEASE_STORE_PASSWORD", "MIOS_RELEASE_KEY_ALIAS", "MIOS_RELEASE_KEY_PASSWORD").associateWith { System.getenv(it) }
    val releaseRequested = gradle.startParameter.taskNames.any { it.contains("release", ignoreCase = true) }
    if (releaseRequested) {
        require(releaseSigning.values.all { !it.isNullOrBlank() }) { "Release signing is required. Use scripts/build-release.ps1 to supply credentials securely." }
        signingConfigs.create("release") {
            storeFile = file(releaseSigning.getValue("MIOS_RELEASE_STORE_FILE")!!)
            storePassword = releaseSigning.getValue("MIOS_RELEASE_STORE_PASSWORD")
            keyAlias = releaseSigning.getValue("MIOS_RELEASE_KEY_ALIAS")
            keyPassword = releaseSigning.getValue("MIOS_RELEASE_KEY_PASSWORD")
        }
        buildTypes.getByName("release") { signingConfig = signingConfigs.getByName("release") }
    }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.preview)
    implementation(libs.material3)
    implementation(libs.activity)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtime)
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation(libs.room.runtime); implementation(libs.room.ktx); ksp(libs.room.compiler)
    implementation(libs.datastore)
    implementation(libs.serialization)
    implementation(libs.okhttp)
    implementation("org.commonmark:commonmark:0.24.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.24.0")
    implementation("org.commonmark:commonmark-ext-gfm-strikethrough:0.24.0")
    implementation("org.jsoup:jsoup:1.21.2")
    debugImplementation(libs.compose.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.okhttp.tls)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation("org.mozilla:rhino:1.9.2")
}
