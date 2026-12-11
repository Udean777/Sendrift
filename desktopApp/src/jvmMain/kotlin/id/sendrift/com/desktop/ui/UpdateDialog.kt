package id.sendrift.com.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.transfer.PillButton
import id.sendrift.com.features.update.UpdateChecker
import id.sendrift.com.features.update.UpdateGuide
import id.sendrift.com.features.update.UpdatePlatform
import id.sendrift.com.features.update.UpdateResult
import id.sendrift.com.features.update.UpdateStep
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URI

private sealed interface UpdateDialogState {
    data object Checking : UpdateDialogState

    data class Done(
        val result: UpdateResult,
    ) : UpdateDialogState
}

internal fun detectDesktopUpdatePlatform(): UpdatePlatform {
    val osName = System.getProperty("os.name", "").lowercase()
    return when {
        osName.contains("mac") || osName.contains("darwin") -> UpdatePlatform.MACOS
        osName.contains("win") -> UpdatePlatform.WINDOWS
        else -> UpdatePlatform.LINUX
    }
}

@Composable
internal fun UpdateDialog(
    visible: Boolean,
    installedVersion: String,
    platform: UpdatePlatform,
    updateChecker: UpdateChecker,
    onDismiss: () -> Unit,
    onShowToast: (String, DesktopToastTone) -> Unit,
) {
    var checkAttempt by remember { mutableIntStateOf(0) }
    var dialogState by remember { mutableStateOf<UpdateDialogState>(UpdateDialogState.Checking) }

    LaunchedEffect(visible, checkAttempt) {
        if (visible) {
            dialogState = UpdateDialogState.Checking
            val result = updateChecker.check(installedVersion = installedVersion, platform = platform)
            dialogState = UpdateDialogState.Done(result)
        }
    }

    val palette = DesktopThemeExtras.palette

    DesktopModalOverlay(
        visible = visible,
        onDismiss = onDismiss,
        dismissible = true,
        maxWidth = 480.dp,
    ) {
        val statusLabel: String
        val statusBg: androidx.compose.ui.graphics.Color
        val statusFg: androidx.compose.ui.graphics.Color
        when (val state = dialogState) {
            UpdateDialogState.Checking -> {
                statusLabel = "Checking…"
                statusBg = palette.inset
                statusFg = MaterialTheme.colorScheme.onSurfaceVariant
            }

            is UpdateDialogState.Done ->
                when (state.result) {
                    is UpdateResult.UpToDate -> {
                        statusLabel = "Up to date"
                        statusBg = palette.sageContainer
                        statusFg = palette.onSageContainer
                    }

                    is UpdateResult.Available -> {
                        statusLabel = "Update available"
                        statusBg = palette.terracottaContainer
                        statusFg = palette.onTerracottaContainer
                    }

                    is UpdateResult.Failed -> {
                        statusLabel = "Check failed"
                        statusBg = palette.dangerContainer
                        statusFg = palette.onDangerContainer
                    }
                }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircleIconButton(
                        icon = DesktopIcons.Close,
                        contentDescription = "Close",
                        size = 40.dp,
                        onClick = onDismiss,
                    )
                    Text(
                        text = "Check for updates",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusPill(
                    label = statusLabel,
                    background = statusBg,
                    foreground = statusFg,
                )
            }

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val latestLabel =
                    when (val state = dialogState) {
                        UpdateDialogState.Checking -> "Checking…"
                        is UpdateDialogState.Done ->
                            when (val result = state.result) {
                                is UpdateResult.UpToDate -> "v${result.latestVersion}"
                                is UpdateResult.Available -> "v${result.latestVersion}"
                                is UpdateResult.Failed -> "—"
                            }
                    }

                SendriftCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = palette.inset,
                    contentPadding = 14.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Installed",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = if (installedVersion == "unknown") "unknown" else "v$installedVersion",
                                style = DesktopThemeExtras.metricStyle,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Latest release",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = latestLabel,
                                style = DesktopThemeExtras.metricStyle,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                when (val state = dialogState) {
                    UpdateDialogState.Checking -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = palette.terracotta,
                            )
                            Text(
                                text = "Checking GitHub Releases…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    is UpdateDialogState.Done -> {
                        when (val result = state.result) {
                            is UpdateResult.UpToDate -> {
                                SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                                    Text(
                                        text = "You are running the latest version of Sendrift.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }

                            is UpdateResult.Failed -> {
                                SendriftCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    containerColor = palette.dangerContainer.copy(alpha = 0.45f),
                                    contentPadding = 14.dp,
                                ) {
                                    Text(
                                        text = result.reason,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Check your internet connection and try again.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            is UpdateResult.Available -> {
                                val guide =
                                    UpdateGuide.forPlatform(
                                        platform = platform,
                                        latestVersion = result.latestVersion,
                                        assetUrl = result.assetUrl,
                                    )
                                if (result.notes.isNotBlank()) {
                                    SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                                        Text(
                                            text = "Release notes",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = result.notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 6,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                Text(
                                    text = "How to update",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )

                                guide.steps.forEachIndexed { index, step ->
                                    UpdateStepCard(
                                        index = index + 1,
                                        step = step,
                                        onCopy = { command ->
                                            copyToClipboard(command)
                                            onShowToast("Command copied", DesktopToastTone.SUCCESS)
                                        },
                                        onOpenUrl = { url ->
                                            openExternalUrl(url, onShowToast)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            HorizontalDivider(color = palette.border)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val result = (dialogState as? UpdateDialogState.Done)?.result
                    if (result is UpdateResult.Available) {
                        PillButton(
                            label = "Full guide",
                            icon = DesktopIcons.ArrowOutward,
                            background = palette.inset,
                            foreground = MaterialTheme.colorScheme.onSurface,
                            onClick = { openExternalUrl(UpdateGuide.FULL_GUIDE_URL, onShowToast) },
                            modifier = Modifier.weight(1f),
                        )
                        PillButton(
                            label = "Open release page",
                            icon = DesktopIcons.ArrowOutward,
                            background = palette.terracotta,
                            foreground = palette.onTerracotta,
                            onClick = { openExternalUrl(result.releaseUrl, onShowToast) },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        PillButton(
                            label = "Full guide",
                            icon = DesktopIcons.ArrowOutward,
                            background = palette.inset,
                            foreground = MaterialTheme.colorScheme.onSurface,
                            onClick = { openExternalUrl(UpdateGuide.FULL_GUIDE_URL, onShowToast) },
                            modifier = Modifier.weight(1f),
                        )
                        PillButton(
                            label = if (dialogState is UpdateDialogState.Checking) "Checking…" else "Check again",
                            icon = DesktopIcons.Refresh,
                            background = palette.terracotta,
                            foreground = palette.onTerracotta,
                            onClick = {
                                if (dialogState !is UpdateDialogState.Checking) {
                                    checkAttempt += 1
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateStepCard(
    index: Int,
    step: UpdateStep,
    onCopy: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val palette = DesktopThemeExtras.palette
    SendriftCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(palette.terracottaContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$index",
                        style = DesktopThemeExtras.metricStyle,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.onTerracottaContainer,
                    )
                }
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }

            val command = step.command
            if (command != null) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.inset)
                            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = command,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    DesktopTooltip("Copy command") {
                        CircleIconButton(
                            icon = DesktopIcons.Copy,
                            contentDescription = "Copy command",
                            size = 32.dp,
                            onClick = { onCopy(command) },
                        )
                    }
                }
            }

            val url = step.url
            if (url != null) {
                TextButton(
                    onClick = { onOpenUrl(url) },
                    modifier = Modifier.align(Alignment.Start),
                ) {
                    Icon(
                        imageVector = DesktopIcons.ArrowOutward,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Open download link")
                }
            }
        }
    }
}

private fun copyToClipboard(text: String) {
    runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }
}

private fun openExternalUrl(
    url: String,
    onShowToast: (String, DesktopToastTone) -> Unit,
) {
    runCatching {
        check(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            "Browser launch is not supported on this system"
        }
        Desktop.getDesktop().browse(URI(url))
    }.onFailure { error ->
        onShowToast(error.message ?: "Unable to open link", DesktopToastTone.ERROR)
    }
}
