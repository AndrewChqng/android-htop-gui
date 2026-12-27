import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
}

val enableClassic = providers.gradleProperty("enableClassic")
    .map { it.equals("true", ignoreCase = true) }
    .getOrElse(false)

val standardMinSdk21 = providers.gradleProperty("standardMinSdk21")
    .map { it.equals("true", ignoreCase = true) }
    .getOrElse(false)
val standardMinSdk = if (standardMinSdk21) 21 else 24

android {
    namespace = "com.andrewchqng.htop"
    compileSdk = 37
    ndkVersion = if (enableClassic) "23.2.8568313" else "28.2.13676358"

    val baseVersionCode = 21

    defaultConfig {
        applicationId = "com.andrewchqng.htop"
        minSdk = standardMinSdk
        targetSdk = 37
        versionCode = baseVersionCode * 10 + 2
        versionName = "1.5.13"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources {
        localeFilters += "en"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("standard") {
            dimension = "distribution"
            isDefault = true
            minSdk = standardMinSdk
            versionCode = baseVersionCode * 10 + 2
            resValue("string", "flavor_name", "standard")
            proguardFile("src/standard/proguard-rules.pro")
        }
        create("legacy") {
            dimension = "distribution"
            minSdk = 21
            versionCode = baseVersionCode * 10 + 1
            resValue("string", "flavor_name", "legacy")
            versionNameSuffix = "-legacy"
        }
        if (enableClassic) {
            create("classic") {
                dimension = "distribution"
                minSdk = 16
                versionCode = baseVersionCode * 10
                resValue("string", "flavor_name", "classic")
                versionNameSuffix = "-classic"
                vectorDrawables.generatedDensities("mdpi", "hdpi", "xhdpi")
            }
        }
    }

    if (enableClassic) {
        sourceSets.named("classic") {
            kotlin.directories.add("src/legacy/java")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            if (enableClassic) {
                include("armeabi-v7a", "x86")
            } else {
                include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            }
            isUniversalApk = true
        }
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties().apply {
        if (keystorePropsFile.exists()) {
            keystorePropsFile.inputStream().use { load(it) }
        }
    }
    val releaseStoreFile = keystoreProps.getProperty("storeFile")
        ?: providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull
    val releaseStorePassword = keystoreProps.getProperty("storePassword")
        ?: providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orNull
    val releaseKeyAlias = keystoreProps.getProperty("keyAlias")
        ?: providers.environmentVariable("ANDROID_KEY_ALIAS").orNull
    val releaseKeyPassword = keystoreProps.getProperty("keyPassword")
        ?: providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull

    signingConfigs {
        if (!releaseStoreFile.isNullOrBlank() &&
            !releaseStorePassword.isNullOrBlank() &&
            !releaseKeyAlias.isNullOrBlank() &&
            !releaseKeyPassword.isNullOrBlank()
        ) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = false
            }
            create("releaseLegacy") {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = false
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo.include = false
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    packaging {
        // Required so libhtop_bundled.so is extracted to nativeLibraryDir and executable via execve().
        jniLibs.useLegacyPackaging = true
        resources.excludes += setOf(
            "kotlin/**",
            "DebugProbesKt.bin",
            "META-INF/*.version",
            "META-INF/com/android/build/gradle/**",
        )
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        disable += setOf(
            "AndroidGradlePluginVersion",
            "GradleDependency",
            "NewerVersionAvailable",
        )
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        aidl = true
        resValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

val ensureBundledHtop = tasks.register<Exec>("ensureBundledHtop") {
    val jniDir = layout.projectDirectory.dir("src/main/jniLibs").asFile
    val versionsFile = rootProject.file("third_party/VERSIONS.txt")
    val requiredAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    val targetApi = (android.productFlavors.mapNotNull { it.minSdk }.minOrNull() ?: 21).toString()
    val forceFromSource = providers.gradleProperty("buildBundledHtopFromSource")
        .map { it.equals("true", ignoreCase = true) }
        .getOrElse(false)
    inputs.file(versionsFile).optional()
    outputs.files(requiredAbis.map { File(jniDir, "$it/libhtop_bundled.so") })
    val envApi = providers.environmentVariable("API").orNull
    if (envApi.isNullOrBlank()) {
        environment("API", targetApi)
    }
    onlyIf {
        if (enableClassic) {
            return@onlyIf false
        }
        val recordedApi = if (versionsFile.exists()) {
            versionsFile.readLines()
                .firstOrNull { it.startsWith("api=") }
                ?.substringAfter("api=")
                ?.trim()
        } else {
            null
        }
        forceFromSource || recordedApi != targetApi || requiredAbis.any { abi ->
            !File(jniDir, "$abi/libhtop_bundled.so").exists()
        }
    }
    workingDir = rootProject.projectDir
    commandLine("bash", rootProject.file("scripts/build-bundled-htop.sh").absolutePath)
}

if (enableClassic) {
    val verifyClassicBundledHtop = tasks.register("verifyClassicBundledHtop") {
        val classicJniDir = layout.projectDirectory.dir("src/classic/jniLibs").asFile
        val classicAbis = listOf("armeabi-v7a", "x86")
        doLast {
            val missing = classicAbis.filter { abi ->
                !File(classicJniDir, "$abi/libhtop_bundled.so").exists()
            }
            if (missing.isNotEmpty()) {
                error(
                    "Missing API 16 bundled htop for ${missing.joinToString(", ")} under ${classicJniDir.path}. " +
                        "Build them first with: API=16 ABIS=\"armeabi-v7a x86\" ANDROID_NDK_HOME=<ndk-r23c> " +
                        "./scripts/build-bundled-htop.sh --jni-dir app/src/classic/jniLibs",
                )
            }
        }
    }
    tasks.matching { it.name == "preBuild" }.configureEach {
        dependsOn(verifyClassicBundledHtop)
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(ensureBundledHtop)
}

if (enableClassic) {
    androidComponents {
        onVariants(selector().withFlavor("distribution" to "classic")) { variant ->
            variant.packaging.jniLibs.excludes.addAll(listOf("**/arm64-v8a/**", "**/x86_64/**"))
        }
    }
}

val releaseLegacySigning = android.signingConfigs.findByName("releaseLegacy")
if (releaseLegacySigning != null) {
    androidComponents {
        onVariants(selector().withFlavor("distribution" to "legacy").withBuildType("release")) { variant ->
            variant.signingConfig.from(releaseLegacySigning)
        }
        if (enableClassic) {
            onVariants(selector().withFlavor("distribution" to "classic").withBuildType("release")) { variant ->
                variant.signingConfig.from(releaseLegacySigning)
            }
        }
    }
}

// Workaround for AGP 9 with splits.abi.isEnable=true + isShrinkResources=true:
// removes conflicting non-universal split .ap_ files before preBundle runs.
val flavorPreBundleNames = buildSet {
    add("buildStandardReleasePreBundle")
    add("buildLegacyReleasePreBundle")
    if (enableClassic) {
        add("buildClassicReleasePreBundle")
    }
}
tasks.matching { it.name in flavorPreBundleNames }.configureEach {
    doFirst {
        val flavorDir = when {
            name.contains("Classic") -> "classicRelease"
            name.contains("Legacy") -> "legacyRelease"
            else -> "standardRelease"
        }
        val minifyTask = when {
            name.contains("Classic") -> "minifyClassicReleaseWithR8"
            name.contains("Legacy") -> "minifyLegacyReleaseWithR8"
            else -> "minifyStandardReleaseWithR8"
        }
        val dir = layout.buildDirectory
            .dir("intermediates/shrunk_resources_proto_format/$flavorDir/$minifyTask")
            .get()
            .asFile
        dir.listFiles()
            ?.filter { it.name.endsWith(".ap_") && !it.name.contains("universal") }
            ?.forEach { it.delete() }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget("21")
        freeCompilerArgs.addAll(
            "-Xno-param-assertions",
            "-Xno-call-assertions",
            "-Xno-receiver-assertions",
        )
    }
}

tasks.register("testDebugUnitTest") {
    dependsOn("testStandardDebugUnitTest", "testLegacyDebugUnitTest")
    if (enableClassic) {
        dependsOn("testClassicDebugUnitTest")
    }
}

tasks.register("lintDebug") {
    dependsOn("lintStandardDebug", "lintLegacyDebug")
    if (enableClassic) {
        dependsOn("lintClassicDebug")
    }
}

dependencies {
    compileOnly("androidx.annotation:annotation:1.9.1")
    "standardImplementation"("dev.rikka.shizuku:api:13.1.5")
    "standardImplementation"("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
}
