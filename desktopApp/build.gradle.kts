import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.ktlint)
}

val desktopPackageVersion =
    providers
        .environmentVariable("VERSION_NAME")
        .orNull
        ?.takeIf { it.isNotBlank() }
        ?: (findProperty("versionName") as String?)?.takeIf { it.isNotBlank() }
        ?: "1.0.0"

val generateVersionProperties by tasks.registering {
    val outputDir = layout.buildDirectory.dir("generated/resources/version")
    val versionValue = desktopPackageVersion
    inputs.property("version", versionValue)
    outputs.dir(outputDir)
    doLast {
        val dir = outputDir.get().asFile
        dir.mkdirs()
        dir.resolve("sendrift-version.properties").writeText("version=$versionValue\n")
    }
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_17
        }
    }
    sourceSets {
        jvmMain {
            resources.srcDir(generateVersionProperties.map { layout.buildDirectory.dir("generated/resources/version").get() })
            dependencies {
                implementation(project(":shared"))
                implementation(compose.desktop.currentOs)
                implementation(libs.compose.material3)
                implementation(libs.phosphor.icons)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.zxing.core)
            }
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.testJunit)
        }
    }
}

val desktopSignalingUrl =
    providers
        .environmentVariable("SENDRIFT_SIGNALING_URL")
        .orNull
        ?.takeIf { it.isNotBlank() }
        ?: (findProperty("sendriftSignalingUrl") as String?)?.takeIf { it.isNotBlank() }
        ?: ""

compose.desktop {
    application {
        mainClass = "id.sendrift.com.desktop.MainKt"
        // Limit how long mDNS caches a desktop peer that cannot send a goodbye.
        jvmArgs += "-Dnet.dns.ttl=60"
        if (desktopSignalingUrl.isNotEmpty()) {
            jvmArgs += "-Dsendrift.signaling.url=$desktopSignalingUrl"
        }
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Exe, TargetFormat.Deb)
            packageName = "Sendrift"
            packageVersion = desktopPackageVersion
            modules(
                "java.instrument",
                "java.management",
                "java.sql",
                "jdk.crypto.ec",
                "jdk.unsupported",
            )
            macOS {
                bundleID = "id.sendrift.com.desktop"
                minimumSystemVersion = "13.0"
                iconFile.set(project.file("src/jvmMain/resources/icons/sendrift.icns"))
                infoPlist {
                    extraKeysRawXml =
                        """
                        <key>CFBundleDisplayName</key>
                        <string>Sendrift</string>
                        <key>NSLocalNetworkUsageDescription</key>
                        <string>Sendrift discovers nearby devices and transfers files on your local network.</string>
                        <key>NSBonjourServices</key>
                        <array><string>_sendrift._tcp</string></array>
                        """.trimIndent()
                }
            }
            windows {
                menu = true
                shortcut = true
                perUserInstall = true
                upgradeUuid = "8f4d6a2e-7b1c-4e9f-9a3d-2c5b8e1f4a70"
                iconFile.set(project.file("src/jvmMain/resources/icons/sendrift.ico"))
            }
            linux {
                packageName = "sendrift"
                debMaintainer = "Sendrift <noreply@sendrift.id>"
                menuGroup = "Network"
                appCategory = "Network"
                shortcut = true
                iconFile.set(project.file("src/jvmMain/resources/icons/sendrift.png"))
            }
        }
    }
}
