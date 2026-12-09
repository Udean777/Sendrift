package id.sendrift.com.features.transfer.data

import android.content.Context
import android.os.Build
import android.provider.Settings
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import java.util.UUID

private const val DISCOVERY_PREFS_NAME = "sendrift_discovery_prefs"
private const val KEY_DEVICE_ID = "device_id"

internal fun loadOrCreateAndroidDeviceIdentity(context: Context): LocalDeviceIdentity {
    val appContext = context.applicationContext
    return LocalDeviceIdentity(
        id = loadOrCreateDeviceId(appContext),
        name = resolveLocalDeviceName(appContext),
        os = DeviceOS.ANDROID,
    )
}

private fun loadOrCreateDeviceId(context: Context): String {
    val prefs = context.getSharedPreferences(DISCOVERY_PREFS_NAME, Context.MODE_PRIVATE)
    val existing = prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }
    if (existing != null) return existing
    val generated = UUID.randomUUID().toString()
    prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
    return generated
}

private fun resolveLocalDeviceName(context: Context): String {
    val configured =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            runCatching {
                Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
            }.getOrNull()?.takeIf { it.isNotBlank() }
        } else {
            null
        }
    return configured ?: Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android Device"
}
