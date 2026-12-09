package id.sendrift.com.core.util

internal inline fun <reified T : Enum<T>> parseEnumOrDefault(
    raw: String?,
    default: T,
): T {
    val normalized = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return default
    return enumValues<T>().firstOrNull { it.name.equals(normalized, ignoreCase = true) } ?: default
}
