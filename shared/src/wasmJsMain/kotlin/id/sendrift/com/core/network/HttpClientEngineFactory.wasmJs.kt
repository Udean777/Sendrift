package id.sendrift.com.core.network

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.js.Js

actual fun createPlatformHttpClientEngine(): HttpClientEngine = Js.create()
