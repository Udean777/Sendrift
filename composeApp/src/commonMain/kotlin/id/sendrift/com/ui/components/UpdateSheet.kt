package id.sendrift.com.ui.components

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.presentation.UserFacingErrorMapper
import id.sendrift.com.features.update.UpdateChecker
import id.sendrift.com.features.update.UpdateGuide
import id.sendrift.com.features.update.UpdatePlatform
import id.sendrift.com.features.update.UpdateResult
import id.sendrift.com.features.update.UpdateStep
import id.sendrift.com.ui.platform.LocalPlatformBridges
import id.sendrift.com.ui.platform.openSafeExternalUrl
import id.sendrift.com.ui.theme.SendriftCard
import id.sendrift.com.ui.theme.SendriftIcons
import id.sendrift.com.ui.theme.SendriftMessage
import id.sendrift.com.ui.theme.SendriftMessageTone
import id.sendrift.com.ui.theme.SendriftModalOverlay
import id.sendrift.com.ui.theme.SendriftThemeExtras

private sealed interface UpdateSheetState {
    data object Checking : UpdateSheetState

    data class Done(
        val result: UpdateResult,
    ) : UpdateSheetState
}

@Composable
fun UpdateSheet(
    visible: Boolean,
    installedVersion: String,
    platform: UpdatePlatform,
    updateChecker: UpdateChecker,
    onDismiss: () -> Unit,
    onShowMessage: (SendriftMessage) -> Unit,
) {
    var checkAttempt by remember { mutableIntStateOf(0) }
    var sheetState by remember { mutableStateOf<UpdateSheetState>(UpdateSheetState.Checking) }
    val bridges = LocalPlatformBridges.current

    LaunchedEffect(visible, checkAttempt) {
        if (visible) {
            sheetState = UpdateSheetState.Checking
            val result = updateChecker.check(installedVersion = installedVersion, platform = platform)
            sheetState = UpdateSheetState.Done(result)
        }
    }

    val openUrl: (String) -> Unit = { url ->
        if (!bridges.externalAction.openSafeExternalUrl(url)) {
            onShowMessage(SendriftMessage("Unable to open link", SendriftMessageTone.WARNING))
        }
    }

    val palette = SendriftThemeExtras.palette

    SendriftModalOverlay(
        visible = visible,
        onDismiss = onDismiss,
        dismissible = true,
        maxWidth = 480.dp,
    ) {
        val statusLabel: String
        val statusBg: Color
        val statusFg: Color
        when (val state = sheetState) {
            UpdateSheetState.Checking -> {
                statusLabel = "Checking…"
                statusBg = palette.tonalSurface
                statusFg = MaterialTheme.colorScheme.onSurfaceVariant
            }

            is UpdateSheetState.Done ->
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
                        icon = SendriftIcons.Close,
                        contentDescription = "Close",
                        size = 44.dp,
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
                StatusBadgePill(
                    label = statusLabel,
                    containerColor = statusBg,
                    contentColor = statusFg,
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
                    when (val state = sheetState) {
                        UpdateSheetState.Checking -> "Checking…"
                        is UpdateSheetState.Done ->
                            when (val result = state.result) {
                                is UpdateResult.UpToDate -> "v${result.latestVersion}"
                                is UpdateResult.Available -> "v${result.latestVersion}"
                                is UpdateResult.Failed -> "Unavailable"
                            }
                    }

                SendriftCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = palette.tonalSurface,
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
                                style = SendriftThemeExtras.monoDigitStyle,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Latest version",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = latestLabel,
                                style = SendriftThemeExtras.monoDigitStyle,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                when (val state = sheetState) {
                    UpdateSheetState.Checking -> {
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
                                text = "Checking for updates…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    is UpdateSheetState.Done -> {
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
                                        text = UserFacingErrorMapper.updateCheckError(result.reason),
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
                                            text = "What’s new",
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
                                            copyTextWithFeedback(
                                                clipboard = bridges.clipboard,
                                                text = command,
                                                onShowMessage = onShowMessage,
                                                successMessage = "Command copied",
                                            )
                                        },
                                        onOpenUrl = openUrl,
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
                    val result = (sheetState as? UpdateSheetState.Done)?.result
                    if (result is UpdateResult.Available) {
                        PillActionButton(
                            label = "Full guide",
                            icon = SendriftIcons.ExternalLink,
                            background = palette.tonalSurface,
                            foreground = MaterialTheme.colorScheme.onSurface,
                            onClick = { openUrl(UpdateGuide.FULL_GUIDE_URL) },
                            modifier = Modifier.weight(1f),
                        )
                        PillActionButton(
                            label = "Open downloads",
                            icon = SendriftIcons.ExternalLink,
                            background = palette.terracotta,
                            foreground = palette.onTerracotta,
                            onClick = { openUrl(result.releaseUrl) },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        PillActionButton(
                            label = "Full guide",
                            icon = SendriftIcons.ExternalLink,
                            background = palette.tonalSurface,
                            foreground = MaterialTheme.colorScheme.onSurface,
                            onClick = { openUrl(UpdateGuide.FULL_GUIDE_URL) },
                            modifier = Modifier.weight(1f),
                        )
                        PillActionButton(
                            label = if (sheetState is UpdateSheetState.Checking) "Checking…" else "Check again",
                            icon = SendriftIcons.Refresh,
                            background = palette.terracotta,
                            foreground = palette.onTerracotta,
                            enabled = sheetState !is UpdateSheetState.Checking,
                            onClick = { checkAttempt += 1 },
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
    val palette = SendriftThemeExtras.palette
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
                        style = SendriftThemeExtras.monoDigitStyle,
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
                            .background(palette.tonalSurface)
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
                    CircleIconButton(
                        icon = SendriftIcons.Copy,
                        contentDescription = "Copy command",
                        size = 32.dp,
                        onClick = { onCopy(command) },
                    )
                }
            }

            val url = step.url
            if (url != null) {
                TextButton(
                    onClick = { onOpenUrl(url) },
                    modifier = Modifier.align(Alignment.Start),
                ) {
                    Icon(
                        imageVector = SendriftIcons.ExternalLink,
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
