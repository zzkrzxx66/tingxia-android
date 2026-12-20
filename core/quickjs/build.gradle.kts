plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.multiplatform)
}

val quickJsNative by configurations.creating { isTransitive = false }
dependencies { quickJsNative("io.github.dokar3:quickjs-kt-android:1.0.18@aar") }

// Recompile the upstream Kotlin bridge with TingXia's toolchain; reuse the matching
// native engine from the published artifact, without its Kotlin 2.4 class files.
val unpackQuickJsNative by tasks.registering(Sync::class) {
    from({ quickJsNative.map { zipTree(it) } }) { include("jni/**"); eachFile { path = path.removePrefix("jni/") } }
    into(layout.buildDirectory.dir("generated/quickjs-jni"))
    includeEmptyDirs = false
}

kotlin {
    androidTarget { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    sourceSets {
        commonMain.dependencies { api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0") }
        val jniMain by creating { dependsOn(commonMain.get()) }
        androidMain { dependsOn(jniMain) }
    }
}

android {
    namespace = "com.dokar.quickjs"
    compileSdk = 35
    defaultConfig { minSdk = 26; consumerProguardFiles("consumer-rules.pro") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets["main"].jniLibs.srcDir(layout.buildDirectory.dir("generated/quickjs-jni"))
}
tasks.named("preBuild").configure { dependsOn(unpackQuickJsNative) }
