import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val rustWorkspaceDir = rootProject.file("..")
val userHomeDir = System.getProperty("user.home")
val cargoBinDir = File(userHomeDir, ".cargo/bin")
val cargoExecutable = File(cargoBinDir, "cargo").let { if (it.exists()) it.absolutePath else "cargo" }
val androidSdkDir = System.getenv("ANDROID_HOME")
    ?: System.getenv("ANDROID_SDK_ROOT")
    ?: rootProject.file("local.properties").takeIf { it.exists() }?.let { propsFile ->
        Properties().apply { propsFile.inputStream().use(::load) }.getProperty("sdk.dir")
    }
    ?: File(userHomeDir, "Android/Sdk").absolutePath

// Prefer ANDROID_NDK_HOME / ANDROID_NDK_ROOT; otherwise pick the newest installed NDK under $ANDROID_HOME/ndk/.
val androidNdkDir = System.getenv("ANDROID_NDK_HOME")
    ?: System.getenv("ANDROID_NDK_ROOT")
    ?: File(androidSdkDir, "ndk")
        .listFiles()
        ?.filter { it.isDirectory && File(it, "source.properties").exists() }
        ?.maxWithOrNull(
            compareBy<File> { dir -> dir.name.split('.').getOrNull(0)?.toIntOrNull() ?: -1 }
                .thenBy { dir -> dir.name.split('.').getOrNull(1)?.toIntOrNull() ?: -1 }
                .thenBy { dir -> dir.name.split('.').getOrNull(2)?.toIntOrNull() ?: -1 },
        )
        ?.absolutePath
    // Fallback if no NDK directory was auto-discovered yet; override via ANDROID_NDK_HOME.
    ?: File(androidSdkDir, "ndk/29.0.14206865").absolutePath

val augmentedPath = listOfNotNull(
    cargoBinDir.absolutePath,
    System.getenv("PATH"),
).joinToString(File.pathSeparator)

val uniffiOutDirFile = layout.buildDirectory.dir("generated/source/uniffi/kotlin").get().asFile
val jniLibsOutDirFile = layout.projectDirectory.dir("src/main/jniLibs").asFile

val buildHostRustLib = tasks.register<Exec>("buildHostRustLib") {
    group = "rust"
    description = "Builds host liblumina_ffi.so for UniFFI bindgen and JVM unit tests"
    workingDir = rustWorkspaceDir
    environment("PATH", augmentedPath)
    commandLine(cargoExecutable, "build", "-p", "lumina-ffi")
    inputs.dir(File(rustWorkspaceDir, "lumina-core/src"))
    inputs.dir(File(rustWorkspaceDir, "lumina-ffi/src"))
    inputs.file(File(rustWorkspaceDir, "lumina-core/Cargo.toml"))
    inputs.file(File(rustWorkspaceDir, "lumina-ffi/Cargo.toml"))
    inputs.file(File(rustWorkspaceDir, "lumina-ffi/uniffi.toml"))
    outputs.file(File(rustWorkspaceDir, "target/debug/liblumina_ffi.so"))
}

val generateUniFfiBindings = tasks.register<Exec>("generateUniFfiBindings") {
    group = "rust"
    description = "Generates Kotlin UniFFI bindings from liblumina_ffi.so"
    dependsOn(buildHostRustLib)
    workingDir = rustWorkspaceDir
    environment("PATH", augmentedPath)
    val hostLib = File(rustWorkspaceDir, "target/debug/liblumina_ffi.so")
    doFirst {
        uniffiOutDirFile.mkdirs()
    }
    commandLine(
        cargoExecutable,
        "run",
        "-p",
        "lumina-ffi",
        "--bin",
        "uniffi-bindgen",
        "--",
        "generate",
        hostLib.absolutePath,
        "--language",
        "kotlin",
        "--no-format",
        "--out-dir",
        uniffiOutDirFile.absolutePath,
    )
    inputs.file(hostLib)
    inputs.file(File(rustWorkspaceDir, "lumina-ffi/uniffi.toml"))
    outputs.dir(uniffiOutDirFile)
}

val buildAndroidRustNdk = tasks.register<Exec>("buildAndroidRustNdk") {
    group = "rust"
    description = "Cross-compiles liblumina_ffi.so for Android arm64-v8a and x86_64 via cargo-ndk"
    workingDir = rustWorkspaceDir
    environment("PATH", augmentedPath)
    environment("ANDROID_HOME", androidSdkDir)
    environment("ANDROID_NDK_HOME", androidNdkDir)
    doFirst {
        jniLibsOutDirFile.mkdirs()
    }
    commandLine(
        cargoExecutable,
        "ndk",
        "-t",
        "arm64-v8a",
        "-t",
        "x86_64",
        "-P",
        "28",
        "-o",
        jniLibsOutDirFile.absolutePath,
        "build",
        "--release",
        "-p",
        "lumina-ffi",
    )
    inputs.dir(File(rustWorkspaceDir, "lumina-core/src"))
    inputs.dir(File(rustWorkspaceDir, "lumina-ffi/src"))
    inputs.file(File(rustWorkspaceDir, "lumina-core/Cargo.toml"))
    inputs.file(File(rustWorkspaceDir, "lumina-ffi/Cargo.toml"))
    inputs.file(File(rustWorkspaceDir, "Cargo.toml"))
    outputs.file(File(jniLibsOutDirFile, "arm64-v8a/liblumina_ffi.so"))
    outputs.file(File(jniLibsOutDirFile, "x86_64/liblumina_ffi.so"))
}

android {
    namespace = "com.luminacalc.android"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.luminacalc.android"
        minSdk = 28
        targetSdk = 37
        versionCode = 2
        versionName = "0.4.0"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        getByName("main") {
            kotlin.directories.add(uniffiOutDirFile.absolutePath)
        }
    }

    bundle {
        language {
            enableSplit = false
        }
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = false
        disable += "ObsoleteSdkInt"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

composeCompiler {
    // Strong Skipping is enabled by default in Kotlin 2.0.20+ / 2.4.x Compose Compiler.
    includeSourceInformation = false
}

tasks.named("preBuild") {
    dependsOn(generateUniFfiBindings, buildAndroidRustNdk)
}

tasks.withType<Test>().configureEach {
    dependsOn(buildHostRustLib)
    systemProperty("jna.library.path", File(rustWorkspaceDir, "target/debug").absolutePath)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(variantOf(libs.jna) { artifactType("aar") })

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.jna)
}
