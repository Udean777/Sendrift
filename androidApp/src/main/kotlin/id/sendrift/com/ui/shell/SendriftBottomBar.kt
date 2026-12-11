package id.sendrift.com.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.toDockSatelliteInfo
import id.sendrift.com.ui.NavCountBadge
import id.sendrift.com.ui.SendriftIcons
import id.sendrift.com.ui.SendriftMotion
import id.sendrift.com.ui.SendriftTab
import id.sendrift.com.ui.SendriftThemeExtras
import id.sendrift.com.ui.focusRing
import id.sendrift.com.ui.rememberReducedMotion
import id.sendrift.com.ui.tactilePress

@Composable
internal fun SendriftBottomBar(
    currentTab: SendriftTab,
    transferState: TransferState,
    isTransferActive: Boolean,
    onSelectTab: (SendriftTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = SendriftThemeExtras.palette
    val satellite = transferState.toDockSatelliteInfo()
    val showSatellite = satellite != null && currentTab != SendriftTab.QUEUE

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, palette.border),
        ) {
            Row(
                modifier = Modifier.padding(5.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val reducedMotion = rememberReducedMotion()
                for (tab in SendriftTab.entries) {
                    val selected = currentTab == tab
                    val showLabel = selected || !showSatellite
                    val bg by animateColorAsState(
                        targetValue = if (selected) palette.terracottaContainer else Color.Transparent,
                        animationSpec = SendriftMotion.colorSpec(reducedMotion),
                        label = "bottomBarTabBg",
                    )
                    val fg by animateColorAsState(
                        targetValue =
                            if (selected) {
                                palette.onTerracottaContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        animationSpec = SendriftMotion.colorSpec(reducedMotion),
                        label = "bottomBarTabFg",
                    )
                    val tabInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier =
                            Modifier
                                .heightIn(min = 44.dp)
                                .tactilePress(tabInteraction, pressedScale = 0.96f)
                                .focusRing(tabInteraction, CircleShape)
                                .clip(CircleShape)
                                .background(bg)
                                .selectable(
                                    selected = selected,
                                    interactionSource = tabInteraction,
                                    indication = androidx.compose.material3.ripple(),
                                    role = Role.Tab,
                                    onClick = { onSelectTab(tab) },
                                ).padding(horizontal = if (showLabel) 14.dp else 12.dp, vertical = 6.dp)
                                .testTag(tab.tag),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = sendriftTabIcon(tab, selected),
                            contentDescription = if (showLabel) null else tab.title,
                            tint = fg,
                            modifier = Modifier.size(18.dp),
                        )
                        AnimatedVisibility(
                            visible = showLabel,
                            enter = fadeIn() + expandHorizontally(),
                            exit = fadeOut() + shrinkHorizontally(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = tab.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fg,
                                    maxLines = 1,
                                )
                                if (tab == SendriftTab.QUEUE && isTransferActive && !showSatellite) {
                                    Spacer(Modifier.width(5.dp))
                                    NavCountBadge(count = "1")
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showSatellite,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally(),
        ) {
            if (satellite != null) {
                Surface(
                    modifier =
                        Modifier
                            .height(54.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onSelectTab(SendriftTab.QUEUE) },
                    shape = CircleShape,
                    color = palette.inverseSurface,
                    border = BorderStroke(1.dp, palette.onInverseSurface.copy(alpha = 0.14f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector =
                                if (satellite.isIncoming) {
                                    SendriftIcons.ReceiveArrow
                                } else {
                                    SendriftIcons.SendArrow
                                },
                            contentDescription = "Open active transfer",
                            tint = palette.inverseAccent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = satellite.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.inverseAccent,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

internal fun sendriftTabIcon(
    tab: SendriftTab,
    selected: Boolean,
): ImageVector =
    when (tab) {
        SendriftTab.NEARBY -> if (selected) SendriftIcons.RadarActive else SendriftIcons.Radar
        SendriftTab.QUEUE -> if (selected) SendriftIcons.TransferActive else SendriftIcons.Transfer
        SendriftTab.HISTORY -> if (selected) SendriftIcons.HistoryActive else SendriftIcons.History
    }
