package id.sendrift.com.features.update

import id.sendrift.com.core.network.createPlatformHttpClientEngine
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class UpdatePlatform {
    MACOS,
    WINDOWS,
    LINUX,
    ANDROID,
    IOS,
    WEB,
}

sealed interface UpdateResult {
    data class UpToDate(
        val latestVersion: String,
    ) : UpdateResult

    data class Available(
        val installedVersion: String,
        val latestVersion: String,
        val releaseUrl: String,
        val notes: String,
        val assetName: String? = null,
        val assetUrl: String? = null,
    ) : UpdateResult

    data class Failed(
        val reason: String,
    ) : UpdateResult
}

data class Version(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
) : Comparable<Version> {
    override fun compareTo(other: Version): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return when {
            preRelease == null && other.preRelease == null -> 0
            preRelease == null -> 1
            other.preRelease == null -> -1
            else -> preRelease.compareTo(other.preRelease)
        }
    }

    override fun toString(): String = if (preRelease == null) "$major.$minor.$patch" else "$major.$minor.$patch-$preRelease"

    companion object {
        fun parse(raw: String): Version? {
            val cleaned =
                raw
                    .trim()
                    .removePrefix("v")
                    .removePrefix("V")
                    .substringBefore('+')
            if (cleaned.isEmpty()) return null
            val dashIndex = cleaned.indexOf('-')
            val core = if (dashIndex >= 0) cleaned.substring(0, dashIndex) else cleaned
            val preRelease =
                if (dashIndex >= 0) {
                    cleaned.substring(dashIndex + 1).takeIf { it.isNotEmpty() }
                } else {
                    null
                }
            val parts = core.split('.')
            if (parts.size != 3) return null
            val major = parts[0].toIntOrNull() ?: return null
            val minor = parts[1].toIntOrNull() ?: return null
            val patch = parts[2].toIntOrNull() ?: return null
            if (major < 0 || minor < 0 || patch < 0) return null
            return Version(major = major, minor = minor, patch = patch, preRelease = preRelease)
        }

        fun isNewer(
            candidate: String,
            current: String,
        ): Boolean {
            val candidateVersion = parse(candidate) ?: return false
            val currentVersion = parse(current) ?: return false
            return candidateVersion > currentVersion
        }
    }
}

@Serializable
internal data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    @SerialName("html_url") val htmlUrl: String,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
internal data class GitHubAssetDto(
    val name: String,
    @SerialName("browser_download_url") val downloadUrl: String,
)

class UpdateChecker(
    engine: HttpClientEngine = createPlatformHttpClientEngine(),
    private val releaseApiUrl: String = GITHUB_LATEST_RELEASE_URL,
) {
    private val json = Json { ignoreUnknownKeys = true }

    // Dedicated client avoids SendriftHttpClient's relay auth/retry plugins when calling GitHub.
    private val httpClient =
        HttpClient(engine) {
            expectSuccess = false
        }

    suspend fun check(
        installedVersion: String,
        platform: UpdatePlatform,
    ): UpdateResult {
        val parsedInstalled =
            Version.parse(installedVersion)
                ?: return UpdateResult.Failed("Installed version is unknown ($installedVersion).")

        val response =
            try {
                httpClient.get(releaseApiUrl) {
                    header(HttpHeaders.UserAgent, "Sendrift/$parsedInstalled")
                    header(HttpHeaders.Accept, GITHUB_ACCEPT_HEADER)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                return UpdateResult.Failed(e.message ?: "Unable to reach GitHub Releases.")
            }

        if (!response.status.isSuccess()) {
            return UpdateResult.Failed("GitHub returned HTTP ${response.status.value}.")
        }

        val release =
            try {
                json.decodeFromString(GitHubReleaseDto.serializer(), response.bodyAsText())
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                return UpdateResult.Failed("Failed to parse release metadata: ${e.message ?: "invalid JSON"}")
            }

        val latestClean =
            release.tagName
                .trim()
                .removePrefix("v")
                .removePrefix("V")
        if (Version.parse(latestClean) == null) {
            return UpdateResult.Failed("Invalid release version tag: ${release.tagName}")
        }

        return if (Version.isNewer(candidate = latestClean, current = installedVersion)) {
            val matchedAsset = findAssetForPlatform(release.assets, latestClean, platform)
            UpdateResult.Available(
                installedVersion = parsedInstalled.toString(),
                latestVersion = latestClean,
                releaseUrl = release.htmlUrl,
                notes = release.body.orEmpty().trim(),
                assetName = matchedAsset?.name,
                assetUrl = matchedAsset?.downloadUrl,
            )
        } else {
            UpdateResult.UpToDate(latestVersion = latestClean)
        }
    }

    fun close() {
        httpClient.close()
    }

    private fun findAssetForPlatform(
        assets: List<GitHubAssetDto>,
        version: String,
        platform: UpdatePlatform,
    ): GitHubAssetDto? {
        val expectedName =
            when (platform) {
                UpdatePlatform.MACOS -> "Sendrift-v$version-macOS-arm64.dmg"
                UpdatePlatform.WINDOWS -> "Sendrift-v$version-Windows-x64.exe"
                UpdatePlatform.LINUX -> "Sendrift-v$version-Linux-x64.deb"
                UpdatePlatform.ANDROID -> "Sendrift-latest.apk"
                UpdatePlatform.IOS, UpdatePlatform.WEB -> return null
            }
        return assets.firstOrNull { it.name == expectedName }
    }

    companion object {
        const val GITHUB_LATEST_RELEASE_URL =
            "https://api.github.com/repos/Udean777/Sendrift/releases/latest"
        private const val GITHUB_ACCEPT_HEADER = "application/vnd.github.v3+json"
    }
}
