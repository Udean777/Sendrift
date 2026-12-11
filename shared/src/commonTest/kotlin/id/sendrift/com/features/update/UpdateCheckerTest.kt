package id.sendrift.com.features.update

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateCheckerTest {
    @Test
    fun `version comparison handles semver and v prefix`() {
        assertTrue(Version.isNewer("1.2.0", "1.1.0"))
        assertTrue(Version.isNewer("v1.2.0", "1.1.0"))
        assertTrue(Version.isNewer("2.0.0", "v1.9.9"))
        assertTrue(Version.isNewer("1.2.0", "1.2.0-rc.1"))

        assertFalse(Version.isNewer("1.1.0", "1.1.0"))
        assertFalse(Version.isNewer("v1.1.0", "1.1.0"))
        assertFalse(Version.isNewer("1.0.9", "1.1.0"))
        assertFalse(Version.isNewer("invalid", "1.0.0"))
        assertFalse(Version.isNewer("1.2.0", "unknown"))
    }

    @Test
    fun `check parses release json sends github headers and matches platform assets`() =
        runTest {
            var capturedUserAgent: String? = null
            var capturedAccept: String? = null
            var capturedAuth: String? = null
            val releaseJson =
                """
                {
                  "tag_name": "v1.2.0",
                  "name": "Sendrift v1.2.0",
                  "html_url": "https://github.com/Udean777/Sendrift/releases/tag/v1.2.0",
                  "body": "Bug fixes and performance improvements.",
                  "extra_ignored_field": true,
                  "assets": [
                    {
                      "name": "Sendrift-v1.2.0-macOS-arm64.dmg",
                      "browser_download_url": "https://example.test/Sendrift-v1.2.0-macOS-arm64.dmg"
                    },
                    {
                      "name": "Sendrift-v1.2.0-Windows-x64.exe",
                      "browser_download_url": "https://example.test/Sendrift-v1.2.0-Windows-x64.exe"
                    },
                    {
                      "name": "Sendrift-v1.2.0-Linux-x64.deb",
                      "browser_download_url": "https://example.test/Sendrift-v1.2.0-Linux-x64.deb"
                    },
                    {
                      "name": "Sendrift-latest.apk",
                      "browser_download_url": "https://example.test/Sendrift-latest.apk"
                    }
                  ]
                }
                """.trimIndent()

            val engine =
                MockEngine { request ->
                    capturedUserAgent = request.headers[HttpHeaders.UserAgent]
                    capturedAccept = request.headers[HttpHeaders.Accept]
                    capturedAuth = request.headers[HttpHeaders.Authorization]
                    respond(
                        content = releaseJson,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }

            val checker = UpdateChecker(engine = engine)
            try {
                val macResult = assertIs<UpdateResult.Available>(checker.check("1.0.0", UpdatePlatform.MACOS))
                assertEquals("1.0.0", macResult.installedVersion)
                assertEquals("1.2.0", macResult.latestVersion)
                assertEquals("https://github.com/Udean777/Sendrift/releases/tag/v1.2.0", macResult.releaseUrl)
                assertEquals("Bug fixes and performance improvements.", macResult.notes)
                assertEquals("Sendrift-v1.2.0-macOS-arm64.dmg", macResult.assetName)
                assertEquals("https://example.test/Sendrift-v1.2.0-macOS-arm64.dmg", macResult.assetUrl)

                assertTrue(capturedUserAgent?.startsWith("Sendrift/") == true)
                assertEquals("application/vnd.github.v3+json", capturedAccept)
                assertNull(capturedAuth)

                val winResult = assertIs<UpdateResult.Available>(checker.check("1.0.0", UpdatePlatform.WINDOWS))
                assertEquals("https://example.test/Sendrift-v1.2.0-Windows-x64.exe", winResult.assetUrl)

                val linuxResult = assertIs<UpdateResult.Available>(checker.check("1.0.0", UpdatePlatform.LINUX))
                assertEquals("https://example.test/Sendrift-v1.2.0-Linux-x64.deb", linuxResult.assetUrl)

                val androidResult = assertIs<UpdateResult.Available>(checker.check("1.0.0", UpdatePlatform.ANDROID))
                assertEquals("https://example.test/Sendrift-latest.apk", androidResult.assetUrl)

                val iosResult = assertIs<UpdateResult.Available>(checker.check("1.0.0", UpdatePlatform.IOS))
                assertNull(iosResult.assetUrl)

                val upToDate = assertIs<UpdateResult.UpToDate>(checker.check("1.2.0", UpdatePlatform.MACOS))
                assertEquals("1.2.0", upToDate.latestVersion)
            } finally {
                checker.close()
            }
        }

    @Test
    fun `check returns failed on non-success status or unknown installed version`() =
        runTest {
            val engine =
                MockEngine {
                    respond("rate limit exceeded", HttpStatusCode.Forbidden)
                }
            val checker = UpdateChecker(engine = engine)
            try {
                assertIs<UpdateResult.Failed>(checker.check("1.0.0", UpdatePlatform.MACOS))
                assertIs<UpdateResult.Failed>(checker.check("unknown", UpdatePlatform.MACOS))
            } finally {
                checker.close()
            }
        }

    @Test
    fun `update guide provides non-empty bounded steps and expected commands per platform`() {
        UpdatePlatform.entries.forEach { platform ->
            val guide = UpdateGuide.forPlatform(platform, latestVersion = "1.2.0")
            assertTrue(guide.steps.isNotEmpty(), "Expected steps for $platform")
            assertTrue(guide.steps.size <= 3, "Expected at most 3 steps for $platform")
            assertEquals(UpdateGuide.FULL_GUIDE_URL, guide.fullGuideUrl)
            assertEquals(UpdateGuide.RELEASES_URL, guide.releasesUrl)
        }

        val macGuide = UpdateGuide.forPlatform(UpdatePlatform.MACOS, latestVersion = "1.2.0")
        assertTrue(macGuide.steps.any { it.command?.contains("install-macos.sh") == true })
        assertTrue(macGuide.steps.any { it.command?.contains("xattr -cr /Applications/Sendrift.app") == true })

        val linuxGuide = UpdateGuide.forPlatform(UpdatePlatform.LINUX, latestVersion = "1.2.0")
        assertTrue(linuxGuide.steps.any { it.command?.contains("install-linux.sh") == true })
        assertTrue(linuxGuide.steps.any { it.command?.contains("Sendrift-v1.2.0-Linux-x64.deb") == true })

        val androidGuide = UpdateGuide.forPlatform(UpdatePlatform.ANDROID, latestVersion = "1.2.0")
        assertTrue(androidGuide.steps.any { it.url?.contains("Sendrift-latest.apk") == true })

        val iosGuide = UpdateGuide.forPlatform(UpdatePlatform.IOS, latestVersion = "1.2.0")
        assertTrue(iosGuide.steps.any { it.title.contains("iosApp/iosApp.xcodeproj") })
    }
}
