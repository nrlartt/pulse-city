plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.pulsecity.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.pulsecity.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 8
        versionName = "1.2.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseEndpoint = providers.environmentVariable("PULSE_PROXY_URL")
        .orElse("https://pulse-city-production.up.railway.app").get().trimEnd('/')
    require(Regex("https://[A-Za-z0-9.-]+(?::[0-9]+)?(?:/[A-Za-z0-9_/-]*)?").matches(releaseEndpoint)) {
        "PULSE_PROXY_URL must be an HTTPS URL without credentials, query parameters, or a fragment."
    }
    signingConfigs {
        if (providers.environmentVariable("PULSE_SIGNING_KEYSTORE").isPresent) {
            create("release") {
                storeFile = file(providers.environmentVariable("PULSE_SIGNING_KEYSTORE").get())
                storePassword = providers.environmentVariable("PULSE_SIGNING_STORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("PULSE_SIGNING_ALIAS").get()
                keyPassword = providers.environmentVariable("PULSE_SIGNING_KEY_PASSWORD").get()
            }
        }
    }
    buildTypes {
        debug {
            buildConfigField("String", "PULSE_PROXY_URL", "\"http://10.0.2.2:8787\"")
            manifestPlaceholders["allowCleartext"] = "true"
        }
        release {
            buildConfigField("String", "PULSE_PROXY_URL", "\"$releaseEndpoint\"")
            manifestPlaceholders["allowCleartext"] = "false"
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.multimult)
    implementation(libs.seeker.connect)
    implementation(libs.seeker.connect.compose)
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
