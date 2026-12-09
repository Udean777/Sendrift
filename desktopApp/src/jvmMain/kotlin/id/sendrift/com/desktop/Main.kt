package id.sendrift.com.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import id.sendrift.com.core.di.DesktopSendrift
import id.sendrift.com.desktop.ui.DesktopTheme
import id.sendrift.com.desktop.ui.DesktopWindow
import id.sendrift.com.desktop.ui.SectionTitle
import kotlinx.coroutines.launch
import java.awt.Dimension
import java.awt.FileDialog
import java.io.FilenameFilter
import java.net.InetAddress
import javax.imageio.ImageIO

private val MEDIA_EXTENSIONS =
    setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "mp4", "mov", "mkv", "avi", "webm")

fun main() {
    val startup = runCatching { DesktopSendrift() }
    val desktop = startup.getOrNull()
    val localDeviceName =
        runCatching {
            InetAddress
                .getLocalHost()
                .hostName
                .substringBefore('.')
                .ifBlank { null }
        }.getOrNull() ?: System.getProperty("os.name", "Desktop")

    application {
        val scope = rememberCoroutineScope()
        var closing by remember { mutableStateOf(false) }
        val systemDark = isSystemInDarkTheme()
        var darkTheme by remember { mutableStateOf(systemDark) }
        val windowIcon =
            remember {
                runCatching {
                    Thread
                        .currentThread()
                        .contextClassLoader
                        ?.getResourceAsStream("icons/window-icon.png")
                        ?.use { stream -> BitmapPainter(ImageIO.read(stream).toComposeImageBitmap()) }
                }.getOrNull()
            }

        Window(
            title = "Sendrift",
            icon = windowIcon,
            state = rememberWindowState(width = 1120.dp, height = 740.dp),
            onCloseRequest = {
                if (!closing) {
                    closing = true
                    scope.launch {
                        try {
                            desktop?.close()
                        } finally {
                            exitApplication()
                        }
                    }
                }
            },
        ) {
            LaunchedEffect(window) {
                window.minimumSize = Dimension(360, 560)
            }
            DesktopTheme(darkTheme = darkTheme) {
                Surface(Modifier.fillMaxSize()) {
                    if (desktop != null) {
                        DesktopWindow(
                            store = desktop.store,
                            closing = closing,
                            localDeviceName = localDeviceName,
                            darkTheme = darkTheme,
                            onToggleTheme = { darkTheme = !darkTheme },
                            chooseFiles = { photosOnly ->
                                val title = if (photosOnly) "Choose photos or videos" else "Choose files to send"
                                FileDialog(window, title, FileDialog.LOAD).let { picker ->
                                    try {
                                        picker.isMultipleMode = true
                                        if (photosOnly) {
                                            picker.filenameFilter =
                                                FilenameFilter { _, name ->
                                                    val ext = name.substringAfterLast('.', "").lowercase()
                                                    ext in MEDIA_EXTENSIONS
                                                }
                                        }
                                        picker.isVisible = true
                                        picker.files.toList()
                                    } finally {
                                        picker.dispose()
                                    }
                                }
                            },
                        )
                    } else {
                        Column(Modifier.padding(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionTitle("Sendrift could not open")
                            Text(startup.exceptionOrNull()?.cause?.message ?: startup.exceptionOrNull()?.message.orEmpty())
                            Button(onClick = ::exitApplication) { Text("Close") }
                        }
                    }
                }
            }
        }
    }
}
