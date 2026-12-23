@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package id.sendrift.com.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@JsFun("() => typeof window !== 'undefined' && window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches")
private external fun jsPrefersReducedMotion(): Boolean

@Composable
actual fun rememberReducedMotion(): Boolean = remember { jsPrefersReducedMotion() }
