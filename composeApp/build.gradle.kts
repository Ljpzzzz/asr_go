import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val sherpaXcframework = rootProject.layout.projectDirectory.dir("third_party/sherpa-onnx/SherpaOnnxC.xcframework")

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        val slice = if (iosTarget.name.contains("Simulator")) "ios-arm64_x86_64-simulator" else "ios-arm64"
        val sliceDir = sherpaXcframework.dir(slice).asFile
        iosTarget.compilations.getByName("main").cinterops.create("sherpaOnnx") {
            definitionFile.set(project.file("src/nativeInterop/cinterop/sherpa_onnx.def"))
            includeDirs(File(sliceDir, "SherpaOnnxC.framework/Headers"))
        }
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
            linkerOpts("-F${sliceDir.absolutePath}", "-framework", "SherpaOnnxC")
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(files(rootProject.file("third_party/sherpa-onnx/sherpa-onnx-2.0.4.aar")))
        }
        androidInstrumentedTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.androidx.test.core)
            implementation(libs.androidx.test.ext.junit)
            implementation(libs.androidx.test.runner)
        }
    }
}

android {
    namespace = "com.example.asrgo"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.example.asrgo"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    sourceSets.getByName("main").assets.srcDir(rootProject.file("models"))
    buildTypes {
        getByName("release") { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

dependencies {
    debugImplementation(compose.uiTooling)
}

tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("Assets")) dependsOn(":prepareModel")
    if (name == "preBuild" || name.contains("interop", ignoreCase = true) || name.contains("FrameworkIos") || name.contains("EmbedAndSign") || name.contains("AppleFramework")) {
        dependsOn(":prepareSherpaOnnx")
    }
}