plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.tingxia.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tingxia.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 71
        versionName = "0.19.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        // fqnovel service endpoint. The token is optional: when the server runs with
        // FQ_API_TOKEN/STREAM_API_TOKEN set, pass the same value at build time via
        // -PfqApiToken=... (or the TINGXIA_FQ_API_TOKEN env var).
        buildConfigField("boolean", "ENABLE_DEVELOPER_TOOLS", (findProperty("enableDeveloperTools") == "true").toString())
        val fqBaseUrl = (findProperty("fqBaseUrl") as String? ?: "https://fq.logix.cc.cd").trim().trimEnd('/')
        val fqApiToken = (
            findProperty("fqApiToken") as String?
                ?: System.getenv("TINGXIA_FQ_API_TOKEN")
                ?: ""
            ).trim()
        fun escapeBuildConfigString(value: String): String =
            value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "").replace("\r", "")
        buildConfigField("String", "FQ_BASE_URL", "\"${escapeBuildConfigString(fqBaseUrl)}\"")
        buildConfigField("String", "FQ_API_TOKEN", "\"${escapeBuildConfigString(fqApiToken)}\"")
    }

    signingConfigs {
        // Fixed keystore for debug/CI only (package ends with .debug).
        create("ciDebug") {
            val ks = rootProject.file("keystore/tingxia-debug.jks")
            storeFile = ks
            storePassword = "tingxia-debug"
            keyAlias = "tingxia-debug"
            keyPassword = "tingxia-debug"
        }
        // Optional release signing from env / GitHub Secrets (never use debug key).
        val releaseStorePath = System.getenv("TINGXIA_RELEASE_STORE_FILE")
        if (!releaseStorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(releaseStorePath)
                storePassword = System.getenv("TINGXIA_RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("TINGXIA_RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("TINGXIA_RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfigs.findByName("release")?.let { signingConfig = it }
            // No debug-key fallback: unsigned if secrets missing.
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            signingConfig = signingConfigs.getByName("ciDebug")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        // Media3's notification provider uses its packaged labels and playback icons.
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        // Dependabot owns dependency freshness; keep Lint focused on app defects.
        disable += setOf("MissingTranslation", "GradleDependency", "AndroidGradlePluginVersion")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    sourceSets {
        getByName("androidTest") {
            // Room MigrationTestHelper loads schemas from assets.
            assets.srcDirs("$projectDir/schemas")
        }
    }

    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
    }
}

dependencies {
    implementation(project(":core:musicfree-plugin"))
    implementation(project(":core:ximalaya-model"))
    implementation(project(":core:ximalaya-protocol"))
    implementation(project(":core:ximalaya-account"))
    implementation(libs.kotlinx.serialization.json)
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)
    implementation("net.jthink:jaudiotagger:3.0.1")
    implementation(libs.okhttp)
    implementation(libs.androidx.webkit)
    implementation(libs.work.runtime.ktx)
    debugImplementation(libs.zxing.core)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    testImplementation(libs.org.json)
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation(libs.androidx.core.ktx)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.activity.compose)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.material3)
    implementation(libs.material.icons.extended)
    implementation(libs.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.datastore.preferences)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.ui)
    implementation(libs.media3.common)
    implementation(libs.media3.datasource)
    implementation(libs.media3.database)

    implementation(libs.coroutines.android)
    implementation(libs.coil.compose)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(project(":core:quickjs"))
}
