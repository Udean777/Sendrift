import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.ktlint)
}

val keystoreProps = Properties()
rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use {
    keystoreProps.load(it)
}
val releaseStorePath =
    keystoreProps["storeFile"]?.toString()
        ?: providers.environmentVariable("KEYSTORE_FILE").orNull
val releaseStoreFile =
    releaseStorePath?.let { path ->
        file(path).takeIf { it.exists() } ?: rootProject.file(path.removePrefix("/"))
    }
val releaseStorePassword =
    providers.environmentVariable("KEYSTORE_PASSWORD").orNull
        ?: keystoreProps["storePassword"] as String?
val releaseKeyAlias =
    providers.environmentVariable("KEY_ALIAS").orNull
        ?: keystoreProps["keyAlias"] as String?
val releaseKeyPassword =
    providers.environmentVariable("KEY_PASSWORD").orNull
        ?: keystoreProps["keyPassword"] as String?
val releaseVersionCodeInput =
    providers.environmentVariable("VERSION_CODE").orNull
        ?: (findProperty("versionCode") as String?)
val releaseVersionNameInput =
    providers.environmentVariable("VERSION_NAME").orNull
        ?: (findProperty("versionName") as String?)
val androidSignalingUrl =
    providers.environmentVariable("SENDRIFT_SIGNALING_URL").orNull
        ?: (findProperty("sendriftSignalingUrl") as String?)
        ?: ""
val requireReleaseSigning =
    providers.environmentVariable("REQUIRE_RELEASE_SIGNING").orNull?.toBoolean() == true

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
        allWarningsAsErrors = true
    }
}
dependencies {
    implementation(project(":composeApp"))
    implementation(project(":shared"))
    implementation(libs.ktor.client.core)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtimeCompose)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.zxing.core)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

android {
    namespace = "id.sendrift.com"
    compileSdk {
        version =
            release(
                libs.versions.android.compileSdk
                    .get()
                    .toInt(),
            ) {
                minorApiLevel =
                    libs.versions.android.compileSdkMinor
                        .get()
                        .toInt()
            }
    }

    signingConfigs {
        create("release") {
            storeFile = releaseStoreFile
            storePassword = releaseStorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
            enableV4Signing = true
        }
    }

    defaultConfig {
        applicationId = "id.sendrift.com"
        minSdk =
            libs.versions.android.minSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.android.targetSdk
                .get()
                .toInt()
        versionCode = releaseVersionCodeInput?.toIntOrNull() ?: 1
        versionName = releaseVersionNameInput?.takeIf { it.isNotBlank() } ?: "1.0.0"
        manifestPlaceholders["sendriftSignalingUrl"] = androidSignalingUrl
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        release {
            val hasSigningConfig =
                releaseStoreFile != null &&
                    !releaseStorePassword.isNullOrBlank() &&
                    !releaseKeyAlias.isNullOrBlank() &&
                    !releaseKeyPassword.isNullOrBlank()
            if (hasSigningConfig) {
                signingConfig = signingConfigs.getByName("release")
            }
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    lint {
        abortOnError = true
        warningsAsErrors = true
        checkReleaseBuilds = false
        disable +=
            setOf(
                "AndroidGradlePluginVersion",
                "GradleDependency",
                "NewerVersionAvailable",
            )
    }
}

ktlint {
    android.set(true)
    filter {
        exclude { entry ->
            entry.file.path.contains("/build/")
        }
    }
}

val validateReleaseInputs =
    tasks.register("validateReleaseInputs") {
        group = "verification"
        description = "Checks required signing and version inputs before creating a release artifact."
        val configuredReleaseStoreFile = releaseStoreFile
        val configuredReleaseStorePassword = releaseStorePassword
        val configuredReleaseKeyAlias = releaseKeyAlias
        val configuredReleaseKeyPassword = releaseKeyPassword
        val configuredReleaseVersionCode = releaseVersionCodeInput
        val configuredReleaseVersionName = releaseVersionNameInput

        doLast {
            val missing =
                buildList {
                    if (configuredReleaseStoreFile == null || !configuredReleaseStoreFile.isFile) {
                        add("KEYSTORE_FILE / storeFile")
                    }
                    if (configuredReleaseStorePassword.isNullOrBlank()) add("KEYSTORE_PASSWORD / storePassword")
                    if (configuredReleaseKeyAlias.isNullOrBlank()) add("KEY_ALIAS / keyAlias")
                    if (configuredReleaseKeyPassword.isNullOrBlank()) add("KEY_PASSWORD / keyPassword")
                    if (configuredReleaseVersionCode?.toIntOrNull()?.let { it > 0 } != true) {
                        add("VERSION_CODE (positive integer)")
                    }
                    if (configuredReleaseVersionName.isNullOrBlank()) add("VERSION_NAME")
                }
            check(missing.isEmpty()) {
                "Release build refused. Set valid values for: ${missing.joinToString()}."
            }
            val semverRegex = Regex("\\d+\\.\\d+\\.\\d+(-[A-Za-z0-9.-]+)?")
            check(configuredReleaseVersionName!!.matches(semverRegex)) {
                "VERSION_NAME must use semantic version format, for example 0.1.0 or 0.2.0-beta.1."
            }
        }
    }

if (requireReleaseSigning) {
    tasks.configureEach {
        if (name == "bundleRelease" || name == "assembleRelease") {
            dependsOn(validateReleaseInputs)
        }
    }
}
