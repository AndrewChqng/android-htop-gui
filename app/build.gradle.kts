import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
}

android {
    namespace = "com.andrewchqng.htop"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.andrewchqng.htop"
        minSdk = 24
        targetSdk = 36
        versionCode = 10
        versionName = "1.5.2"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("standard") {
            dimension = "distribution"
            isDefault = true
            minSdk = 24
            proguardFile("src/standard/proguard-rules.pro")
        }
        create("legacy") {
            dimension = "distribution"
            minSdk = 21
            versionNameSuffix = "-legacy"
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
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
        jniLibs.useLegacyPackaging = true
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
    if (System.getenv("API").isNullOrBlank()) {
        environment("API", targetApi)
    }
    onlyIf {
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

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(ensureBundledHtop)
}

val releaseLegacySigning = android.signingConfigs.findByName("releaseLegacy")
if (releaseLegacySigning != null) {
    androidComponents {
        onVariants(selector().withFlavor("distribution" to "legacy").withBuildType("release")) { variant ->
            variant.signingConfig.setConfig(releaseLegacySigning)
        }
    }
}

val flavorPreBundleNames = setOf("buildStandardReleasePreBundle", "buildLegacyReleasePreBundle")
tasks.matching { it.name in flavorPreBundleNames }.configureEach {
    doFirst {
        val flavorDir = if (name.contains("Legacy")) "legacyRelease" else "standardRelease"
        val minifyTask = if (name.contains("Legacy")) "minifyLegacyReleaseWithR8" else "minifyStandardReleaseWithR8"
        val dir = layout.buildDirectory
            .dir("intermediates/shrunk_resources_proto_format/$flavorDir/$minifyTask")
            .get()
            .asFile
        dir.listFiles()
            ?.filter { it.name.endsWith(".ap_") && !it.name.contains("universal") }
            ?.forEach { it.delete() }
    }
}

val hasReleaseSigning = android.signingConfigs.findByName("release") != null
extensions.extraProperties.set("hasReleaseSigningForApks", hasReleaseSigning)
extensions.extraProperties.set(
    "applicationIdForApks",
    android.defaultConfig.applicationId ?: "com.andrewchqng.htop",
)
apply(from = "package-apks.gradle.kts")

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget("21")
    }
}

tasks.register("testDebugUnitTest") {
    dependsOn("testStandardDebugUnitTest", "testLegacyDebugUnitTest")
}

tasks.register("lintDebug") {
    dependsOn("lintStandardDebug", "lintLegacyDebug")
}

dependencies {
    "standardImplementation"("androidx.core:core-ktx:1.18.0")
    "standardImplementation"("dev.rikka.shizuku:api:13.1.5")
    "standardImplementation"("dev.rikka.shizuku:provider:13.1.5")
    "legacyImplementation"("androidx.core:core-ktx:1.15.0")
    testImplementation("junit:junit:4.13.2")
}
