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
                            title = "Update with one Terminal command (recommended)",
                            command = MACOS_INSTALL_SCRIPT,
                        ),
                        UpdateStep(
                            title = "Or update using Homebrew",
                            command = HOMEBREW_INSTALL_CMD,
                        ),
                        UpdateStep(
                            title = "Or download the Mac installer directly",
                            command = "xattr -cr /Applications/Sendrift.app",
                            url = assetUrl ?: RELEASES_URL,
                        ),
                    )

                UpdatePlatform.WINDOWS ->
                    listOf(
                        UpdateStep(
                            title = "Download the latest Windows installer",
                            url = assetUrl ?: RELEASES_URL,
                        ),
                        UpdateStep(
                            title = "Run the installer to update Sendrift",
                        ),
                        UpdateStep(
                            title = "If Windows SmartScreen appears, choose More info, then Run anyway",
                        ),
                    )

                UpdatePlatform.LINUX ->
                    listOf(
                        UpdateStep(
                            title = "Update with one Terminal command (recommended)",
                            command = LINUX_INSTALL_SCRIPT,
                        ),
                        UpdateStep(
                            title = "Or download the Debian or Ubuntu package and install it",
                            command = "sudo apt install ./Sendrift-v$versionPlaceholder-Linux-x64.deb",
                            url = assetUrl ?: RELEASES_URL,
                        ),
                    )

                UpdatePlatform.ANDROID ->
                    listOf(
                        UpdateStep(
                            title = "Download the latest Android installer",
                            url = assetUrl ?: ANDROID_LATEST_APK_URL,
                        ),
                        UpdateStep(
                            title = "Open the downloaded file and allow installing apps if asked",
                        ),
                        UpdateStep(
                            title = "Tap Install to update Sendrift",
                        ),
                    )

                UpdatePlatform.IOS ->
                    listOf(
                        UpdateStep(
                            title = "Get the latest code on your Mac",
                            command = "git pull origin main",
                        ),
                        UpdateStep(
                            title = "Open iosApp/iosApp.xcodeproj in Xcode 16+",
                        ),
                        UpdateStep(
                            title = "Choose the iosApp scheme and run it on your device",
                        ),
                    )

                UpdatePlatform.WEB ->
                    listOf(
                        UpdateStep(
                            title = "Refresh this browser tab to use the latest version",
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
