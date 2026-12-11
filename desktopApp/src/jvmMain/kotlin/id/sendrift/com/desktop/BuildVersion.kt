package id.sendrift.com.desktop

import java.io.InputStream
import java.util.Properties

internal object BuildVersion {
    private const val RESOURCE_NAME = "sendrift-version.properties"
    const val UNKNOWN = "unknown"

    val current: String by lazy {
        val stream =
            Thread.currentThread().contextClassLoader?.getResourceAsStream(RESOURCE_NAME)
                ?: BuildVersion::class.java.classLoader?.getResourceAsStream(RESOURCE_NAME)
        readFromStream(stream)
    }

    internal fun readFromStream(stream: InputStream?): String {
        if (stream == null) return UNKNOWN
        return runCatching {
            stream.use { input ->
                Properties()
                    .apply { load(input) }
                    .getProperty("version")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: UNKNOWN
            }
        }.getOrDefault(UNKNOWN)
    }
}
