package id.sendrift.com.desktop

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

fun main() {
    val startup = runCatching { DesktopSendrift() }
    val desktop = startup.getOrNull()
    application {
        val scope = rememberCoroutineScope()
        var closing by remember { mutableStateOf(false) }
        Window(
            title = "Sendrift",
            state = rememberWindowState(width = 920.dp, height = 650.dp),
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
                window.minimumSize = Dimension(640, 440)
            }
            DesktopTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (desktop != null) {
                        DesktopWindow(desktop.store, closing) {
                            FileDialog(window, "Choose files to send", FileDialog.LOAD).let { picker ->
                                try {
                                    picker.isMultipleMode = true
                                    picker.isVisible = true
                                    picker.files.toList()
                                } finally {
                                    picker.dispose()
                                }
                            }
                        }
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
