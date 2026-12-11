package id.sendrift.com.desktop.ui.shell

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
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.sendrift.com.desktop.ui.DesktopIcons
import id.sendrift.com.desktop.ui.DesktopMotion
import id.sendrift.com.desktop.ui.DesktopPage
import id.sendrift.com.desktop.ui.DesktopThemeExtras
import id.sendrift.com.desktop.ui.NavCountBadge
import id.sendrift.com.desktop.ui.desktopInteractive
import id.sendrift.com.features.transfer.domain.TransferState
import id.sendrift.com.features.transfer.presentation.toDockSatelliteInfo

@Composable
internal fun FloatingSplitDock(
    page: DesktopPage,
    transferState: TransferState,
    isTransferActive: Boolean,
    onSelectPage: (DesktopPage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = DesktopThemeExtras.palette
    val satellite = transferState.toDockSatelliteInfo()
    val showSatellite = satellite != null && page != DesktopPage.TRANSFER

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
                DesktopPage.entries.forEach { destination ->
                    val selected = destination == page
                    val showLabel = selected || !showSatellite
                    val tabInteraction = remember { MutableInteractionSource() }
                    val hovered by tabInteraction.collectIsHoveredAsState()
                    val bg by animateColorAsState(
                        targetValue =
                            when {
                                selected -> palette.terracottaContainer
                                hovered -> palette.inset
                                else -> Color.Transparent
                            },
                        animationSpec = DesktopMotion.colorSpec(),
                        label = "dockTabBg",
                    )
                    val fg by animateColorAsState(
                        targetValue =
                            if (selected) {
                                palette.onTerracottaContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        animationSpec = DesktopMotion.colorSpec(),
                        label = "dockTabFg",
                    )

                    Row(
                        modifier =
                            Modifier
                                .heightIn(min = 44.dp)
                                .desktopInteractive(tabInteraction, CircleShape, pressedScale = 0.96f)
                                .clip(CircleShape)
                                .background(bg)
                                .selectable(
                                    selected = selected,
                                    interactionSource = tabInteraction,
                                    indication = androidx.compose.material3.ripple(),
                                    role = Role.Tab,
                                    onClick = { onSelectPage(destination) },
                                ).padding(horizontal = if (showLabel) 14.dp else 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (selected) destination.activeIcon else destination.icon,
                            contentDescription = if (showLabel) null else destination.mobileLabel,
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
                                    text = destination.mobileLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fg,
                                    maxLines = 1,
                                )
                                if (destination == DesktopPage.TRANSFER && isTransferActive && !showSatellite) {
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
                val satInteraction = remember { MutableInteractionSource() }
                Surface(
                    modifier =
                        Modifier
                            .height(54.dp)
                            .desktopInteractive(satInteraction, CircleShape, pressedScale = 0.96f)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = satInteraction,
                                indication = androidx.compose.material3.ripple(),
                                role = Role.Button,
                            ) { onSelectPage(DesktopPage.TRANSFER) },
                    shape = CircleShape,
                    color = palette.inverseSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector = if (satellite.isIncoming) DesktopIcons.Download else DesktopIcons.Upload,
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
