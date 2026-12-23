package id.sendrift.com.features.update

data class UpdateStep(
    val title: String,
    val command: String? = null,
    val url: String? = null,
)

data class UpdateGuideContent(
    val platform: UpdatePlatform,
    val steps: List<UpdateStep>,
    val releasesUrl: String,
    val fullGuideUrl: String,
)

/**
 * Single source of truth for in-app update instructions across Desktop, Android, and iOS.
 * Keep steps concise (max 3 per platform) and aligned with docs/INSTALL.md.
 */
object UpdateGuide {
    const val RELEASES_URL = "https://github.com/Udean777/Sendrift/releases"
    const val FULL_GUIDE_URL = "https://github.com/Udean777/Sendrift/blob/main/docs/INSTALL.md"

    private const val MACOS_INSTALL_SCRIPT =
        "curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-macos.sh | bash"
    private const val LINUX_INSTALL_SCRIPT =
        "curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-linux.sh | bash"
    private const val HOMEBREW_INSTALL_CMD =
        "brew tap Udean777/sendrift https://github.com/Udean777/Sendrift.git && brew install --cask Udean777/sendrift/sendrift-app"
    private const val ANDROID_LATEST_APK_URL =
        "https://github.com/Udean777/Sendrift/releases/latest/download/Sendrift-latest.apk"

    fun forPlatform(
        platform: UpdatePlatform,
        latestVersion: String? = null,
        assetUrl: String? = null,
    ): UpdateGuideContent {
        val versionPlaceholder = latestVersion?.removePrefix("v")?.takeIf { it.isNotBlank() } ?: "<version>"
        val steps =
            when (platform) {
                UpdatePlatform.MACOS ->
                    listOf(
                        UpdateStep(
                            title = "Run the one-line CLI installer (recommended)",
                            command = MACOS_INSTALL_SCRIPT,
                        ),
                        UpdateStep(
                            title = "Or install/update via Homebrew Cask",
                            command = HOMEBREW_INSTALL_CMD,
                        ),
                        UpdateStep(
                            title = "Or download the .dmg and clear Gatekeeper if warned",
                            command = "xattr -cr /Applications/Sendrift.app",
                            url = assetUrl ?: RELEASES_URL,
                        ),
                    )

                UpdatePlatform.WINDOWS ->
                    listOf(
                        UpdateStep(
                            title = "Download Sendrift-v$versionPlaceholder-Windows-x64.exe",
                            url = assetUrl ?: RELEASES_URL,
                        ),
                        UpdateStep(
                            title = "Run the installer to update your existing Sendrift copy",
                        ),
                        UpdateStep(
                            title = "If SmartScreen appears, click More info → Run anyway",
                        ),
                    )

                UpdatePlatform.LINUX ->
                    listOf(
                        UpdateStep(
                            title = "Run the one-line CLI installer (recommended)",
                            command = LINUX_INSTALL_SCRIPT,
                        ),
                        UpdateStep(
                            title = "Or download the .deb and install via apt",
                            command = "sudo apt install ./Sendrift-v$versionPlaceholder-Linux-x64.deb",
                            url = assetUrl ?: RELEASES_URL,
                        ),
                    )

                UpdatePlatform.ANDROID ->
                    listOf(
                        UpdateStep(
                            title = "Download Sendrift-latest.apk from GitHub Releases",
                            url = assetUrl ?: ANDROID_LATEST_APK_URL,
                        ),
                        UpdateStep(
                            title = "Open the .apk and allow Install unknown apps if prompted",
                        ),
                        UpdateStep(
                            title = "Tap Install to update Sendrift",
                        ),
                    )

                UpdatePlatform.IOS ->
                    listOf(
                        UpdateStep(
                            title = "Pull the latest source code on macOS",
                            command = "git pull origin main",
                        ),
                        UpdateStep(
                            title = "Open iosApp/iosApp.xcodeproj in Xcode 16+",
                        ),
                        UpdateStep(
                            title = "Select the iosApp scheme and Run on Simulator or your device",
                        ),
                    )

                UpdatePlatform.WEB ->
                    listOf(
                        UpdateStep(
                            title = "Refresh this browser tab to load the latest web release",
                        ),
                    )
            }
        return UpdateGuideContent(
            platform = platform,
            steps = steps,
            releasesUrl = RELEASES_URL,
            fullGuideUrl = FULL_GUIDE_URL,
        )
    }
}
