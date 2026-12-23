package id.sendrift.com.core.network

import kotlinx.serialization.json.Json

val DefaultSendriftJson: Json =
    Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
