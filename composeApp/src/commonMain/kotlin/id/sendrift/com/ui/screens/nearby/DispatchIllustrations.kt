package id.sendrift.com.ui.screens.nearby

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import id.sendrift.com.ui.theme.rememberReducedMotion

@Composable
internal fun DraftFolderIllustration(
    count: Int,
    open: Boolean,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val expanded = open || count > 0
    val animSpec =
        if (reducedMotion) {
            tween<Float>(0)
        } else {
            spring(dampingRatio = 0.72f, stiffness = 340f)
        }

    val folderScale by animateFloatAsState(
        targetValue = if (open) 1.08f else 1f,
        animationSpec = animSpec,
        label = "draftFolderScale",
    )
    val flapScaleY by animateFloatAsState(
        targetValue = if (open) 0.78f else 1f,
        animationSpec = animSpec,
        label = "draftFlapScaleY",
    )
    val cardY by animateFloatAsState(
        targetValue =
            when {
                open -> -16f
                expanded -> -8f
                else -> 9f
            },
        animationSpec = animSpec,
        label = "draftCardY",
    )
    val cardRotate by animateFloatAsState(
        targetValue = if (expanded) 20f else 4f,
        animationSpec = animSpec,
        label = "draftCardRotate",
    )
    val cardSpreadX by animateFloatAsState(
        targetValue = if (expanded) 21f else 9f,
        animationSpec = animSpec,
        label = "draftCardSpreadX",
    )
    val checkProgress by animateFloatAsState(
        targetValue = if (count > 0) 1f else 0f,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessMedium),
        label = "draftCheckProgress",
    )

    val outlineColor = Color(0xFF251D49)
    val pageColors = listOf(Color(0xFFBBAAFF), Color(0xFF71EFD9), Color(0xFFFAF8FF))

    Canvas(modifier = modifier.size(width = 144.dp, height = 110.dp)) {
        val sx = size.width / 144f
        val sy = size.height / 110f

        scale(scale = folderScale, pivot = Offset(size.width / 2f, size.height / 2f)) {
            val backPath =
                Path().apply {
                    moveTo(24f * sx, 87f * sy)
                    lineTo(24f * sx, 38f * sy)
                    quadraticTo(24f * sx, 31f * sy, 31f * sx, 31f * sy)
                    lineTo(60f * sx, 31f * sy)
                    lineTo(70f * sx, 41f * sy)
                    lineTo(112f * sx, 41f * sy)
                    quadraticTo(120f * sx, 41f * sy, 120f * sx, 49f * sy)
                    lineTo(120f * sx, 87f * sy)
                    close()
                }
            drawPath(backPath, color = Color(0xFFE59942))
            drawPath(backPath, color = outlineColor, style = Stroke(width = 3f * sx, join = StrokeJoin.Round))

            for (index in 0..2) {
                val side = (index - 1).toFloat()
                withTransform({
                    translate(left = side * cardSpreadX * sx, top = cardY * sy)
                    rotate(degrees = side * cardRotate, pivot = Offset(72f * sx, 82f * sy))
                }) {
                    drawRoundRect(
                        color = pageColors[index],
                        topLeft = Offset(52f * sx, 28f * sy),
                        size = Size(40f * sx, 54f * sy),
                        cornerRadius = CornerRadius(6f * sx, 6f * sy),
                    )
                    drawRoundRect(
                        color = outlineColor,
                        topLeft = Offset(52f * sx, 28f * sy),
                        size = Size(40f * sx, 54f * sy),
                        cornerRadius = CornerRadius(6f * sx, 6f * sy),
                        style = Stroke(width = 2.5f * sx),
                    )
                    drawLine(
                        color = Color(0xFF514771),
                        start = Offset(60f * sx, 39f * sy),
                        end = Offset(84f * sx, 39f * sy),
                        strokeWidth = 3f * sx,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = Color(0xFF514771),
                        start = Offset(60f * sx, 46f * sy),
                        end = Offset(76f * sx, 46f * sy),
                        strokeWidth = 3f * sx,
                        cap = StrokeCap.Round,
                    )
                }
            }

            withTransform({
                scale(scaleX = 1f, scaleY = flapScaleY, pivot = Offset(72f * sx, 96f * sy))
            }) {
                val flapPath =
                    Path().apply {
                        moveTo(18f * sx, 54f * sy)
                        quadraticTo(17f * sx, 50f * sy, 23f * sx, 50f * sy)
                        lineTo(121f * sx, 50f * sy)
                        quadraticTo(127f * sx, 50f * sy, 126f * sx, 55f * sy)
                        lineTo(119f * sx, 91f * sy)
                        quadraticTo(118f * sx, 96f * sy, 111f * sx, 96f * sy)
                        lineTo(33f * sx, 96f * sy)
                        quadraticTo(26f * sx, 96f * sy, 25f * sx, 91f * sy)
                        close()
                    }
                drawPath(flapPath, color = Color(0xFFFFDA78))
                drawPath(flapPath, color = outlineColor, style = Stroke(width = 3f * sx, join = StrokeJoin.Round))
            }

            // Center badge with up-arrow (empty) or checkmark (items > 0)
            drawCircle(
                color = outlineColor,
                radius = 13f * sx,
                center = Offset(72f * sx, 76f * sy),
            )
            val p1x = 66f
            val p1y = 76f
            val p2x = 72f + (70f - 72f) * checkProgress
            val p2y = 70f + (80f - 70f) * checkProgress
            val p3x = 78f
            val p3y = 76f + (72f - 76f) * checkProgress
            val glyphPath =
                Path().apply {
                    moveTo(p1x * sx, p1y * sy)
                    lineTo(p2x * sx, p2y * sy)
                    lineTo(p3x * sx, p3y * sy)
                }
            drawPath(
                path = glyphPath,
                color = Color(0xFF76F7DB),
                style = Stroke(width = 3f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}
